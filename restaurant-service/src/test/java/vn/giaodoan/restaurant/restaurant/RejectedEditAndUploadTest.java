package vn.giaodoan.restaurant.restaurant;

import static org.assertj.core.api.Assertions.assertThat;
import static vn.giaodoan.restaurant.document.DocumentStatus.APPROVED;
import static vn.giaodoan.restaurant.document.DocumentStatus.PENDING;
import static vn.giaodoan.restaurant.document.DocumentStatus.REJECTED;
import static vn.giaodoan.restaurant.document.DocumentStatus.SUPERSEDED;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.file.Files;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.document.DocumentStatus;
import vn.giaodoan.restaurant.document.DocumentType;
import vn.giaodoan.restaurant.support.MerchantIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantFixtures.Created;
import vn.giaodoan.restaurant.support.RestaurantRequests;
import vn.giaodoan.restaurant.support.RestaurantRequests.Multipart;
import vn.giaodoan.restaurant.support.StoreState;
import vn.giaodoan.restaurant.support.TableDump;
import vn.giaodoan.restaurant.support.TestFiles;

/**
 * US3, đường 4 và 6 của contracts/restaurant-api.md khi hồ sơ bị từ chối hoặc đang chờ duyệt: sửa thông tin và loại hình
 * ({@code PUT /restaurants/me}) và nộp giấy tờ thay thế ({@code POST /restaurants/me/documents/{docType}}).
 *
 * <p>Phủ: FR-017 (sửa thông tin, loại hình và thay giấy khi bị từ chối; giấy hợp lệ bị khóa; giấy cũ thành "đã được thay"
 * ngay, giấy mới là giấy chờ xem duy nhất), FR-025 (hồ sơ chờ duyệt thì khóa mọi sửa và nộp giấy, kể cả giấy đã bị từ chối),
 * FR-019 (giấy thay thế mở đường cho gửi lại; chi tiết ở {@code ResubmitTest}), FR-023 (phí giao), FR-007 và FR-003 (quy tắc
 * trường và loại hình như nộp hồ sơ), FR-009 và FR-010 (tệp), FR-011 (loại tệp theo nội dung), FR-014a, FR-014b (bất biến giấy),
 * FR-016 (chỉ chủ quán), FR-037 (không sự kiện), FR-040, FR-041. Nhánh quán {@code APPROVED} của {@code PUT} và nộp giấy do
 * {@code ApprovedRestaurantEditTest} (T070) và {@code NewDocumentTest} (T075) phủ.
 *
 * <p>Hồ sơ dựng bằng {@code RestaurantFixtures}. Mọi ca khẳng định phản hồi, bảng {@code restaurants},
 * {@code restaurant_cuisines}, {@code restaurant_documents}, {@code outbox_events} (KHÔNG đổi số dòng) và kho tệp: tệp của
 * giấy bị thay VẪN CÒN với nội dung nguyên vẹn, không có tệp {@code .part}, không tệp mồ côi; ca bị từ chối thì cả bảng lẫn
 * kho không đổi. Kỳ vọng lấy từ spec.md (FR-017, FR-019, FR-022, FR-023, FR-025), data-model.md mục 4, 5 và 8,
 * contracts/restaurant-api.md mục 2, 4, 6 và 17.
 */
class RejectedEditAndUploadTest extends MerchantIntegrationTest {

    private static final Object ABSENT = new Object();
    private static final String OLD_NOTE = "Địa chỉ không khớp giấy phép";

    // ----- dựng dữ liệu và ảnh chụp -----

    private Created rejected(long ownerId, int... cuisines) {
        return fixtures().restaurant(ownerId).createdAt(T0).approval(ApprovalStatus.REJECTED).reviewNote(OLD_NOTE)
                .deliveryFee(15000).cuisines(cuisines).create();
    }

    private Created rejectedWith(DocumentStatus[] license, DocumentStatus[] certificate) {
        return fixtures().restaurant(OWNER).createdAt(T0).approval(ApprovalStatus.REJECTED).reviewNote(OLD_NOTE)
                .license(license).safetyCertificate(certificate).create();
    }

    private record Snapshot(Map<String, List<Map<String, Object>>> tables, StoreState store) {
    }

    private Snapshot snapshot() {
        return new Snapshot(TableDump.take(jdbc), StoreState.take(jdbc, documentsDir()));
    }

    /** Cả bốn bảng (kể cả {@code version}, {@code updated_at}) và kho tệp không đổi, không có sự kiện. */
    private void assertUnchanged(Snapshot before) {
        assertThat(TableDump.take(jdbc)).as("không đổi dữ liệu nào").isEqualTo(before.tables());
        assertThat(StoreState.take(jdbc, documentsDir())).as("kho tệp không đổi (không tệp mới, không .part)")
                .isEqualTo(before.store());
        assertThat(outboxCount()).as("không sự kiện").isZero();
    }

    private static Map<String, Object> body(long version, String name, String field, Object value) {
        Map<String, Object> body = updateBody(version, name);
        if (value == ABSENT) {
            body.remove(field);
        } else {
            body.put(field, value);
        }
        return body;
    }

    // ===== PUT /restaurants/me khi hồ sơ bị từ chối: thành công =====

    @Test
    void editingARejectedRestaurantReplacesTheInformationAndKeepsItRejected() {
        Created created = rejected(OWNER, 1, 2);
        long id = created.restaurant().getId();
        JsonNode before = myView(owner());
        long version = before.get("version").asLong();
        Map<String, Object> rowBefore = restaurantRow(id);
        var documentsBefore = jdbc.queryForList("SELECT * FROM restaurant_documents ORDER BY id");
        StoreState storeBefore = StoreState.take(jdbc, documentsDir());

        Response response = put(owner(), updateBody(version, "  Quán Mới Của Cô Ba  "));

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.header("Content-Type")).startsWith("application/json");
        JsonNode view = response.json();
        assertThat(propertyNames(view)).isEqualTo(RESTAURANT_VIEW_FIELDS);
        assertThat(view.get("id").asLong()).isEqualTo(id);
        assertThat(view.get("name").asString()).as("tên bỏ khoảng trắng hai đầu").isEqualTo("Quán Mới Của Cô Ba");
        assertThat(view.get("phone").asString()).as("điện thoại chuẩn hóa").isEqualTo("0912345678");
        assertThat(view.get("street").asString()).isEqualTo("99 Lê Lợi");
        assertThat(view.get("ward").asString()).isEqualTo("Phường Bến Nghé");
        assertThat(view.get("province").asString()).isEqualTo("TP. Hồ Chí Minh");
        assertThat(view.get("deliveryFee").asLong()).isEqualTo(20000);
        assertThat(view.get("approvalStatus").asString()).as("vẫn bị từ chối tới khi gửi lại").isEqualTo("REJECTED");
        assertThat(view.get("reviewNote").asString()).isEqualTo(OLD_NOTE);
        assertThat(view.get("operatingStatus").asString()).isEqualTo("PAUSED");
        assertThat(view.get("version").asLong()).isEqualTo(version + 1);
        assertThat(view.get("cuisines")).hasSize(2);
        assertThat(view.get("cuisines").get(0).get("id").asInt()).isEqualTo(2);
        assertThat(view.get("cuisines").get(0).get("position").asInt()).isEqualTo(1);
        assertThat(view.get("cuisines").get(1).get("id").asInt()).isEqualTo(1);
        assertThat(view.get("cuisines").get(1).get("position").asInt()).isEqualTo(2);

        Map<String, Object> row = restaurantRow(id);
        assertThat(row.get("name")).isEqualTo("Quán Mới Của Cô Ba");
        assertThat(row.get("phone")).isEqualTo("0912345678");
        assertThat(row.get("street")).isEqualTo("99 Lê Lợi");
        assertThat(row.get("ward")).isEqualTo("Phường Bến Nghé");
        assertThat(row.get("province")).isEqualTo("TP. Hồ Chí Minh");
        assertThat(((Number) row.get("delivery_fee")).longValue()).isEqualTo(20000);
        assertThat(row.get("approval_status")).isEqualTo("REJECTED");
        assertThat(row.get("review_note")).isEqualTo(OLD_NOTE);
        assertThat(row.get("reviewed_by")).isEqualTo(rowBefore.get("reviewed_by"));
        assertThat(row.get("reviewed_at")).isEqualTo(rowBefore.get("reviewed_at"));
        assertThat(row.get("operating_status")).isEqualTo("PAUSED");
        assertThat(row.get("owner_id")).isEqualTo(rowBefore.get("owner_id"));
        assertThat(row.get("created_at")).isEqualTo(rowBefore.get("created_at"));
        assertThat(((Number) row.get("version")).longValue()).isEqualTo(version + 1);
        assertThat(instant(row.get("updated_at"))).isAfter(instant(rowBefore.get("updated_at")));
        assertCuisines(id, List.of(2, 1));

        assertThat(outboxCount()).as("sửa thông tin không ghi sự kiện").isZero();
        assertThat(jdbc.queryForList("SELECT * FROM restaurant_documents ORDER BY id")).as("giấy tờ không đổi")
                .isEqualTo(documentsBefore);
        assertThat(StoreState.take(jdbc, documentsDir())).as("kho tệp không đổi").isEqualTo(storeBefore);

        JsonNode reread = myView(owner());
        assertThat(reread.get("name").asString()).isEqualTo("Quán Mới Của Cô Ba");
        assertThat(reread.get("version").asLong()).isEqualTo(version + 1);
    }

    static Stream<Arguments> cuisineChanges() {
        return Stream.of(
                Arguments.of("đổi thứ tự hai loại", new int[] { 1, 2 }, List.of(2, 1)),
                Arguments.of("giữ nguyên thứ tự hai loại", new int[] { 1, 2 }, List.of(1, 2)),
                Arguments.of("từ hai xuống một (giữ loại phụ)", new int[] { 1, 2 }, List.of(2)),
                Arguments.of("từ hai xuống một (giữ loại chính)", new int[] { 1, 2 }, List.of(1)),
                Arguments.of("từ hai xuống một loại khác hẳn", new int[] { 1, 2 }, List.of(3)),
                Arguments.of("từ một lên hai, loại cũ thành phụ", new int[] { 1 }, List.of(2, 1)),
                Arguments.of("từ một lên hai, loại cũ giữ chính", new int[] { 1 }, List.of(1, 2)),
                Arguments.of("thay cả hai loại", new int[] { 1, 2 }, List.of(3, 4)),
                Arguments.of("loại phụ cũ lên làm loại chính, thêm loại mới", new int[] { 1, 2 }, List.of(2, 3)));
    }

    @ParameterizedTest(name = "đổi loại hình: {0}")
    @MethodSource("cuisineChanges")
    void changingTheCuisinesWritesExactlyTheNewOrderWithoutBreakingTheUniquePosition(String label, int[] from,
            List<Integer> to) {
        long id = rejected(OWNER, from).restaurant().getId();
        assertCuisines(id, java.util.Arrays.stream(from).boxed().toList());
        long version = versionSeenBy(owner());
        Map<String, Object> body = updateBody(version, "Quán đổi loại hình");
        body.put("cuisineIds", to);

        Response response = put(owner(), body);

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertCuisines(id, to);
        JsonNode cuisines = response.json().get("cuisines");
        assertThat(cuisines).hasSize(to.size());
        for (int i = 0; i < to.size(); i++) {
            assertThat(cuisines.get(i).get("id").asInt()).as("loại hình thứ %d trong phản hồi", i + 1).isEqualTo(to.get(i));
            assertThat(cuisines.get(i).get("position").asInt()).isEqualTo(i + 1);
        }
        assertThat(response.json().get("version").asLong()).isEqualTo(version + 1);
        assertThat(response.json().get("approvalStatus").asString()).isEqualTo("REJECTED");
        assertThat(outboxCount()).isZero();
        assertCuisines(id, to);
        assertThat(myView(owner()).get("cuisines")).hasSize(to.size());
    }

    /**
     * Chỉ {@code cuisineIds} đổi: mọi trường khác giống hệt giá trị đang lưu (lấy từ {@code GET /restaurants/me}). Vẫn là một
     * lần sửa được chấp nhận nên {@code version} PHẢI tăng đúng 1 (không dựa vào việc có cột nào của {@code restaurants} đổi
     * hay không), {@code updated_at} được đặt và {@code restaurant_cuisines} đúng thứ tự mới.
     */
    @Test
    void editingOnlyTheCuisinesStillRaisesTheVersionByExactlyOne() {
        long id = rejected(OWNER, 1, 2).restaurant().getId();
        JsonNode view = myView(owner());
        long version = view.get("version").asLong();
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("version", version);
        for (String field : List.of("name", "phone", "street", "ward", "province")) {
            body.put(field, view.get(field).asString());
        }
        body.put("deliveryFee", view.get("deliveryFee").asLong());
        body.put("cuisineIds", List.of(2, 1));
        Map<String, Object> rowBefore = restaurantRow(id);

        Response response = put(owner(), body);

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.json().get("version").asLong()).as("version trong phản hồi").isEqualTo(version + 1);
        Map<String, Object> row = restaurantRow(id);
        assertThat(((Number) row.get("version")).longValue()).as("version trong DB").isEqualTo(version + 1);
        for (String column : List.of("name", "phone", "street", "ward", "province", "delivery_fee", "approval_status",
                "review_note", "operating_status")) {
            assertThat(row.get(column)).as("cột %s giữ nguyên", column).isEqualTo(rowBefore.get(column));
        }
        assertThat(instant(row.get("updated_at"))).as("updated_at được đặt").isAfter(instant(rowBefore.get("updated_at")));
        assertCuisines(id, List.of(2, 1));
        assertThat(response.json().get("cuisines").get(0).get("id").asInt()).isEqualTo(2);
        assertThat(outboxCount()).isZero();
        assertThat(myView(owner()).get("version").asLong()).isEqualTo(version + 1);
    }

    @Test
    void anAbsentDeliveryFeeKeepsTheStoredValue() {
        long id = rejected(OWNER, 1).restaurant().getId();
        Map<String, Object> body = updateBody(versionSeenBy(owner()), "Quán không đổi phí");
        body.remove("deliveryFee");

        Response response = put(owner(), body);

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.json().get("deliveryFee").asLong()).isEqualTo(15000);
        assertThat(((Number) restaurantRow(id).get("delivery_fee")).longValue()).isEqualTo(15000);
        assertThat(restaurantRow(id).get("name")).isEqualTo("Quán không đổi phí");
        assertThat(outboxCount()).isZero();
    }

    @ParameterizedTest(name = "phí giao {0} được chấp nhận")
    @ValueSource(longs = { 0, 1, 1000000 })
    void deliveryFeeBoundariesAreAccepted(long fee) {
        long id = rejected(OWNER, 1).restaurant().getId();
        Map<String, Object> body = updateBody(versionSeenBy(owner()), "Quán phí biên");
        body.put("deliveryFee", fee);

        Response response = put(owner(), body);

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.json().get("deliveryFee").asLong()).isEqualTo(fee);
        assertThat(((Number) restaurantRow(id).get("delivery_fee")).longValue()).isEqualTo(fee);
    }

    @Test
    void textFieldsAtTheirMaximumLengthAreAccepted() {
        long id = rejected(OWNER, 1).restaurant().getId();
        Map<String, Object> body = updateBody(versionSeenBy(owner()), "N".repeat(150));
        body.put("street", "S".repeat(255));
        body.put("ward", "W".repeat(100));
        body.put("province", "P".repeat(100));

        Response response = put(owner(), body);

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(restaurantRow(id).get("name")).isEqualTo("N".repeat(150));
        assertThat(restaurantRow(id).get("street")).isEqualTo("S".repeat(255));
        assertThat(restaurantRow(id).get("ward")).isEqualTo("W".repeat(100));
        assertThat(restaurantRow(id).get("province")).isEqualTo("P".repeat(100));
    }

    @Test
    void dottedPhoneNumbersAreNormalizedLikeOnSubmit() {
        long id = rejected(OWNER, 1).restaurant().getId();
        Map<String, Object> body = updateBody(versionSeenBy(owner()), "Quán đổi số");
        body.put("phone", "0901.234.567");

        Response response = put(owner(), body);

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.json().get("phone").asString()).isEqualTo("0901234567");
        assertThat(restaurantRow(id).get("phone")).isEqualTo("0901234567");
    }

    /** Hợp đồng mục 0: service không nhận mã chủ quán, trạng thái hay lý do từ thân yêu cầu (trường lạ bị bỏ qua). */
    @Test
    void identityAndStatusFieldsInTheBodyAreIgnored() {
        long id = rejected(OWNER, 1).restaurant().getId();
        Map<String, Object> body = updateBody(versionSeenBy(owner()), "Quán thử trường lạ");
        body.put("ownerId", 99);
        body.put("id", 999999);
        body.put("approvalStatus", "APPROVED");
        body.put("operatingStatus", "OPEN");
        body.put("reviewNote", "tự viết");
        body.put("reviewedBy", 5);

        Response response = put(owner(), body);

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        Map<String, Object> row = restaurantRow(id);
        assertThat(((Number) row.get("owner_id")).longValue()).isEqualTo(OWNER);
        assertThat(row.get("approval_status")).isEqualTo("REJECTED");
        assertThat(row.get("operating_status")).isEqualTo("PAUSED");
        assertThat(row.get("review_note")).isEqualTo(OLD_NOTE);
        assertThat(((Number) row.get("reviewed_by")).longValue()).isEqualTo(1L);
        assertThat(row.get("name")).isEqualTo("Quán thử trường lạ");
    }

    // ===== PUT /restaurants/me: trường sai =====

    static Stream<Arguments> invalidFields() {
        return Stream.of(
                Arguments.of("name rỗng", "name", ""),
                Arguments.of("name toàn khoảng trắng", "name", "   "),
                Arguments.of("name 151 ký tự", "name", "N".repeat(151)),
                Arguments.of("name thiếu", "name", ABSENT),
                Arguments.of("name null", "name", null),
                Arguments.of("phone quá ngắn", "phone", "123"),
                Arguments.of("phone thiếu chữ số", "phone", "0901 23"),
                Arguments.of("phone không bắt đầu bằng 0", "phone", "1901234567"),
                Arguments.of("phone 11 chữ số", "phone", "09012345678"),
                Arguments.of("phone là chữ", "phone", "abc"),
                Arguments.of("phone thiếu", "phone", ABSENT),
                Arguments.of("street rỗng", "street", ""),
                Arguments.of("street 256 ký tự", "street", "S".repeat(256)),
                Arguments.of("street thiếu", "street", ABSENT),
                Arguments.of("ward rỗng", "ward", ""),
                Arguments.of("ward 101 ký tự", "ward", "W".repeat(101)),
                Arguments.of("ward thiếu", "ward", ABSENT),
                Arguments.of("province rỗng", "province", ""),
                Arguments.of("province 101 ký tự", "province", "P".repeat(101)),
                Arguments.of("province thiếu", "province", ABSENT),
                Arguments.of("deliveryFee âm", "deliveryFee", -1),
                Arguments.of("deliveryFee 1000001", "deliveryFee", 1000001),
                Arguments.of("deliveryFee không nguyên (1.5)", "deliveryFee", 1.5),
                Arguments.of("deliveryFee là chữ", "deliveryFee", "abc"),
                Arguments.of("deliveryFee vượt 64 bit", "deliveryFee", new BigInteger("99999999999999999999")),
                Arguments.of("cuisineIds rỗng", "cuisineIds", List.of()),
                Arguments.of("cuisineIds ba mã", "cuisineIds", List.of(1, 2, 3)),
                Arguments.of("cuisineIds trùng", "cuisineIds", List.of(1, 1)),
                Arguments.of("cuisineIds không tồn tại", "cuisineIds", List.of(999)),
                Arguments.of("cuisineIds mã 0", "cuisineIds", List.of(0)),
                Arguments.of("cuisineIds thiếu", "cuisineIds", ABSENT));
    }

    @ParameterizedTest(name = "PUT khi bị từ chối, {0} → 400 tại trường đó")
    @MethodSource("invalidFields")
    void anInvalidFieldIs400AtThatFieldAndChangesNothing(String label, String field, Object value) {
        rejected(OWNER, 1, 2);
        long version = versionSeenBy(owner());
        Snapshot before = snapshot();

        Response response = put(owner(), body(version, "Tên hợp lệ", field, value));

        assertError(response, 400, "VALIDATION_ERROR", field);
        assertUnchanged(before);
    }

    @Test
    void severalInvalidFieldsAreAllReportedAtOnce() {
        rejected(OWNER, 1);
        long version = versionSeenBy(owner());
        Map<String, Object> body = updateBody(version, "");
        body.put("phone", "123");
        body.put("cuisineIds", List.of());
        Snapshot before = snapshot();

        Response response = put(owner(), body);

        assertError(response, 400, "VALIDATION_ERROR", "name", "phone", "cuisineIds");
        assertUnchanged(before);
    }

    @Test
    void aCuisineThatIsNotActiveIs400AtCuisineIdsAndChangesNothing() {
        rejected(OWNER, 1, 2);
        long version = versionSeenBy(owner());
        Snapshot before = snapshot();
        jdbc.update("UPDATE cuisine_types SET is_active = FALSE WHERE id = 3");
        try {
            Map<String, Object> body = updateBody(version, "Tên hợp lệ");
            body.put("cuisineIds", List.of(3, 1));

            Response response = put(owner(), body);

            assertError(response, 400, "VALIDATION_ERROR", "cuisineIds");
            assertUnchanged(before);
        } finally {
            jdbc.update("UPDATE cuisine_types SET is_active = TRUE WHERE id = 3");
        }
    }

    @Test
    void aBrokenJsonBodyIs400() {
        rejected(OWNER, 1);
        Snapshot before = snapshot();

        Response response = putJson(ME, owner(), "{ \"version\": ");

        assertThat(response.status()).as(response.text()).isEqualTo(400);
        assertThat(response.json().get("code").asString()).isEqualTo("VALIDATION_ERROR");
        assertThat(response.text()).as("không lộ thân yêu cầu").doesNotContain("\"version\": ");
        assertUnchanged(before);
    }

    // ===== PUT /restaurants/me: trạng thái và quyền =====

    @Test
    void editingWhenTheRestaurantIsPendingIs409LockedEvenIfADocumentWasRejected() {
        fixtures().restaurant(OWNER).createdAt(T0).license(REJECTED).safetyCertificate(PENDING).create();
        long version = versionSeenBy(owner());
        Snapshot before = snapshot();

        Response response = put(owner(), updateBody(version, "Thử sửa khi chờ duyệt"));

        assertError(response, 409, "RESTAURANT_LOCKED");
        assertUnchanged(before);
    }

    @Test
    void editingWhenThereIsNoRestaurantIs404() {
        Response response = put(owner(), updateBody(0, "Quán chưa có hồ sơ"));

        assertError(response, 404, "RESTAURANT_NOT_FOUND");
        StoreState.assertNothingPersisted(jdbc, documentsDir());
    }

    @Test
    void anOwnerCanOnlyEditTheirOwnRestaurant() {
        long mine = rejected(OWNER, 1, 2).restaurant().getId();
        long theirs = rejected(OWNER + 1, 3).restaurant().getId();
        Identity other = Identity.merchant(OWNER + 1);
        var mineBefore = restaurantRow(mine);
        var mineCuisines = cuisineIdsOf(mine);

        Response response = put(other, updateBody(versionSeenBy(other), "Quán của người khác"));

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(restaurantRow(theirs).get("name")).isEqualTo("Quán của người khác");
        assertThat(restaurantRow(mine)).as("quán của chủ quán khác không đổi").isEqualTo(mineBefore);
        assertThat(cuisineIdsOf(mine)).isEqualTo(mineCuisines);
        assertCuisines(theirs, List.of(2, 1));
    }

    @Test
    void onlyAMerchantCanEdit() {
        rejected(OWNER, 1);
        Map<String, Object> body = updateBody(0, "Quán thử vai trò");
        Snapshot before = snapshot();

        assertError(put(admin(), body), 403, "FORBIDDEN");
        assertError(put(Identity.customer(OWNER), body), 403, "FORBIDDEN");
        assertError(put(Identity.anonymous(), body), 401, "UNAUTHENTICATED");
        assertUnchanged(before);
    }

    // ===== POST /restaurants/me/documents/{docType}: hồ sơ bị từ chối, thành công =====

    @Test
    void replacingARejectedDocumentSupersedesTheOldOneAndKeepsItsFile() throws IOException {
        Created created = fixtures().restaurant(OWNER).createdAt(T0).approval(ApprovalStatus.REJECTED)
                .reviewNote(OLD_NOTE).license(REJECTED).safetyCertificate(APPROVED).create();
        long id = created.restaurant().getId();
        long oldId = created.document(DocumentType.BUSINESS_LICENSE, REJECTED).getId();
        String oldKey = (String) documentRow(oldId).get("file_url");
        byte[] oldBytes = Files.readAllBytes(documentsDir().resolve(oldKey));
        List<String> filesBefore = StoreState.filesIn(documentsDir());
        Map<String, Object> restaurantBefore = restaurantRow(id);
        long certificateId = created.document(DocumentType.FOOD_SAFETY_CERTIFICATE,
                APPROVED).getId();
        Map<String, Object> certificateBefore = documentRow(certificateId);
        Instant beforeCall = Instant.now().minusSeconds(5);

        Response response = upload(owner(), "BUSINESS_LICENSE",
                RestaurantRequests.upload("gpkd-moi.png", "image/png", TestFiles.png()));

        assertThat(response.status()).as(response.text()).isEqualTo(201);
        assertThat(response.header("Content-Type")).startsWith("application/json");
        JsonNode view = response.json();
        assertThat(propertyNames(view)).isEqualTo(DOCUMENT_VIEW_FIELDS);
        assertThat(view.get("id").asLong()).isNotEqualTo(oldId);
        assertThat(view.get("docType").asString()).isEqualTo("BUSINESS_LICENSE");
        assertThat(view.get("fileName").asString()).isEqualTo("gpkd-moi.png");
        assertThat(view.get("contentType").asString()).isEqualTo("image/png");
        assertThat(view.get("fileSizeBytes").asLong()).isEqualTo(TestFiles.png().length);
        assertThat(view.get("status").asString()).isEqualTo("PENDING");
        assertThat(view.get("reviewNote").isNull()).isTrue();
        assertThat(view.get("reviewedBy").isNull()).isTrue();
        assertThat(view.get("reviewedAt").isNull()).isTrue();
        assertThat(Instant.parse(view.get("uploadedAt").asString())).isAfter(beforeCall)
                .isBefore(Instant.now().plusSeconds(5));
        assertThat(response.text()).as("không lộ đường dẫn lưu").doesNotContain(documentsDir().toString())
                .doesNotContain(oldKey);

        assertThat(statusesOf(id, "BUSINESS_LICENSE")).as("giấy cũ SUPERSEDED, giấy mới PENDING")
                .containsExactly("SUPERSEDED", "PENDING");
        assertThat(documentRow(oldId).get("status")).isEqualTo("SUPERSEDED");
        Map<String, Object> newRow = documentRow(view.get("id").asLong());
        assertThat(newRow.get("status")).isEqualTo("PENDING");
        assertThat(newRow.get("doc_type")).isEqualTo("BUSINESS_LICENSE");
        assertThat(newRow.get("content_type")).isEqualTo("image/png");
        assertThat(((Number) newRow.get("file_size_bytes")).longValue()).isEqualTo(TestFiles.png().length);
        assertThat((String) newRow.get("file_url")).as("tên tệp mới: UUID + đuôi theo loại nội dung")
                .matches("[0-9a-fA-F-]{36}\\.png");
        assertThat(documentRow(certificateId)).as("giấy kia không đổi").isEqualTo(certificateBefore);
        assertThat(statusesOf(id, "FOOD_SAFETY_CERTIFICATE")).containsExactly("APPROVED");

        assertThat(Files.readAllBytes(documentsDir().resolve(oldKey))).as("tệp của giấy bị thay vẫn còn nguyên")
                .isEqualTo(oldBytes);
        List<String> filesAfter = StoreState.filesIn(documentsDir());
        assertThat(filesAfter).hasSize(filesBefore.size() + 1).containsAll(filesBefore)
                .contains((String) newRow.get("file_url"));
        assertThat(Files.readAllBytes(documentsDir().resolve((String) newRow.get("file_url"))))
                .isEqualTo(TestFiles.png());
        assertStoreMatchesRows();

        Map<String, Object> restaurantAfter = restaurantRow(id);
        assertThat(restaurantAfter.get("approval_status")).isEqualTo("REJECTED");
        assertThat(restaurantAfter.get("review_note")).isEqualTo(restaurantBefore.get("review_note"));
        assertThat(restaurantAfter.get("reviewed_by")).isEqualTo(restaurantBefore.get("reviewed_by"));
        assertThat(restaurantAfter.get("operating_status")).isEqualTo("PAUSED");
        assertThat(outboxCount()).isZero();
        assertDocumentInvariant(id);

        JsonNode mine = myView(owner());
        assertThat(mine.get("documents")).as("không hiển thị giấy SUPERSEDED").hasSize(2);
        assertThat(mine.get("approvalStatus").asString()).isEqualTo("REJECTED");
    }

    @Test
    void replacingAPendingDocumentLeavesExactlyOnePendingAndKeepsTheOldFile() {
        long id = rejectedWith(new DocumentStatus[] { PENDING }, new DocumentStatus[] { PENDING }).restaurant().getId();
        List<String> filesBefore = StoreState.filesIn(documentsDir());

        Response response = upload(owner(), "FOOD_SAFETY_CERTIFICATE",
                RestaurantRequests.upload("attp-moi.jpg", "image/jpeg", TestFiles.jpeg()));

        assertThat(response.status()).as(response.text()).isEqualTo(201);
        assertThat(response.json().get("status").asString()).isEqualTo("PENDING");
        assertThat(response.json().get("contentType").asString()).isEqualTo("image/jpeg");
        assertThat(statusesOf(id, "FOOD_SAFETY_CERTIFICATE")).containsExactly("SUPERSEDED", "PENDING");
        assertThat(statusesOf(id, "BUSINESS_LICENSE")).as("giấy kia không đổi").containsExactly("PENDING");
        assertThat((String) documentRow(response.json().get("id").asLong()).get("file_url")).endsWith(".jpg");
        assertThat(StoreState.filesIn(documentsDir())).hasSize(filesBefore.size() + 1).containsAll(filesBefore);
        assertStoreMatchesRows();
        assertDocumentInvariant(id);
        assertThat(outboxCount()).isZero();
    }

    @Test
    void replacingWithAHistoryOfSupersededRowsKeepsEveryOldFile() {
        long id = rejectedWith(new DocumentStatus[] { SUPERSEDED, REJECTED }, new DocumentStatus[] { APPROVED })
                .restaurant().getId();
        List<String> filesBefore = StoreState.filesIn(documentsDir());

        Response response = uploadPdf(owner(), "BUSINESS_LICENSE");

        assertThat(response.status()).as(response.text()).isEqualTo(201);
        assertThat(statusesOf(id, "BUSINESS_LICENSE")).containsExactly("SUPERSEDED", "SUPERSEDED", "PENDING");
        assertThat(StoreState.filesIn(documentsDir())).hasSize(filesBefore.size() + 1).containsAll(filesBefore);
        assertStoreMatchesRows();
        assertDocumentInvariant(id);
    }

    @Test
    void anApprovedDocumentOfTheOtherTypeDoesNotBlockReplacingThisOne() {
        long id = rejectedWith(new DocumentStatus[] { APPROVED }, new DocumentStatus[] { REJECTED }).restaurant().getId();

        Response response = uploadPdf(owner(), "FOOD_SAFETY_CERTIFICATE");

        assertThat(response.status()).as(response.text()).isEqualTo(201);
        assertThat(statusesOf(id, "FOOD_SAFETY_CERTIFICATE")).containsExactly("SUPERSEDED", "PENDING");
        assertThat(statusesOf(id, "BUSINESS_LICENSE")).containsExactly("APPROVED");
        assertDocumentInvariant(id);
    }

    @ParameterizedTest(name = "tệp {0} nhận theo nội dung, đuôi {3}")
    @MethodSource("acceptedFiles")
    void theStoredTypeAndExtensionFollowTheContentNotTheNameOrDeclaration(String filename, String declared,
            byte[] data, String extension, String contentType) {
        long id = rejectedWith(new DocumentStatus[] { REJECTED }, new DocumentStatus[] { APPROVED }).restaurant().getId();

        Response response = upload(owner(), "BUSINESS_LICENSE", RestaurantRequests.upload(filename, declared, data));

        assertThat(response.status()).as(response.text()).isEqualTo(201);
        assertThat(response.json().get("contentType").asString()).isEqualTo(contentType);
        assertThat(response.json().get("fileName").asString()).isEqualTo(filename);
        Map<String, Object> row = documentRow(response.json().get("id").asLong());
        assertThat((String) row.get("file_url")).endsWith("." + extension);
        assertThat(row.get("content_type")).isEqualTo(contentType);
        assertStoreMatchesRows();
        assertDocumentInvariant(id);
    }

    static Stream<Arguments> acceptedFiles() {
        return Stream.of(
                Arguments.of("giay.pdf", "application/pdf", TestFiles.pdf(), "pdf", "application/pdf"),
                Arguments.of("giay.jpg", "image/jpeg", TestFiles.jpeg(), "jpg", "image/jpeg"),
                Arguments.of("giay.png", "image/png", TestFiles.png(), "png", "image/png"),
                Arguments.of("pdf-that-ra-la-exe.exe", "application/octet-stream", TestFiles.pdf(), "pdf",
                        "application/pdf"));
    }

    @Test
    void aFileOfExactlyTenMebibytesIsAccepted() {
        long id = rejectedWith(new DocumentStatus[] { REJECTED }, new DocumentStatus[] { APPROVED }).restaurant().getId();
        Multipart form = new Multipart().filePadded("file", "lon.pdf", "application/pdf", TestFiles.PDF_HEADER,
                10 * TestFiles.MIB);

        Response response = upload(owner(), "BUSINESS_LICENSE", form);

        assertThat(response.status()).as(response.text()).isEqualTo(201);
        assertThat(response.json().get("fileSizeBytes").asLong()).isEqualTo(10485760L);
        assertThat(statusesOf(id, "BUSINESS_LICENSE")).containsExactly("SUPERSEDED", "PENDING");
        assertStoreMatchesRows();
    }

    // ===== POST documents: bị từ chối với giấy hợp lệ =====

    static Stream<Arguments> approvedCurrentDocuments() {
        return Stream.of(
                Arguments.of("giấy hiện hành duy nhất là APPROVED", new DocumentStatus[] { APPROVED }),
                Arguments.of("APPROVED còn một dòng REJECTED cũ", new DocumentStatus[] { REJECTED, APPROVED }),
                Arguments.of("APPROVED sau một dòng SUPERSEDED", new DocumentStatus[] { SUPERSEDED, APPROVED }));
    }

    @ParameterizedTest(name = "nộp giấy khi {0} → 409 DOCUMENT_LOCKED")
    @MethodSource("approvedCurrentDocuments")
    void anApprovedCurrentDocumentIsLockedWhileTheRestaurantIsRejected(String label, DocumentStatus[] license) {
        long id = rejectedWith(license, new DocumentStatus[] { REJECTED }).restaurant().getId();
        Snapshot before = snapshot();

        Response response = uploadPdf(owner(), "BUSINESS_LICENSE");

        assertError(response, 409, "DOCUMENT_LOCKED");
        assertUnchanged(before);
        assertStoreMatchesRows();
        assertDocumentInvariant(id);
    }

    // ===== POST documents: dữ liệu sai =====

    static Stream<Arguments> invalidUploads() {
        return Stream.of(
                Arguments.of("thiếu phần file", (Supplier<Multipart>) () -> new Multipart().field("ghiChu", "x")),
                Arguments.of("tệp gửi sai tên phần (document)", (Supplier<Multipart>) () -> new Multipart()
                        .file("document", "gpkd.pdf", "application/pdf", TestFiles.pdf())),
                Arguments.of("chữ đội lốt PDF (gia.pdf)", (Supplier<Multipart>) () -> RestaurantRequests
                        .upload("gia.pdf", "application/pdf", TestFiles.textPretendingToBePdf())),
                Arguments.of("tệp rỗng", (Supplier<Multipart>) () -> RestaurantRequests.upload("rong.pdf",
                        "application/pdf", TestFiles.empty())),
                Arguments.of("khai PDF nhưng nội dung là PNG", (Supplier<Multipart>) () -> RestaurantRequests
                        .upload("a.pdf", "application/pdf", TestFiles.png())),
                Arguments.of("tệp thực thi đặt tên .pdf", (Supplier<Multipart>) () -> RestaurantRequests.upload("a.pdf",
                        "application/pdf", new byte[] { 'M', 'Z', (byte) 0x90, 0, 3, 0, 0, 0 })));
    }

    @ParameterizedTest(name = "nộp giấy, {0} → 400 tại file")
    @MethodSource("invalidUploads")
    void anInvalidFileIs400AtFileAndTheCurrentDocumentIsUntouched(String label, Supplier<Multipart> form) {
        long id = rejectedWith(new DocumentStatus[] { REJECTED }, new DocumentStatus[] { APPROVED }).restaurant().getId();
        Snapshot before = snapshot();

        Response response = upload(owner(), "BUSINESS_LICENSE", form.get());

        assertError(response, 400, "VALIDATION_ERROR", "file");
        assertUnchanged(before);
        assertThat(statusesOf(id, "BUSINESS_LICENSE")).as("giấy cũ không đổi").containsExactly("REJECTED");
        assertStoreMatchesRows();
    }

    @Test
    void aFileOverTenMebibytesIs413WithTheFileFieldAndTheOldDocumentIsUntouched() {
        long id = rejectedWith(new DocumentStatus[] { REJECTED }, new DocumentStatus[] { APPROVED }).restaurant().getId();
        Snapshot before = snapshot();
        Multipart form = new Multipart().filePadded("file", "qua-lon.pdf", "application/pdf", TestFiles.PDF_HEADER,
                10 * TestFiles.MIB + 1);

        Response response = upload(owner(), "BUSINESS_LICENSE", form);

        assertError(response, 413, "PAYLOAD_TOO_LARGE", "file");
        assertUnchanged(before);
        assertThat(statusesOf(id, "BUSINESS_LICENSE")).containsExactly("REJECTED");
        assertStoreMatchesRows();
    }

    @ParameterizedTest(name = "docType {0} → 400 tại docType")
    @ValueSource(strings = { "business_license", "OTHER", "123", "BUSINESS-LICENSE" })
    void anInvalidDocTypeIs400AtDocTypeAndChangesNothing(String docType) {
        rejectedWith(new DocumentStatus[] { REJECTED }, new DocumentStatus[] { APPROVED });
        Snapshot before = snapshot();

        Response response = upload(owner(), docType, RestaurantRequests.upload("moi.pdf", "application/pdf",
                TestFiles.pdf()));

        assertError(response, 400, "VALIDATION_ERROR", "docType");
        assertUnchanged(before);
    }

    @Test
    void aNonMultipartBodyIs415() {
        rejectedWith(new DocumentStatus[] { REJECTED }, new DocumentStatus[] { APPROVED });
        Snapshot before = snapshot();

        Response response = postJson(RestaurantRequests.documentPath("BUSINESS_LICENSE"), owner(), "{}");

        assertError(response, 415, "UNSUPPORTED_MEDIA_TYPE");
        assertUnchanged(before);
    }

    // ===== POST documents: trạng thái và quyền =====

    static Stream<Arguments> pendingRestaurantDocuments() {
        return Stream.of(
                Arguments.of("giấy phép PENDING", new DocumentStatus[] { PENDING }),
                Arguments.of("giấy phép đã bị Admin từ chối nhưng hồ sơ chưa bị từ chối", new DocumentStatus[] { REJECTED }),
                Arguments.of("giấy phép APPROVED", new DocumentStatus[] { APPROVED }));
    }

    @ParameterizedTest(name = "hồ sơ PENDING, {0} → nộp giấy 409 RESTAURANT_LOCKED")
    @MethodSource("pendingRestaurantDocuments")
    void uploadingWhileTheRestaurantIsPendingIs409LockedAndWritesNoFile(String label, DocumentStatus[] license) {
        fixtures().restaurant(OWNER).createdAt(T0).license(license).safetyCertificate(PENDING).create();
        Snapshot before = snapshot();

        Response response = uploadPdf(owner(), "BUSINESS_LICENSE");

        assertError(response, 409, "RESTAURANT_LOCKED");
        assertUnchanged(before);
        assertStoreMatchesRows();
    }

    @Test
    void uploadingWhenThereIsNoRestaurantIs404AndWritesNoFile() {
        Response response = uploadPdf(owner(), "BUSINESS_LICENSE");

        assertError(response, 404, "RESTAURANT_NOT_FOUND");
        StoreState.assertNothingPersisted(jdbc, documentsDir());
    }

    @Test
    void anOwnerCanOnlyReplaceTheirOwnDocuments() {
        long mine = rejected(OWNER, 1).restaurant().getId();
        long theirs = rejected(OWNER + 1, 2).restaurant().getId();
        var mineBefore = jdbc.queryForList("SELECT * FROM restaurant_documents WHERE restaurant_id = ? ORDER BY id", mine);
        Identity other = Identity.merchant(OWNER + 1);

        Response response = uploadPdf(other, "BUSINESS_LICENSE");

        assertThat(response.status()).as(response.text()).isEqualTo(201);
        assertThat(statusesOf(theirs, "BUSINESS_LICENSE")).containsExactly("SUPERSEDED", "PENDING");
        assertThat(jdbc.queryForList("SELECT * FROM restaurant_documents WHERE restaurant_id = ? ORDER BY id", mine))
                .as("giấy của chủ quán khác không đổi").isEqualTo(mineBefore);
        assertStoreMatchesRows();
    }

    @Test
    void onlyAMerchantCanUploadDocuments() {
        rejected(OWNER, 1);
        Snapshot before = snapshot();

        assertError(upload(admin(), "BUSINESS_LICENSE", RestaurantRequests.upload("a.pdf", "application/pdf",
                TestFiles.pdf())), 403, "FORBIDDEN");
        assertError(upload(Identity.customer(OWNER), "BUSINESS_LICENSE", RestaurantRequests.upload("a.pdf",
                "application/pdf", TestFiles.pdf())), 403, "FORBIDDEN");
        assertError(upload(Identity.anonymous(), "BUSINESS_LICENSE", RestaurantRequests.upload("a.pdf",
                "application/pdf", TestFiles.pdf())), 401, "UNAUTHENTICATED");
        assertUnchanged(before);
    }

    /**
     * CA TẠM (chỉ đúng tới khi làm T078): quán {@code APPROVED} nộp giấy trả {@code 409 RESTAURANT_STATE_INVALID}, không đổi
     * gì và không để lại tệp (kể cả {@code .part}). T075 xóa ca này vì T078 thay nhánh đó bằng nhánh thật (201).
     */
    @Test
    void temporaryUntilT078AnApprovedRestaurantUploadIs409StateInvalidAndWritesNoFile() {
        fixtures().restaurant(OWNER).createdAt(T0).approval(ApprovalStatus.APPROVED).create();
        Snapshot before = snapshot();

        Response response = uploadPdf(owner(), "BUSINESS_LICENSE");

        assertError(response, 409, "RESTAURANT_STATE_INVALID");
        assertUnchanged(before);
        assertStoreMatchesRows();
    }
}
