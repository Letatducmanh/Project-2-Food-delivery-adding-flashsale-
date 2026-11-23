package vn.giaodoan.restaurant.restaurant;

import static org.assertj.core.api.Assertions.assertThat;
import static vn.giaodoan.restaurant.document.DocumentStatus.APPROVED;
import static vn.giaodoan.restaurant.document.DocumentStatus.PENDING;
import static vn.giaodoan.restaurant.document.DocumentStatus.REJECTED;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.support.MerchantIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantFixtures.Created;
import vn.giaodoan.restaurant.support.StoreState;
import vn.giaodoan.restaurant.support.TableDump;

/**
 * US3, FR-042: khóa lạc quan bằng {@code version}. Hai "tab" của chủ quán cùng đọc {@code version}; tab đến sau không ghi đè
 * dữ liệu của tab đến trước; sửa và gửi lại bắt buộc mang {@code version}; Admin vừa xử lý xong thì yêu cầu sửa mang
 * {@code version} cũ bị {@code 409 STALE_VERSION}; yêu cầu sửa đúng lúc hồ sơ {@code PENDING} bị {@code 409 RESTAURANT_LOCKED};
 * thao tác của Admin không đòi {@code version}.
 *
 * <p>Phủ: FR-042, FR-025 (trạng thái kiểm tại thời điểm xử lý, không theo trang cũ), FR-036 (Admin kiểm theo trạng thái, không
 * theo {@code version}), FR-018, FR-022, FR-016, FR-037 (không sự kiện ngoài quyết định của Admin), FR-040, FR-041. Chỉ gồm
 * ca chạy được ở Phase 6; ca về {@code PUT /restaurants/me/operating-status} (bật hoặc tạm ngưng làm tăng {@code version} khi
 * trạng thái đổi, tab cũ nhận {@code STALE_VERSION}) nằm ở {@code OperatingStatusTest} (T071) vì đường đó do T072 tạo. Hồ sơ dựng bằng
 * {@code RestaurantFixtures}; số {@code version} luôn lấy từ {@code GET /restaurants/me} như client thật. Kỳ vọng lấy từ
 * spec.md (FR-042, edge case về yêu cầu đúng lúc Admin xử lý), data-model.md mục 5 và 6 và contracts/restaurant-api.md mục 4,
 * 5 và 17. Mọi ca bị từ chối khẳng định cả bốn bảng và kho tệp không đổi và {@code outbox_events} không đổi số dòng.
 */
class StaleVersionTest extends MerchantIntegrationTest {

    private Created rejected() {
        return fixtures().restaurant(OWNER).createdAt(T0).approval(ApprovalStatus.REJECTED)
                .reviewNote("Địa chỉ không khớp giấy phép").cuisines(1, 2).create();
    }

    private record Snapshot(Map<String, List<Map<String, Object>>> tables, StoreState store) {
    }

    private Snapshot snapshot() {
        return new Snapshot(TableDump.take(jdbc), StoreState.take(jdbc, documentsDir()));
    }

    private void assertUnchanged(Snapshot before) {
        assertThat(TableDump.take(jdbc)).as("không đổi dữ liệu nào").isEqualTo(before.tables());
        assertThat(StoreState.take(jdbc, documentsDir())).as("kho tệp không đổi").isEqualTo(before.store());
    }

    private void assertStale(Response response) {
        assertError(response, 409, "STALE_VERSION");
        assertThat(response.json().get("message").asString()).as("thông báo yêu cầu mở lại hồ sơ")
                .containsIgnoringCase("mở lại");
    }

    // ===== hai "tab" sửa cùng một phiên bản =====

    @Test
    void theSecondTabEditingWithTheOldVersionIs409AndDoesNotOverwriteTheFirstTab() {
        long id = rejected().restaurant().getId();
        long v = versionSeenBy(owner());
        long tabBVersion = versionSeenBy(owner());
        assertThat(tabBVersion).isEqualTo(v);

        Map<String, Object> tabA = updateBody(v, "Tên của tab A");
        tabA.put("deliveryFee", 11000);
        tabA.put("cuisineIds", List.of(3));
        Response a = put(owner(), tabA);
        assertThat(a.status()).as(a.text()).isEqualTo(200);
        assertThat(a.json().get("version").asLong()).isEqualTo(v + 1);
        Snapshot afterA = snapshot();

        Map<String, Object> tabB = updateBody(v, "Tên của tab B");
        tabB.put("deliveryFee", 99000);
        tabB.put("cuisineIds", List.of(4, 5));
        Response b = put(owner(), tabB);

        assertStale(b);
        assertUnchanged(afterA);
        assertThat(restaurantRow(id).get("name")).as("dữ liệu của tab A không bị ghi đè").isEqualTo("Tên của tab A");
        assertThat(((Number) restaurantRow(id).get("delivery_fee")).longValue()).isEqualTo(11000);
        assertCuisines(id, List.of(3));
        assertThat(((Number) restaurantRow(id).get("version")).longValue()).isEqualTo(v + 1);
        assertThat(outboxCount()).isZero();
    }

    /** Tab A chỉ đổi {@code cuisineIds} (mọi trường khác giữ nguyên); tab B mang {@code version} cũ không được ghi đè. */
    @Test
    void aTabThatOnlyChangedTheCuisinesStillMakesTheOtherTabStale() {
        long id = rejected().restaurant().getId();
        JsonNode view = myView(owner());
        long v = view.get("version").asLong();
        Map<String, Object> tabA = new java.util.LinkedHashMap<>();
        tabA.put("version", v);
        for (String field : List.of("name", "phone", "street", "ward", "province")) {
            tabA.put(field, view.get(field).asString());
        }
        tabA.put("deliveryFee", view.get("deliveryFee").asLong());
        tabA.put("cuisineIds", List.of(2, 1));
        Response a = put(owner(), tabA);
        assertThat(a.status()).as(a.text()).isEqualTo(200);
        assertThat(a.json().get("version").asLong()).isEqualTo(v + 1);
        assertCuisines(id, List.of(2, 1));
        Snapshot afterA = snapshot();

        Map<String, Object> tabB = updateBody(v, "Tên của tab B");
        tabB.put("cuisineIds", List.of(4, 5));
        Response b = put(owner(), tabB);

        assertStale(b);
        assertUnchanged(afterA);
        assertCuisines(id, List.of(2, 1));
        assertThat(restaurantRow(id).get("name")).as("tên không bị tab B ghi đè").isEqualTo(view.get("name").asString());
        assertThat(((Number) restaurantRow(id).get("version")).longValue()).isEqualTo(v + 1);
        assertThat(outboxCount()).isZero();
    }

    @Test
    void afterReopeningTheRestaurantTheStaleTabCanSaveWithTheNewVersion() {
        long id = rejected().restaurant().getId();
        long v = versionSeenBy(owner());
        assertThat(put(owner(), updateBody(v, "Tên của tab A")).status()).isEqualTo(200);
        assertStale(put(owner(), updateBody(v, "Tên của tab B")));

        Response retry = put(owner(), updateBody(versionSeenBy(owner()), "Tên của tab B sau khi mở lại"));

        assertThat(retry.status()).as(retry.text()).isEqualTo(200);
        assertThat(retry.json().get("version").asLong()).isEqualTo(v + 2);
        assertThat(restaurantRow(id).get("name")).isEqualTo("Tên của tab B sau khi mở lại");
    }

    @ParameterizedTest(name = "version lệch {0} so với giá trị đang lưu → 409 STALE_VERSION")
    @ValueSource(longs = { -1, 1, 2, 1000 })
    void anyVersionDifferentFromTheStoredOneIsStale(long offset) {
        rejected();
        long v = versionSeenBy(owner());
        Snapshot before = snapshot();

        Response response = put(owner(), updateBody(v + offset, "Tên không được ghi"));

        assertStale(response);
        assertUnchanged(before);
    }

    // ===== gửi lại với version cũ =====

    @Test
    void resubmittingWithAnOldVersionIs409AndTheRestaurantStaysRejected() {
        long id = rejected().restaurant().getId();
        long v = versionSeenBy(owner());
        assertThat(put(owner(), updateBody(v, "Tên của tab A")).status()).isEqualTo(200);
        Snapshot afterEdit = snapshot();

        Response response = resubmit(owner(), v);

        assertStale(response);
        assertUnchanged(afterEdit);
        assertThat(restaurantRow(id).get("approval_status")).isEqualTo("REJECTED");
        assertThat(restaurantRow(id).get("review_note")).as("lý do cũ vẫn còn").isNotNull();
    }

    @Test
    void aDoubleSubmittedResubmitGetsStaleVersionNotAStateError() {
        long id = rejected().restaurant().getId();
        long v = versionSeenBy(owner());
        Response first = resubmit(owner(), v);
        assertThat(first.status()).as(first.text()).isEqualTo(200);
        Snapshot afterFirst = snapshot();

        Response second = resubmit(owner(), v);

        assertStale(second);
        assertUnchanged(afterFirst);
        assertThat(restaurantRow(id).get("approval_status")).isEqualTo("PENDING");
    }

    // ===== thiếu version =====

    @ParameterizedTest(name = "PUT với version {0} → 400 tại version")
    @ValueSource(strings = { "ABSENT", "NULL", "\"abc\"" })
    void editingWithoutAUsableVersionIs400AtVersion(String version) {
        rejected();
        long v = versionSeenBy(owner());
        Map<String, Object> body = updateBody(v, "Tên không được ghi");
        String json = bodyWithVersion(body, version);
        Snapshot before = snapshot();

        Response response = putJson(ME, owner(), json);

        assertError(response, 400, "VALIDATION_ERROR", "version");
        assertUnchanged(before);
    }

    @ParameterizedTest(name = "resubmit với version {0} → 400 tại version")
    @ValueSource(strings = { "ABSENT", "NULL", "\"abc\"" })
    void resubmittingWithoutAUsableVersionIs400AtVersion(String version) {
        rejected();
        Snapshot before = snapshot();
        String json = version.equals("ABSENT") ? "{}" : "{\"version\":" + (version.equals("NULL") ? "null" : version) + "}";

        Response response = postJson(ME + "/resubmit", owner(), json);

        assertError(response, 400, "VALIDATION_ERROR", "version");
        assertUnchanged(before);
    }

    @Test
    void resubmittingWithNoBodyAtAllIs400() {
        rejected();
        Snapshot before = snapshot();

        Response response = post(ME + "/resubmit", owner());

        assertThat(response.status()).as(response.text()).isEqualTo(400);
        assertThat(response.json().get("code").asString()).isEqualTo("VALIDATION_ERROR");
        assertUnchanged(before);
    }

    /** Thân {@code PUT} đủ trường, riêng {@code version} theo {@code token}: {@code ABSENT} (bỏ), {@code NULL} hoặc giá trị JSON thô. */
    private static String bodyWithVersion(Map<String, Object> body, String token) {
        Map<String, Object> copy = new java.util.LinkedHashMap<>(body);
        copy.remove("version");
        String rest = JSON.writeValueAsString(copy);
        if (token.equals("ABSENT")) {
            return rest;
        }
        String value = token.equals("NULL") ? "null" : token;
        return "{\"version\":" + value + (rest.equals("{}") ? "}" : "," + rest.substring(1));
    }

    // ===== Admin vừa xử lý xong, trang cũ của chủ quán =====

    @Test
    void anEditWithTheVersionFromBeforeTheAdminRejectedIs409Stale() {
        Created created = fixtures().restaurant(OWNER).createdAt(T0).cuisines(1, 2).create();
        long id = created.restaurant().getId();
        JsonNode staleView = myView(owner());
        assertThat(staleView.get("approvalStatus").asString()).isEqualTo("PENDING");
        long staleVersion = staleView.get("version").asLong();

        Response rejection = rejectRestaurant(id, reasonJson("Địa chỉ không khớp giấy phép"), admin());
        assertThat(rejection.status()).as(rejection.text()).isEqualTo(200);
        assertThat(rejection.json().get("version").asLong()).as("quyết định của Admin làm tăng version")
                .isEqualTo(staleVersion + 1);
        Snapshot afterRejection = snapshot();
        long outboxAfterRejection = outboxCount();

        Response edit = put(owner(), updateBody(staleVersion, "Sửa từ trang cũ"));

        assertStale(edit);
        assertUnchanged(afterRejection);
        assertThat(outboxCount()).isEqualTo(outboxAfterRejection).isEqualTo(1);
        assertThat(restaurantRow(id).get("approval_status")).isEqualTo("REJECTED");
        assertThat(restaurantRow(id).get("review_note")).as("quyết định của Admin không bị ghi đè")
                .isEqualTo("Địa chỉ không khớp giấy phép");

        Response retry = put(owner(), updateBody(versionSeenBy(owner()), "Sửa sau khi mở lại"));
        assertThat(retry.status()).as(retry.text()).isEqualTo(200);
        assertThat(retry.json().get("approvalStatus").asString()).isEqualTo("REJECTED");
    }

    @Test
    void resubmittingWithTheVersionFromBeforeTheAdminRejectedIs409Stale() {
        long id = fixtures().restaurant(OWNER).createdAt(T0).create().restaurant().getId();
        long staleVersion = versionSeenBy(owner());
        assertThat(rejectRestaurant(id, reasonJson("Chưa đạt"), admin()).status()).isEqualTo(200);
        Snapshot afterRejection = snapshot();

        Response response = resubmit(owner(), staleVersion);

        assertStale(response);
        assertUnchanged(afterRejection);
        assertThat(restaurantRow(id).get("approval_status")).isEqualTo("REJECTED");
    }

    // ===== yêu cầu sửa đúng lúc hồ sơ đang PENDING =====

    @Test
    void editingWithTheCurrentVersionWhileThePageStillShowsRejectedIsLockedByTheCurrentState() {
        long id = rejected().restaurant().getId();
        long v = versionSeenBy(owner());
        // trang sửa vẫn mở với trạng thái "bị từ chối"; chủ quán bấm gửi lại ở cùng trang rồi bấm lưu thông tin
        Response resubmitted = resubmit(owner(), v);
        assertThat(resubmitted.status()).as(resubmitted.text()).isEqualTo(200);
        long current = resubmitted.json().get("version").asLong();
        Snapshot afterResubmit = snapshot();

        Response edit = put(owner(), updateBody(current, "Sửa khi đang chờ duyệt"));

        assertError(edit, 409, "RESTAURANT_LOCKED");
        assertUnchanged(afterResubmit);
        assertThat(restaurantRow(id).get("approval_status")).isEqualTo("PENDING");
    }

    @Test
    void aPendingRestaurantWithTheCurrentVersionIsLockedNotStale() {
        fixtures().restaurant(OWNER).createdAt(T0).license(REJECTED).safetyCertificate(PENDING).create();
        long v = versionSeenBy(owner());
        Snapshot before = snapshot();

        Response response = put(owner(), updateBody(v, "Sửa khi đang chờ duyệt"));

        assertError(response, 409, "RESTAURANT_LOCKED");
        assertUnchanged(before);
    }

    /** data-model.md mục 6: {@code version} lệch bị từ chối NGAY, trước cả khi kiểm trạng thái. */
    @Test
    void aStaleVersionIsReportedBeforeTheLockedState() {
        fixtures().restaurant(OWNER).createdAt(T0).create();
        long v = versionSeenBy(owner());
        Snapshot before = snapshot();

        Response response = put(owner(), updateBody(v + 1, "Sửa khi đang chờ duyệt"));

        assertStale(response);
        assertUnchanged(before);
    }

    // ===== Admin không đòi version =====

    @Test
    void adminDecisionsDoNotNeedAVersionAndStillWorkAfterTheOwnerChangedIt() {
        // chủ quán đã sửa rồi gửi lại nên version đã tăng; Admin không mang version nào vẫn duyệt được
        Created created = fixtures().restaurant(OWNER).createdAt(T0).approval(ApprovalStatus.REJECTED)
                .reviewNote("Chưa đạt").license(APPROVED).safetyCertificate(APPROVED).create();
        long id = created.restaurant().getId();
        long v = versionSeenBy(owner());
        assertThat(put(owner(), updateBody(v, "Tên sau khi sửa")).status()).isEqualTo(200);
        assertThat(resubmit(owner(), versionSeenBy(owner())).status()).isEqualTo(200);

        Response response = approveRestaurant(id, admin());

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.json().get("approvalStatus").asString()).isEqualTo("APPROVED");
        assertThat(response.json().get("version").asLong()).isEqualTo(v + 3);
        assertThat(outboxCount()).as("đúng một sự kiện RestaurantApproved").isEqualTo(1);
    }

    @Test
    void adminRejectingARestaurantAndItsDocumentsNeedsNoVersion() {
        Created created = fixtures().restaurant(OWNER).createdAt(T0).create();
        long id = created.restaurant().getId();
        long documentId = created.documents().get(0).getId();

        Response rejectDocument = rejectDocument(id, documentId, reasonJson("Ảnh mờ"), admin());
        Response approveOtherDocument = approveDocument(id, created.documents().get(1).getId(), admin());
        Response rejectRestaurant = rejectRestaurant(id, reasonJson("Chưa đạt"), admin());

        assertThat(rejectDocument.status()).as(rejectDocument.text()).isEqualTo(200);
        assertThat(approveOtherDocument.status()).as(approveOtherDocument.text()).isEqualTo(200);
        assertThat(rejectRestaurant.status()).as(rejectRestaurant.text()).isEqualTo(200);
        assertThat(outboxCount()).as("chỉ quyết định hồ sơ ghi sự kiện").isEqualTo(1);
    }

    @Test
    void adminDecisionsIgnoreAnyVersionInTheBody() {
        long id = fixtures().restaurant(OWNER).createdAt(T0).create().restaurant().getId();

        Response response = postJson(restaurantPath(id) + "/reject", admin(),
                "{\"reason\":\"Chưa đạt\",\"version\":999}");

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.json().get("approvalStatus").asString()).isEqualTo("REJECTED");
    }

    // ===== đồng thời thật sự =====

    @Test
    void twoConcurrentEditsWithTheSameVersionGiveExactlyOneSuccessAndOneStale() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 1; round <= 10; round++) {
                long owner = 7000 + round;
                Identity who = Identity.merchant(owner);
                long id = fixtures().restaurant(owner).createdAt(T0).approval(ApprovalStatus.REJECTED)
                        .reviewNote("Chưa đạt").cuisines(1, 2).create().restaurant().getId();
                long v = versionSeenBy(who);
                CountDownLatch ready = new CountDownLatch(2);
                CountDownLatch go = new CountDownLatch(1);
                List<Callable<Response>> tasks = new ArrayList<>();
                for (String name : List.of("Tên của tab A", "Tên của tab B")) {
                    tasks.add(() -> {
                        ready.countDown();
                        assertThat(go.await(10, TimeUnit.SECONDS)).isTrue();
                        return put(who, updateBody(v, name));
                    });
                }
                Future<Response> first = pool.submit(tasks.get(0));
                Future<Response> second = pool.submit(tasks.get(1));
                assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
                go.countDown();

                List<Response> responses = List.of(first.get(60, TimeUnit.SECONDS), second.get(60, TimeUnit.SECONDS));

                List<Integer> statuses = responses.stream().map(Response::status).sorted().toList();
                assertThat(statuses).as("vòng %d: %s", round, responses.stream().map(Response::text).toList())
                        .containsExactly(200, 409);
                Response winner = responses.stream().filter(r -> r.status() == 200).findFirst().orElseThrow();
                Response loser = responses.stream().filter(r -> r.status() == 409).findFirst().orElseThrow();
                assertThat(loser.json().get("code").asString()).isEqualTo("STALE_VERSION");
                assertThat(restaurantRow(id).get("name")).as("vòng %d: chỉ dữ liệu của bên thắng được ghi", round)
                        .isEqualTo(winner.json().get("name").asString());
                assertThat(((Number) restaurantRow(id).get("version")).longValue()).isEqualTo(v + 1);
                assertCuisines(id, List.of(2, 1));
            }
            assertThat(outboxCount()).isZero();
        } finally {
            pool.shutdownNow();
        }
    }
}
