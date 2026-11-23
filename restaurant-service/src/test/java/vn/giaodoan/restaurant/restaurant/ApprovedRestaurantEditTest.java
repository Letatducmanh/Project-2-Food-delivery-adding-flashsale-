package vn.giaodoan.restaurant.restaurant;

import static org.assertj.core.api.Assertions.assertThat;
import static vn.giaodoan.restaurant.document.DocumentStatus.APPROVED;
import static vn.giaodoan.restaurant.document.DocumentStatus.PENDING;

import java.math.BigInteger;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.support.MerchantIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantFixtures.Created;
import vn.giaodoan.restaurant.support.StoreState;
import vn.giaodoan.restaurant.support.TableDump;

/**
 * US4, đường 4 của contracts/restaurant-api.md khi quán đã duyệt: sửa thông tin và loại hình ({@code PUT /restaurants/me})
 * có hiệu lực ngay, không đổi trạng thái duyệt, không đòi Admin duyệt lại, không sự kiện.
 *
 * <p>Phủ: FR-022 (sửa tên, địa chỉ, số điện thoại, phí giao, loại hình; hiệu lực ngay; không đổi trạng thái duyệt; không vào
 * hàng chờ; không sự kiện; phí giao vắng thì giữ nguyên), FR-023 (phí giao nguyên đồng, 0 đến 1 000 000), FR-042 (khóa lạc
 * quan bằng {@code version}; sửa đổi thật sự làm {@code version} tăng đúng 1), FR-016 (chỉ chủ quán), FR-007 và FR-003 (quy tắc
 * trường và loại hình như nộp hồ sơ), FR-037 (không sự kiện), FR-040, FR-041; data-model.md mục 5 (bảng thao tác theo trạng
 * thái, quy tắc {@code version}) và mục 6.
 *
 * <p>Hồ sơ {@code APPROVED} dựng bằng {@code RestaurantFixtures} (kể cả đang {@code OPEN}). Mọi ca khẳng định phản hồi, cả
 * bốn bảng, kho tệp và {@code outbox_events} (KHÔNG đổi số dòng). Ca bị từ chối khẳng định cả bốn bảng và kho tệp giống hệt
 * trước. Kỳ vọng lấy từ spec.md (FR-022, FR-023, FR-042), data-model.md mục 5 và 6 và contracts/restaurant-api.md mục 4;
 * nhánh {@code APPROVED} của {@code PUT} dùng chung mã với nhánh {@code REJECTED} (T066) nên phần lớn ca xanh ngay từ lần chạy đầu
 * (viết trước mã ở T070, không cần mã mới); quyền sửa theo vai trò, thân hỏng và quán chưa có hồ sơ đã được {@code RejectedEditAndUploadTest} phủ ở cùng một
 * đường.
 */
class ApprovedRestaurantEditTest extends MerchantIntegrationTest {

    /** {@code search_text} do trigger {@code trg_restaurants_search_text} của V1 tự suy ra từ cột name, nên đổi theo tên. */
    private static final Set<String> CHANGED_BY_EDIT = Set.of("name", "phone", "street", "ward", "province",
            "delivery_fee", "version", "updated_at", "search_text");

    private record Snapshot(Map<String, List<Map<String, Object>>> tables, StoreState store) {
    }

    private Snapshot snapshot() {
        return new Snapshot(TableDump.take(jdbc), StoreState.take(jdbc, documentsDir()));
    }

    private void assertUnchanged(Snapshot before) {
        assertThat(TableDump.take(jdbc)).as("không đổi dữ liệu nào").isEqualTo(before.tables());
        assertThat(StoreState.take(jdbc, documentsDir())).as("kho tệp không đổi").isEqualTo(before.store());
        assertThat(outboxCount()).as("không sự kiện").isZero();
    }

    private Created approved(OperatingStatus operating) {
        return fixtures().restaurant(OWNER).createdAt(T0).approval(ApprovalStatus.APPROVED).operating(operating)
                .deliveryFee(5000).cuisines(1, 2).create();
    }

    private Created approved(long ownerId) {
        return fixtures().restaurant(ownerId).createdAt(T0).approval(ApprovalStatus.APPROVED)
                .operating(OperatingStatus.PAUSED).deliveryFee(5000).cuisines(1, 2).create();
    }

    /** Thân sửa mọi trường: tên, điện thoại, địa chỉ, phí giao 15000, loại hình {@code [2, 1]}. */
    private Map<String, Object> fullEdit(long version, String name) {
        Map<String, Object> body = updateBody(version, name);
        body.put("deliveryFee", 15000);
        return body;
    }

    // ===== sửa có hiệu lực ngay, quán vẫn đã duyệt =====

    @ParameterizedTest(name = "quán APPROVED đang {0}: sửa đủ trường có hiệu lực ngay, vẫn APPROVED")
    @EnumSource(OperatingStatus.class)
    void editingAnApprovedRestaurantTakesEffectImmediatelyAndKeepsItApprovedAndUnchangedOtherwise(
            OperatingStatus operating) {
        Created created = approved(operating);
        long id = created.restaurant().getId();
        long pendingOther = fixtures().restaurant(99).createdAt(T0).create().restaurant().getId();
        assertThat(queueIds(adminQueue())).as("đối chứng: hàng chờ có hồ sơ PENDING").containsExactly(pendingOther);
        JsonNode before = myView(owner());
        long version = before.get("version").asLong();
        Map<String, Object> rowBefore = restaurantRow(id);
        var documentsBefore = jdbc.queryForList("SELECT * FROM restaurant_documents ORDER BY id");
        StoreState storeBefore = StoreState.take(jdbc, documentsDir());

        Response response = put(owner(), fullEdit(version, "Quán đã duyệt đổi tên"));

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        JsonNode view = response.json();
        assertThat(propertyNames(view)).isEqualTo(RESTAURANT_VIEW_FIELDS);
        assertThat(view.get("name").asString()).isEqualTo("Quán đã duyệt đổi tên");
        assertThat(view.get("phone").asString()).isEqualTo("0912345678");
        assertThat(view.get("street").asString()).isEqualTo("99 Lê Lợi");
        assertThat(view.get("ward").asString()).isEqualTo("Phường Bến Nghé");
        assertThat(view.get("province").asString()).isEqualTo("TP. Hồ Chí Minh");
        assertThat(view.get("deliveryFee").asLong()).isEqualTo(15000);
        assertThat(view.get("cuisines").get(0).get("id").asInt()).isEqualTo(2);
        assertThat(view.get("cuisines").get(1).get("id").asInt()).isEqualTo(1);
        assertThat(view.get("approvalStatus").asString()).as("vẫn đã duyệt").isEqualTo("APPROVED");
        assertThat(view.get("operatingStatus").asString()).as("nhận đơn giữ nguyên").isEqualTo(operating.name());
        assertThat(view.get("reviewedBy")).isEqualTo(before.get("reviewedBy"));
        assertThat(view.get("reviewedAt")).isEqualTo(before.get("reviewedAt"));
        assertThat(view.get("reviewNote").isNull()).isTrue();
        assertThat(view.get("version").asLong()).isEqualTo(version + 1);
        assertThat(view.get("documents")).as("giấy tờ không đổi").hasSize(2);

        Map<String, Object> row = restaurantRow(id);
        assertThat(row.get("name")).isEqualTo("Quán đã duyệt đổi tên");
        assertThat(((Number) row.get("delivery_fee")).longValue()).isEqualTo(15000);
        assertThat(((Number) row.get("version")).longValue()).isEqualTo(version + 1);
        assertThat(instant(row.get("updated_at"))).isAfter(instant(rowBefore.get("updated_at")));
        rowBefore.keySet().stream().filter(column -> !CHANGED_BY_EDIT.contains(column))
                .forEach(column -> assertThat(row.get(column)).as("cột %s không đổi", column)
                        .isEqualTo(rowBefore.get(column)));
        assertCuisines(id, List.of(2, 1));

        assertThat(jdbc.queryForList("SELECT * FROM restaurant_documents ORDER BY id")).as("giấy tờ không đổi")
                .isEqualTo(documentsBefore);
        assertThat(StoreState.take(jdbc, documentsDir())).as("kho tệp không đổi").isEqualTo(storeBefore);
        assertThat(outboxCount()).as("không dòng mới ở outbox_events").isZero();
        assertThat(queueIds(adminQueue())).as("hồ sơ KHÔNG vào hàng chờ của Admin").containsExactly(pendingOther);

        JsonNode reread = myView(owner());
        assertThat(reread.get("name").asString()).as("GET thấy giá trị mới ngay").isEqualTo("Quán đã duyệt đổi tên");
        assertThat(reread.get("deliveryFee").asLong()).isEqualTo(15000);
        assertThat(reread.get("version").asLong()).isEqualTo(version + 1);
        assertThat(reread.get("cuisines").get(0).get("id").asInt()).isEqualTo(2);
        assertDocumentInvariant(id);
    }

    @ParameterizedTest(name = "quán APPROVED đang {0}: chỉ cuisineIds đổi, version vẫn tăng đúng 1")
    @EnumSource(OperatingStatus.class)
    void editingOnlyTheCuisinesOfAnApprovedRestaurantStillRaisesTheVersionByExactlyOne(OperatingStatus operating) {
        long id = approved(operating).restaurant().getId();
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
                "review_note", "reviewed_by", "reviewed_at", "operating_status")) {
            assertThat(row.get(column)).as("cột %s giữ nguyên", column).isEqualTo(rowBefore.get(column));
        }
        assertCuisines(id, List.of(2, 1));
        assertThat(outboxCount()).isZero();
        assertThat(queueIds(adminQueue())).isEmpty();
    }

    static Stream<Arguments> cuisineChanges() {
        return Stream.of(
                Arguments.of("đổi thứ tự hai loại", List.of(2, 1)),
                Arguments.of("từ hai xuống một", List.of(3)),
                Arguments.of("thay một loại, giữ một loại", List.of(1, 4)));
    }

    @ParameterizedTest(name = "quán APPROVED đổi loại hình: {0}")
    @MethodSource("cuisineChanges")
    void changingTheCuisinesOfAnApprovedRestaurantWritesTheNewOrder(String label, List<Integer> to) {
        long id = approved(OperatingStatus.OPEN).restaurant().getId();
        Map<String, Object> body = fullEdit(versionSeenBy(owner()), "Quán đổi loại hình");
        body.put("cuisineIds", to);

        Response response = put(owner(), body);

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertCuisines(id, to);
        assertThat(response.json().get("operatingStatus").asString()).isEqualTo("OPEN");
        assertThat(outboxCount()).isZero();
    }

    @Test
    void anAbsentDeliveryFeeKeepsTheStoredValueOfAnApprovedRestaurant() {
        long id = approved(OperatingStatus.OPEN).restaurant().getId();
        Map<String, Object> body = fullEdit(versionSeenBy(owner()), "Quán không đổi phí");
        body.remove("deliveryFee");

        Response response = put(owner(), body);

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.json().get("deliveryFee").asLong()).isEqualTo(5000);
        assertThat(((Number) restaurantRow(id).get("delivery_fee")).longValue()).isEqualTo(5000);
        assertThat(restaurantRow(id).get("name")).isEqualTo("Quán không đổi phí");
    }

    @Test
    void anApprovedRestaurantWithANewPendingDocumentCanStillBeEdited() {
        long id = fixtures().restaurant(OWNER).createdAt(T0).approval(ApprovalStatus.APPROVED)
                .operating(OperatingStatus.OPEN).license(APPROVED, PENDING).safetyCertificate(APPROVED).create()
                .restaurant().getId();
        var documentsBefore = jdbc.queryForList("SELECT * FROM restaurant_documents ORDER BY id");

        Response response = put(owner(), fullEdit(versionSeenBy(owner()), "Quán có giấy mới chờ xem"));

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.json().get("approvalStatus").asString()).isEqualTo("APPROVED");
        assertThat(response.json().get("operatingStatus").asString()).isEqualTo("OPEN");
        assertThat(jdbc.queryForList("SELECT * FROM restaurant_documents ORDER BY id")).isEqualTo(documentsBefore);
        assertDocumentInvariant(id);
    }

    // ===== phí giao hàng (FR-023) =====

    @ParameterizedTest(name = "phí giao {0} được chấp nhận")
    @ValueSource(longs = { 0, 1, 1000000 })
    void deliveryFeeBoundariesAreAcceptedForAnApprovedRestaurant(long fee) {
        long id = approved(OperatingStatus.OPEN).restaurant().getId();
        Map<String, Object> body = fullEdit(versionSeenBy(owner()), "Quán phí biên");
        body.put("deliveryFee", fee);

        Response response = put(owner(), body);

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.json().get("deliveryFee").asLong()).isEqualTo(fee);
        assertThat(((Number) restaurantRow(id).get("delivery_fee")).longValue()).isEqualTo(fee);
        assertThat(restaurantRow(id).get("approval_status")).isEqualTo("APPROVED");
        assertThat(restaurantRow(id).get("operating_status")).isEqualTo("OPEN");
    }

    static Stream<Arguments> invalidFees() {
        return Stream.of(
                Arguments.of("-1", -1),
                Arguments.of("1000001", 1000001),
                Arguments.of("1.5", 1.5),
                Arguments.of("\"abc\"", "abc"),
                Arguments.of("99999999999999999999 (vượt 64 bit, không làm tròn ngầm)",
                        new BigInteger("99999999999999999999")));
    }

    @ParameterizedTest(name = "phí giao {0} → 400 tại deliveryFee")
    @MethodSource("invalidFees")
    void anInvalidDeliveryFeeIs400AtDeliveryFeeAndChangesNothing(String label, Object fee) {
        approved(OperatingStatus.OPEN);
        long version = versionSeenBy(owner());
        Snapshot before = snapshot();
        Map<String, Object> body = fullEdit(version, "Tên không được ghi");
        body.put("deliveryFee", fee);

        Response response = put(owner(), body);

        assertError(response, 400, "VALIDATION_ERROR", "deliveryFee");
        assertUnchanged(before);
    }

    // ===== trường khác, loại hình, quyền sở hữu =====

    @Test
    void aCuisineThatIsNotActiveIs400AtCuisineIdsForAnApprovedRestaurant() {
        approved(OperatingStatus.PAUSED);
        long version = versionSeenBy(owner());
        Snapshot before = snapshot();
        jdbc.update("UPDATE cuisine_types SET is_active = FALSE WHERE id = 3");
        try {
            Map<String, Object> body = fullEdit(version, "Tên hợp lệ");
            body.put("cuisineIds", List.of(3, 1));

            Response response = put(owner(), body);

            assertError(response, 400, "VALIDATION_ERROR", "cuisineIds");
            assertUnchanged(before);
        } finally {
            jdbc.update("UPDATE cuisine_types SET is_active = TRUE WHERE id = 3");
        }
    }

    @Test
    void anInvalidPhoneIs400AtPhoneForAnApprovedRestaurant() {
        approved(OperatingStatus.OPEN);
        long version = versionSeenBy(owner());
        Snapshot before = snapshot();
        Map<String, Object> body = fullEdit(version, "Tên hợp lệ");
        body.put("phone", "123");

        Response response = put(owner(), body);

        assertError(response, 400, "VALIDATION_ERROR", "phone");
        assertUnchanged(before);
    }

    @Test
    void anOwnerEditsOnlyTheirOwnApprovedRestaurant() {
        long mine = approved(OWNER).restaurant().getId();
        long theirs = approved(OWNER + 1).restaurant().getId();
        Identity other = Identity.merchant(OWNER + 1);
        Map<String, Object> mineBefore = restaurantRow(mine);
        List<Integer> mineCuisines = cuisineIdsOf(mine);

        Response response = put(other, fullEdit(versionSeenBy(other), "Quán của người khác"));

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(restaurantRow(theirs).get("name")).isEqualTo("Quán của người khác");
        assertThat(restaurantRow(mine)).as("quán của chủ quán khác không đổi").isEqualTo(mineBefore);
        assertThat(cuisineIdsOf(mine)).isEqualTo(mineCuisines);
        assertThat(outboxCount()).isZero();
    }

    // ===== khóa lạc quan =====

    @Test
    void anOldVersionIs409StaleAndDoesNotOverwriteTheOtherTab() {
        long id = approved(OperatingStatus.OPEN).restaurant().getId();
        long v = versionSeenBy(owner());
        Response a = put(owner(), fullEdit(v, "Tên của tab A"));
        assertThat(a.status()).as(a.text()).isEqualTo(200);
        Snapshot afterA = snapshot();

        Map<String, Object> tabB = fullEdit(v, "Tên của tab B");
        tabB.put("cuisineIds", List.of(4, 5));
        Response b = put(owner(), tabB);

        assertError(b, 409, "STALE_VERSION");
        assertUnchanged(afterA);
        assertThat(restaurantRow(id).get("name")).as("dữ liệu của tab A còn nguyên").isEqualTo("Tên của tab A");
        assertCuisines(id, List.of(2, 1));
        assertThat(((Number) restaurantRow(id).get("version")).longValue()).isEqualTo(v + 1);
    }

    @ParameterizedTest(name = "version lệch {0} → 409 STALE_VERSION")
    @ValueSource(longs = { -1, 1, 5 })
    void anyVersionDifferentFromTheStoredOneIsStaleForAnApprovedRestaurant(long offset) {
        approved(OperatingStatus.OPEN);
        long v = versionSeenBy(owner());
        Snapshot before = snapshot();

        Response response = put(owner(), fullEdit(v + offset, "Tên không được ghi"));

        assertError(response, 409, "STALE_VERSION");
        assertUnchanged(before);
    }

    @Test
    void aSuccessfulEditRaisesTheVersionByOneEachTimeAndTheNextEditNeedsTheNewVersion() {
        long id = approved(OperatingStatus.PAUSED).restaurant().getId();
        long v = versionSeenBy(owner());

        for (int round = 1; round <= 3; round++) {
            Response response = put(owner(), fullEdit(v + round - 1, "Tên lần " + round));
            assertThat(response.status()).as("lần %d: %s", round, response.text()).isEqualTo(200);
            assertThat(response.json().get("version").asLong()).isEqualTo(v + round);
            assertThat(((Number) restaurantRow(id).get("version")).longValue()).isEqualTo(v + round);
        }
        assertThat(restaurantRow(id).get("name")).isEqualTo("Tên lần 3");
        assertThat(restaurantRow(id).get("approval_status")).isEqualTo("APPROVED");
        assertThat(outboxCount()).isZero();
        assertThat(queueIds(adminQueue())).isEmpty();
    }
}
