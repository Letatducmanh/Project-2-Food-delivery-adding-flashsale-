package vn.giaodoan.restaurant.restaurant;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.support.MerchantIntegrationTest;
import vn.giaodoan.restaurant.support.StoreState;
import vn.giaodoan.restaurant.support.TableDump;

/**
 * US4, đường 8 của contracts/restaurant-api.md (UC23.1): bật hoặc tạm ngưng nhận đơn
 * ({@code PUT /restaurants/me/operating-status}, thân {@code {"status":"OPEN"}} hoặc {@code {"status":"PAUSED"}}).
 *
 * <p>Phủ: FR-024 (bật khi và chỉ khi quán đã duyệt; tạm ngưng luôn hợp lệ; bật khi đã bật hoặc tạm ngưng khi đã tạm ngưng vẫn
 * thành công và giữ nguyên), FR-042 (không cần {@code version}; bật hoặc tạm ngưng làm {@code version} tăng đúng 1 KHI trạng
 * thái thật sự đổi, đặt đúng trạng thái đang có thì {@code version} không đổi; tab giữ {@code version} cũ nhận
 * {@code STALE_VERSION} khi sửa thông tin: các ca chuyển từ T064 sang đây), FR-016 (chỉ chủ quán), FR-037 (không sự kiện),
 * FR-040, FR-041; data-model.md mục 5 (bảng thao tác theo trạng thái, {@code ck_restaurants_open_only_approved} do mã chặn
 * trước nên không bao giờ chạm tới CHECK: {@code OPEN} khi chưa duyệt là {@code 409}, không phải {@code 500}) và mục 6.
 *
 * <p>Hồ sơ dựng bằng {@code RestaurantFixtures}. Mọi ca khẳng định phản hồi, cả bốn bảng, kho tệp và {@code outbox_events}
 * (KHÔNG đổi số dòng). Ca không thay đổi gì (bị từ chối hoặc đặt đúng trạng thái đang có) khẳng định cả bốn bảng và kho tệp
 * giống hệt trước. Kỳ vọng lấy từ spec.md (FR-024, FR-042), data-model.md mục 5 và contracts/restaurant-api.md mục 8.
 * Đường này do T072 bảo đảm. Viết trước mã (test-first): ở lần chạy đầu đường chưa tồn tại nên mọi ca đỏ vì
 * {@code 404 NOT_FOUND} của khung xử lý, trừ các ca vai trò (xanh ngay vì RoleInterceptor chặn trước); xanh sau T072.
 */
class OperatingStatusTest extends MerchantIntegrationTest {

    private static final String PATH = ME + "/operating-status";
    private static final Set<String> CHANGED_BY_TOGGLE = Set.of("operating_status", "version", "updated_at");

    private record Snapshot(Map<String, List<Map<String, Object>>> tables, StoreState store) {
    }

    private Snapshot snapshot() {
        return new Snapshot(TableDump.take(jdbc), StoreState.take(jdbc, documentsDir()));
    }

    private void assertUnchanged(Snapshot before) {
        assertThat(TableDump.take(jdbc)).as("không đổi dữ liệu nào (kể cả version, updated_at)")
                .isEqualTo(before.tables());
        assertThat(StoreState.take(jdbc, documentsDir())).as("kho tệp không đổi").isEqualTo(before.store());
        assertThat(outboxCount()).as("không sự kiện").isZero();
    }

    private Response setStatus(Identity who, String rawJsonValue) {
        return putJson(PATH, who, "{\"status\":" + rawJsonValue + "}");
    }

    private Response toggle(Identity who, OperatingStatus status) {
        return setStatus(who, "\"" + status.name() + "\"");
    }

    private long approved(OperatingStatus operating) {
        return fixtures().restaurant(OWNER).createdAt(T0).approval(ApprovalStatus.APPROVED).operating(operating)
                .cuisines(1, 2).create().restaurant().getId();
    }

    private long ownerRestaurant(ApprovalStatus approval) {
        return fixtures().restaurant(OWNER).createdAt(T0).approval(approval).cuisines(1, 2).create().restaurant()
                .getId();
    }

    /** Chỉ {@code operating_status}, {@code version}, {@code updated_at} của dòng quán được phép đổi; mọi bảng khác giữ nguyên. */
    private void assertOnlyToggleColumnsChanged(Snapshot before, long id) {
        Map<String, Object> rowBefore = before.tables().get("restaurants").stream()
                .filter(row -> ((Number) row.get("id")).longValue() == id).findFirst().orElseThrow();
        Map<String, Object> row = restaurantRow(id);
        rowBefore.keySet().stream().filter(column -> !CHANGED_BY_TOGGLE.contains(column))
                .forEach(column -> assertThat(row.get(column)).as("cột %s không đổi", column)
                        .isEqualTo(rowBefore.get(column)));
        assertThat(TableDump.take(jdbc).get("restaurant_cuisines")).isEqualTo(before.tables().get("restaurant_cuisines"));
        assertThat(TableDump.take(jdbc).get("restaurant_documents"))
                .isEqualTo(before.tables().get("restaurant_documents"));
        assertThat(TableDump.take(jdbc).get("outbox_events")).isEqualTo(before.tables().get("outbox_events"));
        assertThat(StoreState.take(jdbc, documentsDir())).isEqualTo(before.store());
        assertThat(outboxCount()).as("không sự kiện").isZero();
    }

    // ===== quán đã duyệt: đổi trạng thái thật =====

    @Test
    void enablingAnApprovedPausedRestaurantMakesItOpenAndRaisesTheVersionByOne() {
        long id = approved(OperatingStatus.PAUSED);
        JsonNode before = myView(owner());
        long version = before.get("version").asLong();
        Snapshot snapshot = snapshot();

        Response response = toggle(owner(), OperatingStatus.OPEN);

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.header("Content-Type")).startsWith("application/json");
        JsonNode view = response.json();
        assertThat(propertyNames(view)).isEqualTo(RESTAURANT_VIEW_FIELDS);
        assertThat(view.get("id").asLong()).isEqualTo(id);
        assertThat(view.get("operatingStatus").asString()).isEqualTo("OPEN");
        assertThat(view.get("approvalStatus").asString()).isEqualTo("APPROVED");
        assertThat(view.get("version").asLong()).as("trạng thái đổi thật nên version tăng đúng 1")
                .isEqualTo(version + 1);
        assertThat(view.get("reviewedBy")).isEqualTo(before.get("reviewedBy"));
        assertThat(view.get("reviewedAt")).isEqualTo(before.get("reviewedAt"));
        assertThat(view.get("name")).isEqualTo(before.get("name"));
        assertThat(restaurantRow(id).get("operating_status")).isEqualTo("OPEN");
        assertThat(((Number) restaurantRow(id).get("version")).longValue()).isEqualTo(version + 1);
        assertOnlyToggleColumnsChanged(snapshot, id);
        assertThat(myView(owner()).get("operatingStatus").asString()).isEqualTo("OPEN");
    }

    @Test
    void pausingAnOpenApprovedRestaurantMakesItPausedAndRaisesTheVersionByOne() {
        long id = approved(OperatingStatus.OPEN);
        long version = versionSeenBy(owner());
        Snapshot snapshot = snapshot();

        Response response = toggle(owner(), OperatingStatus.PAUSED);

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.json().get("operatingStatus").asString()).isEqualTo("PAUSED");
        assertThat(response.json().get("approvalStatus").asString()).isEqualTo("APPROVED");
        assertThat(response.json().get("version").asLong()).isEqualTo(version + 1);
        assertThat(restaurantRow(id).get("operating_status")).isEqualTo("PAUSED");
        assertThat(((Number) restaurantRow(id).get("version")).longValue()).isEqualTo(version + 1);
        assertOnlyToggleColumnsChanged(snapshot, id);
    }

    @Test
    void enablingAnAlreadyOpenRestaurantIs200AndChangesNothingNotEvenTheVersion() {
        approved(OperatingStatus.OPEN);
        JsonNode before = myView(owner());
        Snapshot snapshot = snapshot();

        Response response = toggle(owner(), OperatingStatus.OPEN);

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.json().get("operatingStatus").asString()).isEqualTo("OPEN");
        assertThat(response.json().get("version")).as("version KHÔNG đổi").isEqualTo(before.get("version"));
        assertUnchanged(snapshot);
    }

    @Test
    void pausingAnAlreadyPausedApprovedRestaurantIs200AndChangesNothingNotEvenTheVersion() {
        approved(OperatingStatus.PAUSED);
        JsonNode before = myView(owner());
        Snapshot snapshot = snapshot();

        Response response = toggle(owner(), OperatingStatus.PAUSED);

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.json().get("operatingStatus").asString()).isEqualTo("PAUSED");
        assertThat(response.json().get("version")).as("version KHÔNG đổi").isEqualTo(before.get("version"));
        assertUnchanged(snapshot);
    }

    @Test
    void aSequenceOfTogglesRaisesTheVersionOnlyWhenTheStatusReallyChanges() {
        long id = approved(OperatingStatus.PAUSED);
        long v = versionSeenBy(owner());
        // (trạng thái gửi, trạng thái sau, version sau)
        Object[][] steps = {
                { OperatingStatus.OPEN, "OPEN", v + 1 },
                { OperatingStatus.OPEN, "OPEN", v + 1 },
                { OperatingStatus.PAUSED, "PAUSED", v + 2 },
                { OperatingStatus.PAUSED, "PAUSED", v + 2 },
                { OperatingStatus.OPEN, "OPEN", v + 3 } };

        int index = 0;
        for (Object[] step : steps) {
            index++;
            Response response = toggle(owner(), (OperatingStatus) step[0]);

            assertThat(response.status()).as("bước %d: %s", index, response.text()).isEqualTo(200);
            assertThat(response.json().get("operatingStatus").asString()).as("bước %d", index).isEqualTo(step[1]);
            assertThat(response.json().get("version").asLong()).as("version ở bước %d", index).isEqualTo((long) step[2]);
            assertThat(((Number) restaurantRow(id).get("version")).longValue()).isEqualTo((long) step[2]);
            assertThat(restaurantRow(id).get("operating_status")).isEqualTo(step[1]);
        }
        assertThat(outboxCount()).as("không sự kiện ở mọi bước").isZero();
        assertThat(restaurantRow(id).get("approval_status")).isEqualTo("APPROVED");
    }

    @Test
    void thePathNeedsNoVersionAndIgnoresAnExtraOne() {
        approved(OperatingStatus.PAUSED);
        long version = versionSeenBy(owner());

        Response response = putJson(PATH, owner(), "{\"status\":\"OPEN\",\"version\":99999}");

        assertThat(response.status()).as("version thừa bị bỏ qua, không phải STALE_VERSION: " + response.text())
                .isEqualTo(200);
        assertThat(response.json().get("operatingStatus").asString()).isEqualTo("OPEN");
        assertThat(response.json().get("version").asLong()).isEqualTo(version + 1);
    }

    // ===== quán chưa được duyệt =====

    @ParameterizedTest(name = "quán {0}: OPEN → 409 RESTAURANT_STATE_INVALID, không đổi gì")
    @EnumSource(value = ApprovalStatus.class, names = { "PENDING", "REJECTED" })
    void enablingARestaurantThatIsNotApprovedIs409AndNeverTouchesTheDatabaseCheck(ApprovalStatus approval) {
        long id = ownerRestaurant(approval);
        Snapshot before = snapshot();

        Response response = toggle(owner(), OperatingStatus.OPEN);

        assertError(response, 409, "RESTAURANT_STATE_INVALID");
        assertThat(response.json().get("message").asString()).as("thông báo nêu cần được duyệt")
                .containsIgnoringCase("đã duyệt");
        assertUnchanged(before);
        assertThat(restaurantRow(id).get("operating_status")).isEqualTo("PAUSED");
    }

    @ParameterizedTest(name = "quán {0}: PAUSED → 200 và giữ nguyên")
    @EnumSource(value = ApprovalStatus.class, names = { "PENDING", "REJECTED" })
    void pausingARestaurantThatIsNotApprovedIs200AndChangesNothing(ApprovalStatus approval) {
        long id = ownerRestaurant(approval);
        JsonNode before = myView(owner());
        Snapshot snapshot = snapshot();

        Response response = toggle(owner(), OperatingStatus.PAUSED);

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.json().get("operatingStatus").asString()).isEqualTo("PAUSED");
        assertThat(response.json().get("approvalStatus").asString()).isEqualTo(approval.name());
        assertThat(response.json().get("version")).as("không đổi thật nên version giữ nguyên")
                .isEqualTo(before.get("version"));
        assertUnchanged(snapshot);
        assertThat(restaurantRow(id).get("operating_status")).isEqualTo("PAUSED");
    }

    // ===== trạng thái gửi lên không hợp lệ =====

    static Stream<Arguments> invalidStatuses() {
        return Stream.of(
                Arguments.of("thiếu hẳn trường status", null),
                Arguments.of("null", "null"),
                Arguments.of("\"CLOSED\"", "\"CLOSED\""),
                Arguments.of("chữ thường \"open\"", "\"open\""),
                Arguments.of("chữ thường \"paused\"", "\"paused\""),
                Arguments.of("\"Open\"", "\"Open\""),
                Arguments.of("chuỗi rỗng", "\"\""),
                Arguments.of("số 0", "0"),
                Arguments.of("số 1", "1"),
                Arguments.of("true", "true"),
                Arguments.of("mảng rỗng", "[]"),
                Arguments.of("mảng [\"OPEN\"]", "[\"OPEN\"]"),
                Arguments.of("đối tượng", "{}"));
    }

    @ParameterizedTest(name = "status {0} → 400 tại status")
    @MethodSource("invalidStatuses")
    void anInvalidStatusIs400AtStatusAndChangesNothing(String label, String rawJsonValue) {
        approved(OperatingStatus.PAUSED);
        Snapshot before = snapshot();

        Response response = rawJsonValue == null ? putJson(PATH, owner(), "{}") : setStatus(owner(), rawJsonValue);

        assertError(response, 400, "VALIDATION_ERROR", "status");
        assertUnchanged(before);
    }

    @Test
    void aBrokenJsonBodyIs400AndChangesNothing() {
        approved(OperatingStatus.PAUSED);
        Snapshot before = snapshot();

        Response response = putJson(PATH, owner(), "{ \"status\": ");

        assertThat(response.status()).as(response.text()).isEqualTo(400);
        assertThat(response.json().get("code").asString()).isEqualTo("VALIDATION_ERROR");
        assertThat(response.text()).as("không lộ thân yêu cầu").doesNotContain("\"status\": ");
        assertUnchanged(before);
    }

    @Test
    void anEmptyBodyIs400AndChangesNothing() {
        approved(OperatingStatus.PAUSED);
        Snapshot before = snapshot();

        Response response = putJson(PATH, owner(), "");

        assertThat(response.status()).as(response.text()).isEqualTo(400);
        assertThat(response.json().get("code").asString()).isEqualTo("VALIDATION_ERROR");
        assertUnchanged(before);
    }

    @Test
    void aMissingBodyAndContentTypeIs400AndChangesNothing() {
        approved(OperatingStatus.PAUSED);
        Snapshot before = snapshot();

        Response response = putWithoutBody(PATH, owner());

        assertThat(response.status()).as(response.text()).isEqualTo(400);
        assertThat(response.json().get("code").asString()).isEqualTo("VALIDATION_ERROR");
        assertUnchanged(before);
    }

    // ===== quán, quyền =====

    @ParameterizedTest(name = "chưa có hồ sơ, gửi {0} → 404 RESTAURANT_NOT_FOUND")
    @EnumSource(OperatingStatus.class)
    void aMerchantWithoutARestaurantGets404(OperatingStatus status) {
        Response response = toggle(owner(), status);

        assertError(response, 404, "RESTAURANT_NOT_FOUND");
        StoreState.assertNothingPersisted(jdbc, documentsDir());
    }

    @Test
    void anOwnerCanOnlyChangeTheirOwnRestaurant() {
        long mine = approved(OperatingStatus.PAUSED);
        long theirs = fixtures().restaurant(OWNER + 1).createdAt(T0).approval(ApprovalStatus.APPROVED)
                .operating(OperatingStatus.PAUSED).create().restaurant().getId();
        Map<String, Object> mineBefore = restaurantRow(mine);

        Response response = toggle(Identity.merchant(OWNER + 1), OperatingStatus.OPEN);

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(restaurantRow(theirs).get("operating_status")).isEqualTo("OPEN");
        assertThat(restaurantRow(mine)).as("quán của chủ quán khác không đổi").isEqualTo(mineBefore);
        assertThat(outboxCount()).isZero();
    }

    @Test
    void anotherMerchantWithoutARestaurantCannotChangeThisOne() {
        long id = approved(OperatingStatus.PAUSED);
        Snapshot before = snapshot();

        Response response = toggle(Identity.merchant(OWNER + 1), OperatingStatus.OPEN);

        assertError(response, 404, "RESTAURANT_NOT_FOUND");
        assertUnchanged(before);
        assertThat(restaurantRow(id).get("operating_status")).isEqualTo("PAUSED");
    }

    @Test
    void onlyAMerchantCanChangeTheOperatingStatus() {
        approved(OperatingStatus.PAUSED);
        Snapshot before = snapshot();

        assertError(toggle(admin(), OperatingStatus.OPEN), 403, "FORBIDDEN");
        assertError(toggle(Identity.customer(OWNER), OperatingStatus.OPEN), 403, "FORBIDDEN");
        assertError(toggle(Identity.anonymous(), OperatingStatus.OPEN), 401, "UNAUTHENTICATED");
        assertUnchanged(before);
    }

    // ===== version: các ca chuyển từ T064 (đường operating-status do T072 tạo) =====

    @Test
    void aTabHoldingTheOldVersionGetsStaleVersionWhenEditingAfterTheStatusChanged() {
        long id = approved(OperatingStatus.PAUSED);
        long staleVersion = versionSeenBy(owner());
        Response toggled = toggle(owner(), OperatingStatus.OPEN);
        assertThat(toggled.status()).as(toggled.text()).isEqualTo(200);
        assertThat(toggled.json().get("version").asLong()).isEqualTo(staleVersion + 1);
        Snapshot afterToggle = snapshot();

        Response edit = put(owner(), updateBody(staleVersion, "Sửa từ trang cũ"));

        assertError(edit, 409, "STALE_VERSION");
        assertUnchanged(afterToggle);
        assertThat(restaurantRow(id).get("operating_status")).as("trạng thái nhận đơn không bị ghi đè")
                .isEqualTo("OPEN");

        Response retry = put(owner(), updateBody(versionSeenBy(owner()), "Sửa sau khi mở lại"));
        assertThat(retry.status()).as(retry.text()).isEqualTo(200);
        assertThat(retry.json().get("operatingStatus").asString()).isEqualTo("OPEN");
        assertThat(retry.json().get("version").asLong()).isEqualTo(staleVersion + 2);
    }

    @Test
    void pausingAlsoMakesAnOldEditingTabStale() {
        approved(OperatingStatus.OPEN);
        long staleVersion = versionSeenBy(owner());
        assertThat(toggle(owner(), OperatingStatus.PAUSED).status()).isEqualTo(200);
        Snapshot afterToggle = snapshot();

        Response edit = put(owner(), updateBody(staleVersion, "Sửa từ trang cũ"));

        assertError(edit, 409, "STALE_VERSION");
        assertUnchanged(afterToggle);
    }

    @Test
    void anEditWithTheStoredVersionStillWorksAfterRepeatingTheSameStatus() {
        long id = approved(OperatingStatus.OPEN);
        long version = versionSeenBy(owner());
        Response repeat = toggle(owner(), OperatingStatus.OPEN);
        assertThat(repeat.status()).as(repeat.text()).isEqualTo(200);
        assertThat(repeat.json().get("version").asLong()).isEqualTo(version);

        Response edit = put(owner(), updateBody(version, "Sửa sau khi gửi lại đúng trạng thái"));

        assertThat(edit.status()).as(edit.text()).isEqualTo(200);
        assertThat(edit.json().get("version").asLong()).isEqualTo(version + 1);
        assertThat(edit.json().get("operatingStatus").asString()).isEqualTo("OPEN");
        assertThat(restaurantRow(id).get("name")).isEqualTo("Sửa sau khi gửi lại đúng trạng thái");
    }

    @Test
    void anEditDoesNotChangeTheOperatingStatusAndTheToggleKeepsTheEditedData() {
        long id = approved(OperatingStatus.OPEN);
        Response edit = put(owner(), updateBody(versionSeenBy(owner()), "Tên mới"));
        assertThat(edit.status()).as(edit.text()).isEqualTo(200);

        Response toggled = toggle(owner(), OperatingStatus.PAUSED);

        assertThat(toggled.status()).as(toggled.text()).isEqualTo(200);
        assertThat(toggled.json().get("name").asString()).isEqualTo("Tên mới");
        assertThat(toggled.json().get("operatingStatus").asString()).isEqualTo("PAUSED");
        assertCuisines(id, List.of(2, 1));
        assertThat(outboxCount()).isZero();
    }
}
