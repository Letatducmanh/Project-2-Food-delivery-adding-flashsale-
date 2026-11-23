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
import vn.giaodoan.restaurant.document.DocumentType;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.support.AdminIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantFixtures.Created;
import vn.giaodoan.restaurant.support.StoreState;
import vn.giaodoan.restaurant.support.TableDump;

/**
 * US2, đường 13 và 14 của contracts/restaurant-api.md: Admin duyệt hoặc từ chối từng giấy tờ
 * ({@code POST /admin/restaurants/{id}/documents/{documentId}/approve|reject}).
 *
 * <p>Phủ: FR-030 (duyệt, từ chối kèm lý do, ghi người và thời điểm xem; chỉ giấy của hồ sơ chờ duyệt hoặc đã duyệt),
 * FR-031 (duyệt giấy mới thì giấy cũ thành {@code SUPERSEDED}; từ chối giấy mới thì giấy cũ giữ nguyên), FR-036 (giấy không
 * còn chờ xem thì "đã được xử lý", không đổi gì), FR-038 (xử lý giấy không ghi sự kiện), FR-014b (bất biến giấy), FR-040,
 * FR-041; acceptance scenario 3, 4, 9, 10 của US2. Hồ sơ dựng bằng {@code RestaurantFixtures}; kỳ vọng lấy từ
 * contracts/restaurant-api.md mục 12 đến 14 và data-model.md mục 4. {@code reviewedBy} so với mã Admin trong
 * {@code X-User-Id}.
 */
class ReviewDocumentTest extends AdminIntegrationTest {

    private static final Instant T0 = Instant.parse("2026-11-21T09:00:00Z");

    private Map<String, Object> row(long documentId) {
        return jdbc.queryForMap("SELECT * FROM restaurant_documents WHERE id = ?", documentId);
    }

    private String documentStatus(long documentId) {
        return jdbc.queryForObject("SELECT status FROM restaurant_documents WHERE id = ?", String.class, documentId);
    }

    private String restaurantState(long restaurantId) {
        return jdbc.queryForObject("SELECT approval_status || '/' || operating_status FROM restaurants WHERE id = ?",
                String.class, restaurantId);
    }

    private Created pendingRestaurantWithPendingDocuments() {
        return fixtures().restaurant(42).createdAt(T0).create();
    }

    // ----- duyệt giấy -----

    @Test
    void approvingAPendingDocumentOfAPendingRestaurantMakesItApproved() {
        Created created = pendingRestaurantWithPendingDocuments();
        long restaurantId = created.restaurant().getId();
        long documentId = created.document(DocumentType.BUSINESS_LICENSE, PENDING).getId();
        long otherId = created.document(DocumentType.FOOD_SAFETY_CERTIFICATE, PENDING).getId();
        Instant before = Instant.now().minusSeconds(5);

        Response response = approveDocument(restaurantId, documentId, admin());

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.header("Content-Type")).startsWith("application/json");
        JsonNode view = response.json();
        assertThat(propertyNames(view)).isEqualTo(DOCUMENT_VIEW_FIELDS);
        assertThat(view.get("id").asLong()).isEqualTo(documentId);
        assertThat(view.get("docType").asString()).isEqualTo("BUSINESS_LICENSE");
        assertThat(view.get("status").asString()).isEqualTo("APPROVED");
        assertThat(view.get("reviewedBy").asLong()).isEqualTo(ADMIN_ID);
        assertThat(Instant.parse(view.get("reviewedAt").asString())).isAfter(before)
                .isBefore(Instant.now().plusSeconds(5));
        assertThat(view.get("reviewNote").isNull()).isTrue();

        Map<String, Object> stored = row(documentId);
        assertThat(stored.get("status")).isEqualTo("APPROVED");
        assertThat(((Number) stored.get("reviewed_by")).longValue()).isEqualTo(ADMIN_ID);
        assertThat(stored.get("reviewed_at")).isNotNull();
        assertThat(stored.get("review_note")).isNull();
        assertThat(documentStatus(otherId)).as("giấy kia không đổi").isEqualTo("PENDING");
        assertThat(restaurantState(restaurantId)).as("quán vẫn chờ duyệt").isEqualTo("PENDING/PAUSED");
        assertThat(outboxCount()).as("xử lý giấy không ghi sự kiện").isZero();
    }

    @Test
    void reviewedByComesFromTheHeaderNotFromAnythingInTheBody() {
        Created created = pendingRestaurantWithPendingDocuments();
        long documentId = created.document(DocumentType.BUSINESS_LICENSE, PENDING).getId();

        Response response = rejectDocument(created.restaurant().getId(), documentId,
                "{\"reason\":\"Ảnh mờ\",\"reviewedBy\":5}", admin());

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.json().get("reviewedBy").asLong()).isEqualTo(ADMIN_ID);
        assertThat(((Number) row(documentId).get("reviewed_by")).longValue()).isEqualTo(ADMIN_ID);
    }

    @Test
    void approvingTheNewDocumentOfAnApprovedRestaurantSupersedesTheOldApprovedOne() {
        Created created = fixtures().restaurant(42).createdAt(T0).approval(ApprovalStatus.APPROVED)
                .operating(OperatingStatus.OPEN).license(APPROVED, PENDING).safetyCertificate(APPROVED).create();
        long restaurantId = created.restaurant().getId();
        long oldApproved = created.document(DocumentType.BUSINESS_LICENSE, APPROVED).getId();
        long fresh = created.document(DocumentType.BUSINESS_LICENSE, PENDING).getId();
        long certificate = created.document(DocumentType.FOOD_SAFETY_CERTIFICATE, APPROVED).getId();

        Response response = approveDocument(restaurantId, fresh, admin());

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.json().get("status").asString()).isEqualTo("APPROVED");
        assertThat(documentStatus(fresh)).isEqualTo("APPROVED");
        assertThat(documentStatus(oldApproved)).as("giấy cũ cùng loại thành SUPERSEDED").isEqualTo("SUPERSEDED");
        assertThat(documentStatus(certificate)).as("giấy loại khác không đổi").isEqualTo("APPROVED");
        assertThat(restaurantState(restaurantId)).as("quán vẫn đã duyệt và đang nhận đơn").isEqualTo("APPROVED/OPEN");
        assertDocumentInvariant(restaurantId);
        assertThat(outboxCount()).isZero();
    }

    // ----- từ chối giấy -----

    @Test
    void rejectingAPendingDocumentStoresTheTrimmedReasonAndKeepsTheRestaurantPending() {
        Created created = pendingRestaurantWithPendingDocuments();
        long restaurantId = created.restaurant().getId();
        long documentId = created.document(DocumentType.FOOD_SAFETY_CERTIFICATE, PENDING).getId();

        Response response = rejectDocument(restaurantId, documentId, reasonJson("  Ảnh mờ, không đọc được  "), admin());

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        JsonNode view = response.json();
        assertThat(propertyNames(view)).isEqualTo(DOCUMENT_VIEW_FIELDS);
        assertThat(view.get("status").asString()).isEqualTo("REJECTED");
        assertThat(view.get("reviewNote").asString()).isEqualTo("Ảnh mờ, không đọc được");
        assertThat(view.get("reviewedBy").asLong()).isEqualTo(ADMIN_ID);
        assertThat(view.get("reviewedAt").asString()).isNotBlank();
        Map<String, Object> stored = row(documentId);
        assertThat(stored.get("status")).isEqualTo("REJECTED");
        assertThat(stored.get("review_note")).isEqualTo("Ảnh mờ, không đọc được");
        assertThat(((Number) stored.get("reviewed_by")).longValue()).isEqualTo(ADMIN_ID);
        assertThat(stored.get("reviewed_at")).isNotNull();
        assertThat(restaurantState(restaurantId)).isEqualTo("PENDING/PAUSED");
        assertThat(outboxCount()).as("từ chối giấy không ghi sự kiện").isZero();
    }

    @Test
    void rejectingTheNewDocumentOfAnApprovedRestaurantKeepsTheOldApprovedDocument() {
        Created created = fixtures().restaurant(42).createdAt(T0).approval(ApprovalStatus.APPROVED)
                .operating(OperatingStatus.OPEN).license(APPROVED, PENDING).safetyCertificate(APPROVED).create();
        long restaurantId = created.restaurant().getId();
        long oldApproved = created.document(DocumentType.BUSINESS_LICENSE, APPROVED).getId();
        long fresh = created.document(DocumentType.BUSINESS_LICENSE, PENDING).getId();

        Response response = rejectDocument(restaurantId, fresh, reasonJson("Giấy hết hạn"), admin());

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(documentStatus(fresh)).isEqualTo("REJECTED");
        assertThat(documentStatus(oldApproved)).as("giấy cũ vẫn hợp lệ").isEqualTo("APPROVED");
        assertThat(restaurantState(restaurantId)).as("quán vẫn đã duyệt và đang nhận đơn").isEqualTo("APPROVED/OPEN");
        assertDocumentInvariant(restaurantId);
        assertThat(outboxCount()).isZero();
    }

    @Test
    void aReasonOfExactly500CharactersIsAccepted() {
        Created created = pendingRestaurantWithPendingDocuments();
        long documentId = created.document(DocumentType.BUSINESS_LICENSE, PENDING).getId();

        Response response = rejectDocument(created.restaurant().getId(), documentId, reasonJson("a".repeat(500)),
                admin());

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat((String) row(documentId).get("review_note")).hasSize(500);
    }

    static Stream<Arguments> badReasons() {
        return Stream.of(
                Arguments.of("reason rỗng", "{\"reason\":\"\"}"),
                Arguments.of("reason toàn khoảng trắng", "{\"reason\":\"     \"}"),
                Arguments.of("reason xuống dòng và tab", "{\"reason\":\"\\n\\t \"}"),
                Arguments.of("reason 501 ký tự", "{\"reason\":\"" + "a".repeat(501) + "\"}"),
                Arguments.of("reason 501 ký tự sau khi cắt khoảng trắng", "{\"reason\":\"  " + "a".repeat(501) + "  \"}"),
                Arguments.of("thiếu trường reason", "{}"),
                Arguments.of("reason là null", "{\"reason\":null}"));
    }

    @ParameterizedTest(name = "{0} → 400 tại reason, giấy không đổi")
    @MethodSource("badReasons")
    void anInvalidReasonIs400AtReasonAndLeavesTheDocumentUntouched(String label, String body) {
        Created created = pendingRestaurantWithPendingDocuments();
        long documentId = created.document(DocumentType.BUSINESS_LICENSE, PENDING).getId();
        var before = TableDump.take(jdbc);

        Response response = postJson(documentPath(created.restaurant().getId(), documentId) + "/reject", admin(), body);

        assertError(response, 400, "VALIDATION_ERROR", "reason");
        assertThat(TableDump.take(jdbc)).as("không đổi dữ liệu nào").isEqualTo(before);
        assertThat(documentStatus(documentId)).isEqualTo("PENDING");
    }

    // ----- đã được xử lý -----

    static Stream<Arguments> nonPendingStatuses() {
        List<DocumentStatus> statuses = List.of(APPROVED, REJECTED, SUPERSEDED);
        return statuses.stream().flatMap(status -> Stream.of(Arguments.of(status, "approve"),
                Arguments.of(status, "reject")));
    }

    @ParameterizedTest(name = "giấy {0}: {1} → 409 ALREADY_PROCESSED")
    @MethodSource("nonPendingStatuses")
    void aDocumentThatIsNotPendingIs409AlreadyProcessedAndNothingChanges(DocumentStatus status, String action) {
        // SUPERSEDED cần có giấy hiện hành khác cùng loại: dòng cũ là SUPERSEDED, dòng mới là PENDING
        var builder = fixtures().restaurant(42).createdAt(T0);
        Created created = status == SUPERSEDED ? builder.license(SUPERSEDED, PENDING).create()
                : builder.license(status).create();
        long documentId = created.document(DocumentType.BUSINESS_LICENSE, status).getId();
        var before = TableDump.take(jdbc);
        StoreState filesBefore = StoreState.take(jdbc, documentsDir());

        Response response = action.equals("approve")
                ? approveDocument(created.restaurant().getId(), documentId, admin())
                : rejectDocument(created.restaurant().getId(), documentId, reasonJson("Không đạt"), admin());

        assertError(response, 409, "ALREADY_PROCESSED");
        assertThat(TableDump.take(jdbc)).as("không đổi dữ liệu nào").isEqualTo(before);
        assertThat(StoreState.take(jdbc, documentsDir())).isEqualTo(filesBefore);
    }

    @Test
    void processingTheSameDocumentTwiceGivesAlreadyProcessedTheSecondTime() {
        Created created = pendingRestaurantWithPendingDocuments();
        long restaurantId = created.restaurant().getId();
        long documentId = created.document(DocumentType.BUSINESS_LICENSE, PENDING).getId();

        Response first = approveDocument(restaurantId, documentId, admin());
        Response second = approveDocument(restaurantId, documentId, Identity.admin(88));

        assertThat(first.status()).isEqualTo(200);
        assertError(second, 409, "ALREADY_PROCESSED");
        assertThat(((Number) row(documentId).get("reviewed_by")).longValue()).as("người xử lý đầu tiên giữ nguyên")
                .isEqualTo(ADMIN_ID);
    }

    // ----- hồ sơ đang bị từ chối -----

    @ParameterizedTest(name = "quán REJECTED: {0} giấy → 409 RESTAURANT_STATE_INVALID")
    @ValueSource(strings = { "approve", "reject" })
    void aDocumentOfARejectedRestaurantCannotBeProcessed(String action) {
        Created created = fixtures().restaurant(42).createdAt(T0).approval(ApprovalStatus.REJECTED).create();
        long documentId = created.document(DocumentType.BUSINESS_LICENSE, PENDING).getId();
        var before = TableDump.take(jdbc);

        Response response = action.equals("approve")
                ? approveDocument(created.restaurant().getId(), documentId, admin())
                : rejectDocument(created.restaurant().getId(), documentId, reasonJson("Không đạt"), admin());

        assertError(response, 409, "RESTAURANT_STATE_INVALID");
        assertThat(TableDump.take(jdbc)).isEqualTo(before);
    }

    // ----- không tìm thấy -----

    @ParameterizedTest(name = "giấy của quán khác: {0} → 404 DOCUMENT_NOT_FOUND")
    @ValueSource(strings = { "approve", "reject" })
    void aDocumentThatDoesNotBelongToTheRestaurantInThePathIs404(String action) {
        long mine = fixtures().restaurant(42).create().restaurant().getId();
        long othersDocument = fixtures().restaurant(43).create().document(DocumentType.BUSINESS_LICENSE, PENDING)
                .getId();
        var before = TableDump.take(jdbc);

        Response response = action.equals("approve")
                ? approveDocument(mine, othersDocument, admin())
                : rejectDocument(mine, othersDocument, reasonJson("Không đạt"), admin());

        assertError(response, 404, "DOCUMENT_NOT_FOUND");
        assertThat(TableDump.take(jdbc)).isEqualTo(before);
        assertThat(documentStatus(othersDocument)).isEqualTo("PENDING");
    }

    @ParameterizedTest(name = "giấy không tồn tại: {0} → 404 DOCUMENT_NOT_FOUND")
    @ValueSource(strings = { "approve", "reject" })
    void anUnknownDocumentIs404DocumentNotFound(String action) {
        long restaurantId = fixtures().restaurant(42).create().restaurant().getId();

        Response response = action.equals("approve")
                ? approveDocument(restaurantId, 987_654_321L, admin())
                : rejectDocument(restaurantId, 987_654_321L, reasonJson("Không đạt"), admin());

        assertError(response, 404, "DOCUMENT_NOT_FOUND");
    }

    @ParameterizedTest(name = "quán không tồn tại: {0} → 404 RESTAURANT_NOT_FOUND")
    @ValueSource(strings = { "approve", "reject" })
    void anUnknownRestaurantIs404RestaurantNotFound(String action) {
        long documentId = fixtures().restaurant(42).create().documents().get(0).getId();

        Response response = action.equals("approve")
                ? approveDocument(987_654_321L, documentId, admin())
                : rejectDocument(987_654_321L, documentId, reasonJson("Không đạt"), admin());

        assertError(response, 404, "RESTAURANT_NOT_FOUND");
        assertThat(documentStatus(documentId)).isEqualTo("PENDING");
    }

    // ----- vai trò và phương thức -----

    @ParameterizedTest(name = "{0} → 403 và giấy không đổi")
    @ValueSource(strings = { "MERCHANT", "CUSTOMER" })
    void aNonAdminIs403OnBothActions(String role) {
        Created created = pendingRestaurantWithPendingDocuments();
        long restaurantId = created.restaurant().getId();
        long documentId = created.document(DocumentType.BUSINESS_LICENSE, PENDING).getId();
        Identity who = new Identity(42L, role);
        var before = TableDump.take(jdbc);

        assertError(approveDocument(restaurantId, documentId, who), 403, "FORBIDDEN");
        assertError(rejectDocument(restaurantId, documentId, reasonJson("Không đạt"), who), 403, "FORBIDDEN");

        assertThat(TableDump.take(jdbc)).isEqualTo(before);
    }

    @Test
    void aMissingUserIdIs401OnBothActions() {
        Created created = pendingRestaurantWithPendingDocuments();
        long restaurantId = created.restaurant().getId();
        long documentId = created.document(DocumentType.BUSINESS_LICENSE, PENDING).getId();

        assertError(approveDocument(restaurantId, documentId, Identity.anonymous()), 401, "UNAUTHENTICATED");
        assertError(rejectDocument(restaurantId, documentId, reasonJson("Không đạt"), Identity.anonymous()), 401,
                "UNAUTHENTICATED");
        assertThat(documentStatus(documentId)).isEqualTo("PENDING");
    }

    @Test
    void getOnAnActionPathIs405() {
        Created created = pendingRestaurantWithPendingDocuments();
        long documentId = created.document(DocumentType.BUSINESS_LICENSE, PENDING).getId();

        Response response = get(documentPath(created.restaurant().getId(), documentId) + "/approve", admin());

        assertError(response, 405, "METHOD_NOT_ALLOWED");
        assertThat(documentStatus(documentId)).isEqualTo("PENDING");
    }

    // ----- mọi đường trong nhóm này không ghi sự kiện -----

    @Test
    void noPathOfThisGroupWritesAnOutboxEvent() {
        Created created = pendingRestaurantWithPendingDocuments();
        long restaurantId = created.restaurant().getId();
        long license = created.document(DocumentType.BUSINESS_LICENSE, PENDING).getId();
        long certificate = created.document(DocumentType.FOOD_SAFETY_CERTIFICATE, PENDING).getId();

        assertThat(approveDocument(restaurantId, license, admin()).status()).isEqualTo(200);
        assertThat(rejectDocument(restaurantId, certificate, reasonJson("Không đạt"), admin()).status())
                .isEqualTo(200);
        assertThat(approveDocument(restaurantId, license, admin()).status()).isEqualTo(409);
        assertThat(rejectDocument(restaurantId, certificate, "{}", admin()).status()).isEqualTo(400);
        assertThat(approveDocument(restaurantId, 987_654_321L, admin()).status()).isEqualTo(404);

        assertThat(outboxCount()).isZero();
    }
}
