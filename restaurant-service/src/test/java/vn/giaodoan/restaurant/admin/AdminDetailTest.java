package vn.giaodoan.restaurant.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static vn.giaodoan.restaurant.document.DocumentStatus.APPROVED;
import static vn.giaodoan.restaurant.document.DocumentStatus.PENDING;
import static vn.giaodoan.restaurant.document.DocumentStatus.REJECTED;
import static vn.giaodoan.restaurant.document.DocumentStatus.SUPERSEDED;

import java.io.IOException;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import vn.giaodoan.restaurant.document.DocumentType;
import vn.giaodoan.restaurant.document.RestaurantDocument;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.support.AdminIntegrationTest;
import vn.giaodoan.restaurant.support.StoreState;
import vn.giaodoan.restaurant.support.TableDump;
import vn.giaodoan.restaurant.support.TestFiles;

/**
 * US2, đường 11 và 12 của contracts/restaurant-api.md: chi tiết hồ sơ và tải tệp giấy tờ của Admin
 * ({@code GET /admin/restaurants/{id}}, {@code GET /admin/restaurants/{id}/documents/{documentId}/file}).
 *
 * <p>Phủ: FR-029 (chi tiết và tải từng tệp), FR-012 và FR-013 (tải về an toàn, cùng header như đường của chủ quán),
 * FR-014a (không hiển thị giấy {@code SUPERSEDED}), FR-040, FR-041; D11, D12; acceptance scenario 2 và 10 của US2. Hồ sơ và
 * tệp dựng bằng {@code RestaurantFixtures}; kỳ vọng lấy từ contracts/restaurant-api.md mục 0, 7, 11, 12.
 */
class AdminDetailTest extends AdminIntegrationTest {

    private static final Instant T0 = Instant.parse("2026-11-21T09:00:00Z");

    private JsonNode detail(long restaurantId) {
        Response response = get(restaurantPath(restaurantId), admin());
        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.header("Content-Type")).startsWith("application/json");
        return response.json();
    }

    private static JsonNode documentOf(JsonNode view, String docType) {
        for (JsonNode document : view.get("documents")) {
            if (document.get("docType").asString().equals(docType)) {
                return document;
            }
        }
        return null;
    }

    // ----- chi tiết ở mọi trạng thái -----

    @ParameterizedTest(name = "chi tiết hồ sơ {0}")
    @ValueSource(strings = { "PENDING", "APPROVED", "REJECTED" })
    void detailIsAvailableInEveryApprovalState(String state) {
        var created = fixtures().restaurant(42).name("Quán Bún Bò Cô Ba").createdAt(T0).deliveryFee(15000)
                .cuisines(2, 1).approval(ApprovalStatus.valueOf(state)).create();

        JsonNode view = detail(created.restaurant().getId());

        assertThat(propertyNames(view)).isEqualTo(RESTAURANT_VIEW_FIELDS);
        assertThat(view.get("id").asLong()).isEqualTo(created.restaurant().getId());
        assertThat(view.get("ownerId").asLong()).isEqualTo(42);
        assertThat(view.get("name").asString()).isEqualTo("Quán Bún Bò Cô Ba");
        assertThat(view.get("phone").asString()).isEqualTo("0901234567");
        assertThat(view.get("street").asString()).isEqualTo("12 Nguyễn Trãi");
        assertThat(view.get("ward").asString()).isEqualTo("Phường Bến Thành");
        assertThat(view.get("province").asString()).isEqualTo("TP. Hồ Chí Minh");
        assertThat(view.get("deliveryFee").asLong()).isEqualTo(15000);
        assertThat(view.get("approvalStatus").asString()).isEqualTo(state);
        assertThat(view.get("operatingStatus").asString()).isEqualTo("PAUSED");
        assertThat(view.get("submittedAt").asString()).isEqualTo("2026-11-21T09:00:00Z");
        assertThat(view.get("cuisines")).hasSize(2);
        assertThat(view.get("cuisines").get(0).get("id").asInt()).isEqualTo(2);
        assertThat(view.get("cuisines").get(0).get("position").asInt()).isEqualTo(1);
        assertThat(view.get("cuisines").get(1).get("id").asInt()).isEqualTo(1);
        assertThat(view.get("documents")).hasSize(2);
    }

    @Test
    void aRejectedRestaurantShowsItsReasonAndReviewer() {
        long id = fixtures().restaurant(42).createdAt(T0).approval(ApprovalStatus.REJECTED)
                .reviewNote("Địa chỉ không khớp giấy phép").create().restaurant().getId();

        JsonNode view = detail(id);

        assertThat(view.get("reviewNote").asString()).isEqualTo("Địa chỉ không khớp giấy phép");
        assertThat(view.get("reviewedBy").asLong()).isEqualTo(1);
        assertThat(view.get("reviewedAt").asString()).isEqualTo("2026-11-21T09:01:00Z");
    }

    @Test
    void anApprovedAndOpenRestaurantShowsOpen() {
        long id = fixtures().restaurant(42).approval(ApprovalStatus.APPROVED).operating(OperatingStatus.OPEN).create()
                .restaurant().getId();

        JsonNode view = detail(id);

        assertThat(view.get("approvalStatus").asString()).isEqualTo("APPROVED");
        assertThat(view.get("operatingStatus").asString()).isEqualTo("OPEN");
    }

    @Test
    void documentsShowEveryFieldOfDocumentViewAndNeverSuperseded() {
        var created = fixtures().restaurant(42).createdAt(T0).approval(ApprovalStatus.APPROVED)
                .license(SUPERSEDED, SUPERSEDED, APPROVED, PENDING).safetyCertificate(SUPERSEDED, APPROVED).create();

        JsonNode view = detail(created.restaurant().getId());

        List<String> statuses = new ArrayList<>();
        for (JsonNode document : view.get("documents")) {
            assertThat(propertyNames(document)).isEqualTo(DOCUMENT_VIEW_FIELDS);
            statuses.add(document.get("status").asString());
        }
        assertThat(statuses).hasSize(3).doesNotContain("SUPERSEDED");
        assertThat(statuses).containsExactlyInAnyOrder("APPROVED", "PENDING", "APPROVED");
        JsonNode pending = null;
        for (JsonNode document : view.get("documents")) {
            if (document.get("status").asString().equals("PENDING")) {
                pending = document;
            }
        }
        assertThat(pending).isNotNull();
        assertThat(pending.get("docType").asString()).isEqualTo("BUSINESS_LICENSE");
        assertThat(pending.get("fileName").asString()).isEqualTo("gpkd.pdf");
        assertThat(pending.get("contentType").asString()).isEqualTo("application/pdf");
        assertThat(pending.get("fileSizeBytes").asInt()).isEqualTo(TestFiles.pdf().length);
        assertThat(pending.get("reviewNote").isNull()).isTrue();
    }

    @Test
    void aRejectedDocumentShowsItsReasonAndReviewer() {
        long id = fixtures().restaurant(42).createdAt(T0).license(REJECTED).safetyCertificate(PENDING).create()
                .restaurant().getId();

        JsonNode license = documentOf(detail(id), "BUSINESS_LICENSE");

        assertThat(license.get("status").asString()).isEqualTo("REJECTED");
        assertThat(license.get("reviewNote").asString()).isEqualTo("Giấy tờ không đạt");
        assertThat(license.get("reviewedBy").asLong()).isEqualTo(1);
    }

    @Test
    void detailNeverRevealsStoragePathsOrStoredNames() {
        var created = fixtures().restaurant(42).create();

        Response response = get(restaurantPath(created.restaurant().getId()), admin());

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.text()).doesNotContain(documentsDir().toString()).doesNotContain("file_url")
                .doesNotContain("fileUrl").doesNotContain("storageKey");
        for (RestaurantDocument document : created.documents()) {
            assertThat(response.text()).doesNotContain(document.getStorageKey());
        }
    }

    @Test
    void anAdminSeesAnyOwnersRestaurant() {
        long a = fixtures().restaurant(42).name("Quán của A").create().restaurant().getId();
        long b = fixtures().restaurant(43).name("Quán của B").create().restaurant().getId();

        assertThat(detail(a).get("name").asString()).isEqualTo("Quán của A");
        assertThat(detail(b).get("name").asString()).isEqualTo("Quán của B");
    }

    // ----- lỗi chi tiết -----

    @Test
    void anUnknownRestaurantIs404RestaurantNotFound() {
        fixtures().restaurant(42).create();

        assertError(get(restaurantPath(987_654_321L), admin()), 404, "RESTAURANT_NOT_FOUND");
    }

    @Test
    void aNonNumericRestaurantIdIs400() {
        Response response = get("/admin/restaurants/abc", admin());

        assertError(response, 400, "VALIDATION_ERROR", "id");
        // traceId là UUID ngẫu nhiên có thể tự chứa "abc": kiểm trên thân đã bỏ traceId
        ObjectNode withoutTraceId = (ObjectNode) response.json();
        withoutTraceId.remove("traceId");
        assertThat(withoutTraceId.toString()).doesNotContain("abc");
    }

    // ----- tải tệp qua đường Admin -----

    private RestaurantDocument addDocument(long restaurantId, DocumentType type, String originalName,
            String contentType, String extension, byte[] bytes) throws IOException {
        String key = UUID.randomUUID() + "." + extension;
        Files.write(documentsDir().resolve(key), bytes);
        return restaurantDocumentRepository.saveAndFlush(RestaurantDocument.pending(restaurantId, type, originalName,
                key, contentType, bytes.length, T0));
    }

    @Test
    void anAdminDownloadsTheExactBytesWithTheSafeHeaders() throws IOException {
        long restaurantId = fixtures().restaurant(42).create().restaurant().getId();
        byte[] bytes = TestFiles.largePdf(70_000);
        RestaurantDocument document = addDocument(restaurantId, DocumentType.OTHER, "Giấy phép số 1.pdf",
                "application/pdf", "pdf", bytes);

        Response response = get(documentPath(restaurantId, document.getId()) + "/file", admin());

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.body()).isEqualTo(bytes);
        assertThat(response.header("Content-Type")).isEqualTo("application/pdf");
        assertThat(response.header("Content-Disposition")).isEqualTo(
                "attachment; filename*=UTF-8''Gi%E1%BA%A5y%20ph%C3%A9p%20s%E1%BB%91%201.pdf");
        assertThat(response.header("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.header("Content-Security-Policy")).isEqualTo("default-src 'none'; sandbox");
        assertThat(response.header("Cache-Control")).isEqualTo("private, no-store");
        assertThat(response.headers().map().toString()).doesNotContain(document.getStorageKey())
                .doesNotContain(documentsDir().toString());
    }

    @Test
    void contentTypeComesFromTheStoredTypeNotFromTheOriginalName() throws IOException {
        long restaurantId = fixtures().restaurant(42).create().restaurant().getId();
        RestaurantDocument document = addDocument(restaurantId, DocumentType.OTHER, "anh-chup.pdf", "image/png",
                "png", TestFiles.png());

        Response response = get(documentPath(restaurantId, document.getId()) + "/file", admin());

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.header("Content-Type")).isEqualTo("image/png");
        assertThat(response.body()).isEqualTo(TestFiles.png());
    }

    @Test
    void anAdminCanDownloadBothDocumentsOfAnyOwnersRestaurant() {
        var created = fixtures().restaurant(42).create();

        for (RestaurantDocument document : created.documents()) {
            Response response = get(documentPath(created.restaurant().getId(), document.getId()) + "/file", admin());

            assertThat(response.status()).isEqualTo(200);
            assertThat(response.body()).isEqualTo(TestFiles.pdf());
        }
    }

    @Test
    void aDocumentThatBelongsToAnotherRestaurantIs404DocumentNotFound() {
        long mine = fixtures().restaurant(42).create().restaurant().getId();
        long othersDocument = fixtures().restaurant(43).create().documents().get(0).getId();

        Response response = get(documentPath(mine, othersDocument) + "/file", admin());

        assertError(response, 404, "DOCUMENT_NOT_FOUND");
        assertThat(response.body()).isNotEqualTo(TestFiles.pdf());
    }

    @Test
    void anUnknownDocumentOfAKnownRestaurantIs404DocumentNotFound() {
        long restaurantId = fixtures().restaurant(42).create().restaurant().getId();

        assertError(get(documentPath(restaurantId, 987_654_321L) + "/file", admin()), 404, "DOCUMENT_NOT_FOUND");
    }

    @Test
    void anUnknownRestaurantWithARealDocumentIdIs404RestaurantNotFound() {
        long documentId = fixtures().restaurant(42).create().documents().get(0).getId();

        assertError(get(documentPath(987_654_321L, documentId) + "/file", admin()), 404, "RESTAURANT_NOT_FOUND");
    }

    @Test
    void aFileMissingFromTheStoreIs500DocumentFileMissingAndNothingChanges() throws IOException {
        var created = fixtures().restaurant(42).create();
        RestaurantDocument document = created.documents().get(0);
        Files.delete(documentsDir().resolve(document.getStorageKey()));
        var before = TableDump.take(jdbc);
        StoreState filesBefore = StoreState.take(jdbc, documentsDir());

        Response response = get(documentPath(created.restaurant().getId(), document.getId()) + "/file", admin());

        assertError(response, 500, "DOCUMENT_FILE_MISSING");
        assertThat(response.text()).doesNotContain(documentsDir().toString()).doesNotContain(document.getStorageKey())
                .doesNotContain("NoSuchFile");
        assertThat(TableDump.take(jdbc)).isEqualTo(before);
        assertThat(StoreState.take(jdbc, documentsDir())).isEqualTo(filesBefore);
    }

    @Test
    void downloadingChangesNothing() {
        var created = fixtures().restaurant(42).create();
        var before = TableDump.take(jdbc);
        StoreState filesBefore = StoreState.take(jdbc, documentsDir());

        Response response = get(documentPath(created.restaurant().getId(), created.documents().get(0).getId())
                + "/file", admin());

        assertThat(response.status()).isEqualTo(200);
        assertThat(TableDump.take(jdbc)).isEqualTo(before);
        assertThat(StoreState.take(jdbc, documentsDir())).isEqualTo(filesBefore);
    }

    // ----- vai trò -----

    @Test
    void aMerchantIs403OnDetailAndOnDownload() {
        var created = fixtures().restaurant(42).create();
        String detailPath = restaurantPath(created.restaurant().getId());
        String filePath = documentPath(created.restaurant().getId(), created.documents().get(0).getId()) + "/file";

        Response detail = get(detailPath, Identity.merchant(42));
        Response file = get(filePath, Identity.merchant(42));

        assertError(detail, 403, "FORBIDDEN");
        assertError(file, 403, "FORBIDDEN");
        assertThat(file.body()).isNotEqualTo(TestFiles.pdf());
    }

    @Test
    void aCustomerIs403OnDetailAndOnDownload() {
        var created = fixtures().restaurant(42).create();

        assertError(get(restaurantPath(created.restaurant().getId()), Identity.customer(5)), 403, "FORBIDDEN");
        assertError(get(documentPath(created.restaurant().getId(), created.documents().get(0).getId()) + "/file",
                Identity.customer(5)), 403, "FORBIDDEN");
    }

    @Test
    void aMissingUserIdIs401OnDetailAndOnDownload() {
        var created = fixtures().restaurant(42).create();

        assertError(get(restaurantPath(created.restaurant().getId()), Identity.anonymous()), 401, "UNAUTHENTICATED");
        assertError(get(documentPath(created.restaurant().getId(), created.documents().get(0).getId()) + "/file",
                Identity.anonymous()), 401, "UNAUTHENTICATED");
    }
}
