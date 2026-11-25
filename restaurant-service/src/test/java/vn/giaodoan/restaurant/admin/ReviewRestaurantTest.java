package vn.giaodoan.restaurant.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static vn.giaodoan.restaurant.document.DocumentStatus.APPROVED;
import static vn.giaodoan.restaurant.document.DocumentStatus.PENDING;
import static vn.giaodoan.restaurant.document.DocumentStatus.REJECTED;
import static vn.giaodoan.restaurant.document.DocumentStatus.SUPERSEDED;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.document.DocumentStatus;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.support.AdminIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantFixtures.Created;
import vn.giaodoan.restaurant.support.TableDump;

/**
 * US2, đường 15 và 16 của contracts/restaurant-api.md: Admin duyệt hoặc từ chối cả hồ sơ
 * ({@code POST /admin/restaurants/{id}/approve|reject}).
 *
 * <p>Phủ: FR-033 (chỉ duyệt khi cả hai loại giấy hiện hành hợp lệ, nêu loại chưa đạt), FR-034 (từ chối kèm lý do, không phụ
 * thuộc giấy), FR-035 (ghi người xử lý và thời điểm; duyệt xóa lý do cũ), FR-036 (hồ sơ không còn chờ duyệt thì "đã được xử
 * lý", không đổi dữ liệu, không sự kiện), FR-037 và FR-038 (đúng một sự kiện cho mỗi duyệt hoặc từ chối thành công; chi tiết
 * payload ở {@code OutboxEventTest}), FR-040, FR-041; acceptance scenario 5, 6, 7, 9, 10 của US2. Hồ sơ dựng bằng
 * {@code RestaurantFixtures}; kỳ vọng lấy từ contracts/restaurant-api.md mục 15 và 16 và data-model.md mục 4 và 5.
 * {@code reviewedBy} so với mã Admin trong {@code X-User-Id}.
 */
class ReviewRestaurantTest extends AdminIntegrationTest {

    private static final Instant T0 = Instant.parse("2026-11-21T09:00:00Z");

    private Created pendingWithApprovedDocuments() {
        return fixtures().restaurant(42).name("Quán Bún Bò Cô Ba").createdAt(T0).license(APPROVED)
                .safetyCertificate(APPROVED).create();
    }

    private Map<String, Object> restaurantRow(long id) {
        return jdbc.queryForMap("SELECT * FROM restaurants WHERE id = ?", id);
    }

    private List<String> documentStatuses(long restaurantId) {
        return jdbc.queryForList("SELECT status FROM restaurant_documents WHERE restaurant_id = ? ORDER BY id",
                String.class, restaurantId);
    }

    // ----- duyệt hồ sơ: điều kiện về giấy (409 DOCUMENTS_NOT_APPROVED) -----

    static Stream<Arguments> notApprovedDocuments() {
        return Stream.of(
                Arguments.of("giấy phép còn PENDING", List.of(PENDING), List.of(APPROVED),
                        new String[] { "BUSINESS_LICENSE" }),
                Arguments.of("giấy ATTP còn PENDING", List.of(APPROVED), List.of(PENDING),
                        new String[] { "FOOD_SAFETY_CERTIFICATE" }),
                Arguments.of("giấy phép bị REJECTED", List.of(REJECTED), List.of(APPROVED),
                        new String[] { "BUSINESS_LICENSE" }),
                Arguments.of("giấy ATTP bị REJECTED", List.of(APPROVED), List.of(REJECTED),
                        new String[] { "FOOD_SAFETY_CERTIFICATE" }),
                Arguments.of("cả hai còn PENDING", List.of(PENDING), List.of(PENDING),
                        new String[] { "BUSINESS_LICENSE", "FOOD_SAFETY_CERTIFICATE" }),
                Arguments.of("một PENDING một REJECTED", List.of(PENDING), List.of(REJECTED),
                        new String[] { "BUSINESS_LICENSE", "FOOD_SAFETY_CERTIFICATE" }),
                Arguments.of("giấy ATTP chỉ còn dòng SUPERSEDED (thiếu giấy hiện hành)", List.of(APPROVED),
                        List.of(SUPERSEDED), new String[] { "FOOD_SAFETY_CERTIFICATE" }));
    }

    @ParameterizedTest(name = "duyệt khi {0} → 409 DOCUMENTS_NOT_APPROVED")
    @MethodSource("notApprovedDocuments")
    void approvingWithAnUnapprovedDocumentIs409NamingTheTypesAndChangesNothing(String label,
            List<DocumentStatus> license, List<DocumentStatus> certificate, String[] expectedTypes) {
        Created created = fixtures().restaurant(42).createdAt(T0)
                .license(license.toArray(DocumentStatus[]::new))
                .safetyCertificate(certificate.toArray(DocumentStatus[]::new)).create();
        var before = TableDump.take(jdbc);

        Response response = approveRestaurant(created.restaurant().getId(), admin());

        assertError(response, 409, "DOCUMENTS_NOT_APPROVED", expectedTypes);
        assertThat(TableDump.take(jdbc)).as("không đổi dữ liệu nào, không sự kiện").isEqualTo(before);
        assertThat(outboxCount()).isZero();
    }

    // ----- duyệt hồ sơ thành công -----

    @Test
    void approvingWhenBothDocumentsAreApprovedMakesTheRestaurantApprovedAndPaused() {
        Created created = pendingWithApprovedDocuments();
        long id = created.restaurant().getId();
        Instant before = Instant.now().minusSeconds(5);

        Response response = approveRestaurant(id, admin());

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.header("Content-Type")).startsWith("application/json");
        JsonNode view = response.json();
        assertThat(propertyNames(view)).isEqualTo(RESTAURANT_VIEW_FIELDS);
        assertThat(view.get("id").asLong()).isEqualTo(id);
        assertThat(view.get("approvalStatus").asString()).isEqualTo("APPROVED");
        assertThat(view.get("reviewedBy").asLong()).isEqualTo(ADMIN_ID);
        assertThat(Instant.parse(view.get("reviewedAt").asString())).isAfter(before)
                .isBefore(Instant.now().plusSeconds(5));
        assertThat(view.get("reviewNote").isNull()).isTrue();
        assertThat(view.get("operatingStatus").asString()).isEqualTo("PAUSED");
        assertThat(view.get("name").asString()).isEqualTo("Quán Bún Bò Cô Ba");
        assertThat(view.get("documents")).hasSize(2);

        Map<String, Object> row = restaurantRow(id);
        assertThat(row.get("approval_status")).isEqualTo("APPROVED");
        assertThat(((Number) row.get("reviewed_by")).longValue()).isEqualTo(ADMIN_ID);
        assertThat(row.get("reviewed_at")).isNotNull();
        assertThat(row.get("review_note")).isNull();
        assertThat(row.get("operating_status")).isEqualTo("PAUSED");
        assertThat(documentStatuses(id)).containsExactly("APPROVED", "APPROVED");
        assertDocumentInvariant(id);
    }

    /** FR-035: duyệt xóa lý do cũ nếu có (V1 cho phép {@code review_note} khác null ở quán {@code PENDING}). */
    @Test
    void approvingClearsAnOldReviewNote() {
        long id = pendingWithApprovedDocuments().restaurant().getId();
        jdbc.update("UPDATE restaurants SET review_note = 'lý do cũ' WHERE id = ?", id);
        assertThat(restaurantRow(id).get("review_note")).isEqualTo("lý do cũ");

        Response response = approveRestaurant(id, admin());

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.json().get("reviewNote").isNull()).as("review_note trong phản hồi").isTrue();
        assertThat(restaurantRow(id).get("review_note")).as("review_note trong DB").isNull();
        assertThat(restaurantRow(id).get("approval_status")).isEqualTo("APPROVED");
    }

    @Test
    void approvingKeepsTheDocumentHistoryUntouchedAndIgnoresSupersededRows() {
        Created ok = fixtures().restaurant(43).createdAt(T0).license(SUPERSEDED, APPROVED)
                .safetyCertificate(SUPERSEDED, SUPERSEDED, APPROVED).create();
        Response response = approveRestaurant(ok.restaurant().getId(), admin());

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(documentStatuses(ok.restaurant().getId())).containsExactly("SUPERSEDED", "APPROVED",
                "SUPERSEDED", "SUPERSEDED", "APPROVED");
        // SUPERSEDED không hiển thị
        assertThat(response.json().get("documents")).hasSize(2);
    }

    // ----- từ chối hồ sơ -----

    static Stream<Arguments> anyDocumentStates() {
        return Stream.of(
                Arguments.of("cả hai PENDING", new DocumentStatus[] { PENDING }, new DocumentStatus[] { PENDING }),
                Arguments.of("một REJECTED", new DocumentStatus[] { REJECTED }, new DocumentStatus[] { PENDING }),
                Arguments.of("cả hai APPROVED", new DocumentStatus[] { APPROVED }, new DocumentStatus[] { APPROVED }),
                Arguments.of("một APPROVED một REJECTED", new DocumentStatus[] { APPROVED },
                        new DocumentStatus[] { REJECTED }));
    }

    @ParameterizedTest(name = "từ chối hồ sơ khi {0} → 200 REJECTED")
    @MethodSource("anyDocumentStates")
    void rejectingWorksWhateverTheDocumentsAndKeepsThemUnchanged(String label, DocumentStatus[] license,
            DocumentStatus[] certificate) {
        Created created = fixtures().restaurant(42).createdAt(T0).license(license).safetyCertificate(certificate)
                .create();
        long id = created.restaurant().getId();
        List<String> documentsBefore = documentStatuses(id);
        Instant before = Instant.now().minusSeconds(5);

        Response response = rejectRestaurant(id, reasonJson("  Địa chỉ không khớp giấy phép  "), admin());

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        JsonNode view = response.json();
        assertThat(propertyNames(view)).isEqualTo(RESTAURANT_VIEW_FIELDS);
        assertThat(view.get("approvalStatus").asString()).isEqualTo("REJECTED");
        assertThat(view.get("reviewNote").asString()).isEqualTo("Địa chỉ không khớp giấy phép");
        assertThat(view.get("reviewedBy").asLong()).isEqualTo(ADMIN_ID);
        assertThat(Instant.parse(view.get("reviewedAt").asString())).isAfter(before)
                .isBefore(Instant.now().plusSeconds(5));
        assertThat(view.get("operatingStatus").asString()).isEqualTo("PAUSED");
        Map<String, Object> row = restaurantRow(id);
        assertThat(row.get("approval_status")).isEqualTo("REJECTED");
        assertThat(row.get("review_note")).isEqualTo("Địa chỉ không khớp giấy phép");
        assertThat(((Number) row.get("reviewed_by")).longValue()).isEqualTo(ADMIN_ID);
        assertThat(row.get("reviewed_at")).isNotNull();
        assertThat(documentStatuses(id)).as("giấy không đổi").isEqualTo(documentsBefore);
    }

    @Test
    void aReasonOfExactly500CharactersIsAcceptedWhenRejecting() {
        long id = pendingWithApprovedDocuments().restaurant().getId();

        Response response = rejectRestaurant(id, reasonJson("a".repeat(500)), admin());

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat((String) restaurantRow(id).get("review_note")).hasSize(500);
    }

    static Stream<Arguments> badReasons() {
        return Stream.of(
                Arguments.of("reason rỗng", "{\"reason\":\"\"}"),
                Arguments.of("reason toàn khoảng trắng", "{\"reason\":\"     \"}"),
                Arguments.of("reason 501 ký tự", "{\"reason\":\"" + "a".repeat(501) + "\"}"),
                Arguments.of("thiếu trường reason", "{}"),
                Arguments.of("reason là null", "{\"reason\":null}"));
    }

    @ParameterizedTest(name = "từ chối với {0} → 400 tại reason, không đổi gì")
    @MethodSource("badReasons")
    void rejectingWithAnInvalidReasonIs400AndChangesNothing(String label, String body) {
        long id = pendingWithApprovedDocuments().restaurant().getId();
        var before = TableDump.take(jdbc);

        Response response = rejectRestaurant(id, body, admin());

        assertError(response, 400, "VALIDATION_ERROR", "reason");
        assertThat(TableDump.take(jdbc)).isEqualTo(before);
        assertThat(restaurantRow(id).get("approval_status")).isEqualTo("PENDING");
    }

    // ----- đã được xử lý -----

    static Stream<Arguments> alreadyProcessed() {
        return Stream.of(
                Arguments.of(ApprovalStatus.APPROVED, "approve"),
                Arguments.of(ApprovalStatus.APPROVED, "reject"),
                Arguments.of(ApprovalStatus.REJECTED, "approve"),
                Arguments.of(ApprovalStatus.REJECTED, "reject"));
    }

    @ParameterizedTest(name = "hồ sơ {0}: {1} → 409 ALREADY_PROCESSED")
    @MethodSource("alreadyProcessed")
    void aRestaurantThatIsNoLongerPendingIs409AlreadyProcessedAndNothingChanges(ApprovalStatus state, String action) {
        long id = fixtures().restaurant(42).createdAt(T0).approval(state).create().restaurant().getId();
        var before = TableDump.take(jdbc);

        Response response = action.equals("approve") ? approveRestaurant(id, admin())
                : rejectRestaurant(id, reasonJson("Không đạt"), admin());

        assertError(response, 409, "ALREADY_PROCESSED");
        assertThat(TableDump.take(jdbc)).as("không đổi dữ liệu nào").isEqualTo(before);
        assertThat(outboxCount()).as("không sự kiện").isZero();
    }

    @Test
    void approvingTwiceGivesAlreadyProcessedTheSecondTimeAndKeepsTheFirstReviewer() {
        long id = pendingWithApprovedDocuments().restaurant().getId();

        Response first = approveRestaurant(id, admin());
        Response second = approveRestaurant(id, Identity.admin(88));

        assertThat(first.status()).isEqualTo(200);
        assertError(second, 409, "ALREADY_PROCESSED");
        assertThat(((Number) restaurantRow(id).get("reviewed_by")).longValue()).isEqualTo(ADMIN_ID);
        assertThat(outboxCount()).as("đúng một sự kiện").isEqualTo(1);
    }

    @Test
    void anAlreadyProcessedRestaurantWithBadReasonStillReportsTheBadReasonFirstOnReject() {
        long id = fixtures().restaurant(42).approval(ApprovalStatus.APPROVED).create().restaurant().getId();

        Response response = rejectRestaurant(id, "{}", admin());

        // kiểm dữ liệu vào (400) đi trước kiểm trạng thái (409), như mọi đường có thân JSON
        assertError(response, 400, "VALIDATION_ERROR", "reason");
    }

    // ----- không tìm thấy -----

    @Test
    void anUnknownRestaurantIs404OnApproveAndOnReject() {
        fixtures().restaurant(42).create();

        assertError(approveRestaurant(987_654_321L, admin()), 404, "RESTAURANT_NOT_FOUND");
        assertError(rejectRestaurant(987_654_321L, reasonJson("Không đạt"), admin()), 404, "RESTAURANT_NOT_FOUND");
        assertThat(outboxCount()).isZero();
    }

    // ----- vai trò -----

    @ParameterizedTest(name = "{0} → 403 và hồ sơ không đổi")
    @ValueSource(strings = { "MERCHANT", "CUSTOMER" })
    void aNonAdminIs403OnApproveAndOnReject(String role) {
        long id = pendingWithApprovedDocuments().restaurant().getId();
        Identity who = new Identity(42L, role);
        var before = TableDump.take(jdbc);

        assertError(approveRestaurant(id, who), 403, "FORBIDDEN");
        assertError(rejectRestaurant(id, reasonJson("Không đạt"), who), 403, "FORBIDDEN");

        assertThat(TableDump.take(jdbc)).isEqualTo(before);
    }

    @Test
    void theOwnerOfTheRestaurantCannotApproveItself() {
        long id = pendingWithApprovedDocuments().restaurant().getId();

        assertError(approveRestaurant(id, Identity.merchant(42)), 403, "FORBIDDEN");
        assertThat(restaurantRow(id).get("approval_status")).isEqualTo("PENDING");
    }

    @Test
    void aMissingUserIdIs401OnApproveAndOnReject() {
        long id = pendingWithApprovedDocuments().restaurant().getId();

        assertError(approveRestaurant(id, Identity.anonymous()), 401, "UNAUTHENTICATED");
        assertError(rejectRestaurant(id, reasonJson("Không đạt"), Identity.anonymous()), 401, "UNAUTHENTICATED");
        assertThat(restaurantRow(id).get("approval_status")).isEqualTo("PENDING");
    }

    @Test
    void getOnAnActionPathIs405() {
        long id = pendingWithApprovedDocuments().restaurant().getId();

        assertError(get(restaurantPath(id) + "/approve", admin()), 405, "METHOD_NOT_ALLOWED");
        assertError(get(restaurantPath(id) + "/reject", admin()), 405, "METHOD_NOT_ALLOWED");
    }
}
