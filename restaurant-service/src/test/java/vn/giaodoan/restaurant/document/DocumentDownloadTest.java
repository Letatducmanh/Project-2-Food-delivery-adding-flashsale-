package vn.giaodoan.restaurant.document;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.time.Instant;
import java.util.Random;
import java.util.UUID;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import vn.giaodoan.restaurant.support.RestaurantIntegrationTest;
import vn.giaodoan.restaurant.support.StoreState;
import vn.giaodoan.restaurant.support.TestFiles;

/**
 * US1, đường 7 của contracts/restaurant-api.md: chủ quán tải tệp giấy tờ của mình
 * ({@code GET /restaurants/me/documents/{documentId}/file}).
 *
 * <p>Phủ: FR-012, FR-013, FR-016, FR-011 (tên lưu không lộ), FR-040, FR-041; SC-006 (người không sở hữu không phân biệt
 * được "không có" với "của người khác"); decisions D11 (tệp không bao giờ được thực thi), D12 (tệp mất khỏi kho). Hồ sơ và
 * tệp được dựng trực tiếp bằng repository và đĩa nên test độc lập với luồng nộp. Khẳng định kiểm cả byte, header, thân
 * lỗi, dòng DB lẫn kho tệp. Mọi giá trị kỳ vọng lấy từ contracts/restaurant-api.md mục 7.
 */
class DocumentDownloadTest extends RestaurantIntegrationTest {

    private static final long OWNER = 42L;

    private ListAppender<ILoggingEvent> logs;
    private Logger rootLogger;
    private Level originalLevel;

    @BeforeEach
    void captureLogs() {
        rootLogger = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        originalLevel = rootLogger.getLevel();
        logs = new ListAppender<>();
        logs.start();
        rootLogger.addAppender(logs);
    }

    @AfterEach
    void releaseLogs() {
        rootLogger.detachAppender(logs);
        rootLogger.setLevel(originalLevel);
    }

    private static String path(long documentId) {
        return "/restaurants/me/documents/" + documentId + "/file";
    }

    /** Thêm một giấy tờ có tệp thật trên đĩa với tên gốc, loại nội dung và byte tùy ý. */
    private RestaurantDocument addDocument(long restaurantId, DocumentType type, String originalName,
            String contentType, String extension, byte[] bytes) throws IOException {
        String key = UUID.randomUUID() + "." + extension;
        Files.write(documentsDir().resolve(key), bytes);
        return restaurantDocumentRepository.saveAndFlush(RestaurantDocument.pending(restaurantId, type, originalName,
                key, contentType, bytes.length, Instant.parse("2026-11-21T09:00:00Z")));
    }

    private static byte[] randomPdf(int size) {
        byte[] data = new byte[size];
        new Random(20261121L).nextBytes(data);
        System.arraycopy(TestFiles.PDF_HEADER, 0, data, 0, TestFiles.PDF_HEADER.length);
        return data;
    }

    private static JsonNode withoutTimeAndTrace(JsonNode body) {
        ObjectNode copy = ((ObjectNode) body).deepCopy();
        copy.remove("timestamp");
        copy.remove("traceId");
        return copy;
    }

    // ----- thành công -----

    @Test
    void ownerDownloadsTheExactBytesTheyUploaded() throws IOException {
        long restaurantId = fixtures().restaurant(OWNER).create().restaurant().getId();
        byte[] bytes = randomPdf(150_000);
        RestaurantDocument document = addDocument(restaurantId, DocumentType.BUSINESS_LICENSE, "gpkd.pdf",
                "application/pdf", "pdf", bytes);

        Response response = get(path(document.getId()), Identity.merchant(OWNER));

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.body()).isEqualTo(bytes);
    }

    @Test
    void headersFollowTheContract() throws IOException {
        long restaurantId = fixtures().restaurant(OWNER).create().restaurant().getId();
        RestaurantDocument document = addDocument(restaurantId, DocumentType.BUSINESS_LICENSE, "gpkd.pdf",
                "application/pdf", "pdf", TestFiles.pdf());

        Response response = get(path(document.getId()), Identity.merchant(OWNER));

        assertThat(response.header("Content-Type")).isEqualTo("application/pdf");
        assertThat(response.header("Content-Disposition")).isEqualTo("attachment; filename*=UTF-8''gpkd.pdf");
        assertThat(response.header("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.header("Content-Security-Policy")).isEqualTo("default-src 'none'; sandbox");
        assertThat(response.header("Cache-Control")).isEqualTo("private, no-store");
    }

    @Test
    void contentTypeComesFromTheStoredTypeNotFromTheOriginalFileName() throws IOException {
        long restaurantId = fixtures().restaurant(OWNER).create().restaurant().getId();
        // tên gốc ".pdf" nhưng nội dung và loại đã lưu là PNG
        RestaurantDocument png = addDocument(restaurantId, DocumentType.OTHER, "anh-chup.pdf", "image/png", "png",
                TestFiles.png());
        RestaurantDocument jpeg = addDocument(restaurantId, DocumentType.OTHER, "scan.exe", "image/jpeg", "jpg",
                TestFiles.jpeg());

        Response asPng = get(path(png.getId()), Identity.merchant(OWNER));
        Response asJpeg = get(path(jpeg.getId()), Identity.merchant(OWNER));

        assertThat(asPng.header("Content-Type")).isEqualTo("image/png");
        assertThat(asPng.body()).isEqualTo(TestFiles.png());
        assertThat(asJpeg.header("Content-Type")).isEqualTo("image/jpeg");
        assertThat(asJpeg.body()).isEqualTo(TestFiles.jpeg());
    }

    @Test
    void contentDispositionCarriesThePercentEncodedOriginalName() throws IOException {
        long restaurantId = fixtures().restaurant(OWNER).create().restaurant().getId();
        RestaurantDocument document = addDocument(restaurantId, DocumentType.BUSINESS_LICENSE,
                "Giấy phép số 1.pdf", "application/pdf", "pdf", TestFiles.pdf());

        Response response = get(path(document.getId()), Identity.merchant(OWNER));

        assertThat(response.header("Content-Disposition")).isEqualTo(
                "attachment; filename*=UTF-8''Gi%E1%BA%A5y%20ph%C3%A9p%20s%E1%BB%91%201.pdf");
    }

    @Test
    void theStoredFileNameAndTheStorageDirectoryNeverAppearInTheHeaders() throws IOException {
        long restaurantId = fixtures().restaurant(OWNER).create().restaurant().getId();
        RestaurantDocument document = addDocument(restaurantId, DocumentType.BUSINESS_LICENSE, "gpkd.pdf",
                "application/pdf", "pdf", TestFiles.pdf());

        Response response = get(path(document.getId()), Identity.merchant(OWNER));

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.header("Content-Disposition")).isNotBlank();
        String headers = response.headers().map().toString();
        assertThat(headers).doesNotContain(document.getStorageKey()).doesNotContain(documentsDir().toString());
    }

    @Test
    void downloadingChangesNothing() throws IOException {
        long restaurantId = fixtures().restaurant(OWNER).create().restaurant().getId();
        RestaurantDocument document = addDocument(restaurantId, DocumentType.BUSINESS_LICENSE, "gpkd.pdf",
                "application/pdf", "pdf", TestFiles.pdf());
        StoreState before = StoreState.take(jdbc, documentsDir());

        Response response = get(path(document.getId()), Identity.merchant(OWNER));

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.body()).isEqualTo(TestFiles.pdf());
        assertThat(StoreState.take(jdbc, documentsDir())).isEqualTo(before);
        assertThat(jdbc.queryForObject("SELECT status FROM restaurant_documents WHERE id = ?", String.class,
                document.getId())).isEqualTo("PENDING");
    }

    @Test
    void everyDocumentOfTheOwnerCanBeDownloadedByItsOwnId() {
        var created = fixtures().restaurant(OWNER).create();

        for (RestaurantDocument document : created.documents()) {
            Response response = get(path(document.getId()), Identity.merchant(OWNER));

            assertThat(response.status()).isEqualTo(200);
            assertThat(response.body()).isEqualTo(TestFiles.pdf());
        }
    }

    // ----- không phân biệt "không có" với "của người khác" -----

    @Test
    void anotherOwnersDocumentAndAMissingDocumentGiveTheSame404Body() {
        var mine = fixtures().restaurant(OWNER).create();
        long othersDocumentId = fixtures().restaurant(43).create().documents().get(0).getId();
        long missingId = 987_654_321L;

        Response others = get(path(othersDocumentId), Identity.merchant(OWNER));
        Response missing = get(path(missingId), Identity.merchant(OWNER));

        assertThat(mine.documents()).isNotEmpty();
        assertThat(others.status()).isEqualTo(404);
        assertThat(missing.status()).isEqualTo(404);
        assertThat(others.header("Content-Type")).isEqualTo(missing.header("Content-Type"));
        assertThat(others.json().get("code").asString()).isEqualTo("DOCUMENT_NOT_FOUND");
        assertThat(missing.json().get("code").asString()).isEqualTo("DOCUMENT_NOT_FOUND");
        assertThat(withoutTimeAndTrace(others.json())).isEqualTo(withoutTimeAndTrace(missing.json()));
        assertThat(others.json().get("traceId").asString()).isNotBlank();
        assertThat(others.json().get("timestamp").asString()).isNotBlank();
    }

    @Test
    void anotherOwnersFileIsNeverSent() {
        fixtures().restaurant(OWNER).create();
        long othersDocumentId = fixtures().restaurant(43).create().documents().get(0).getId();

        Response response = get(path(othersDocumentId), Identity.merchant(OWNER));

        assertThat(response.status()).isEqualTo(404);
        assertThat(response.json().get("code").asString()).isEqualTo("DOCUMENT_NOT_FOUND");
        assertThat(response.body()).isNotEqualTo(TestFiles.pdf());
        assertThat(response.header("Content-Disposition")).isNull();
        assertThat(response.header("Content-Type")).startsWith("application/json");
    }

    @Test
    void anOwnerWithoutARestaurantGetsTheSame404BodyAsForAMissingDocument() {
        long existingDocumentId = fixtures().restaurant(43).create().documents().get(0).getId();

        Response noRestaurant = get(path(existingDocumentId), Identity.merchant(77));
        Response missing = get(path(987_654_321L), Identity.merchant(77));

        assertThat(noRestaurant.status()).isEqualTo(404);
        assertThat(noRestaurant.json().get("code").asString()).isEqualTo("DOCUMENT_NOT_FOUND");
        assertThat(withoutTimeAndTrace(noRestaurant.json())).isEqualTo(withoutTimeAndTrace(missing.json()));
    }

    // ----- tệp mất khỏi kho -----

    @Test
    void aFileMissingFromTheStoreIs500DocumentFileMissingAndTheRecordIsUntouched() throws IOException {
        long restaurantId = fixtures().restaurant(OWNER).create().restaurant().getId();
        RestaurantDocument document = addDocument(restaurantId, DocumentType.OTHER, "gpkd.pdf", "application/pdf",
                "pdf", TestFiles.pdf());
        Files.delete(documentsDir().resolve(document.getStorageKey()));
        StoreState before = StoreState.take(jdbc, documentsDir());

        Response response = get(path(document.getId()), Identity.merchant(OWNER));

        assertThat(response.status()).isEqualTo(500);
        assertThat(response.header("Content-Type")).startsWith("application/json");
        JsonNode body = response.json();
        assertThat(body.get("code").asString()).isEqualTo("DOCUMENT_FILE_MISSING");
        assertThat(body.get("message").asString()).isNotBlank();
        assertThat(body.get("timestamp").asString()).isNotBlank();
        assertThat(body.get("traceId").asString()).isNotBlank();
        assertThat(response.text()).doesNotContain(documentsDir().toString()).doesNotContain(document.getStorageKey())
                .doesNotContain("NoSuchFile");
        assertThat(StoreState.take(jdbc, documentsDir())).as("không đổi dòng nào, không tạo tệp").isEqualTo(before);
        assertThat(jdbc.queryForObject("SELECT status FROM restaurant_documents WHERE id = ?", String.class,
                document.getId())).isEqualTo("PENDING");
        assertThat(jdbc.queryForObject("SELECT file_url FROM restaurant_documents WHERE id = ?", String.class,
                document.getId())).isEqualTo(document.getStorageKey());
    }

    @Test
    void aMissingFileNeverLeaksThePathIntoTheLogs() throws IOException {
        long restaurantId = fixtures().restaurant(OWNER).create().restaurant().getId();
        RestaurantDocument document = addDocument(restaurantId, DocumentType.OTHER, "gpkd.pdf", "application/pdf",
                "pdf", TestFiles.pdf());
        Files.delete(documentsDir().resolve(document.getStorageKey()));
        rootLogger.setLevel(Level.DEBUG);

        Response response = get(path(document.getId()), Identity.merchant(OWNER));

        assertThat(response.status()).isEqualTo(500);
        assertThat(response.json().get("code").asString()).isEqualTo("DOCUMENT_FILE_MISSING");
        String dir = documentsDir().toString();
        for (ILoggingEvent event : logs.list) {
            assertThat(event.getFormattedMessage()).doesNotContain(dir).doesNotContain(document.getStorageKey());
            assertThat(String.valueOf(event.getThrowableProxy())).doesNotContain(dir);
        }
    }

    @Test
    void otherFilesRemainDownloadableWhenOneIsMissing() throws IOException {
        var created = fixtures().restaurant(OWNER).create();
        RestaurantDocument first = created.documents().get(0);
        RestaurantDocument second = created.documents().get(1);
        Files.delete(documentsDir().resolve(first.getStorageKey()));

        assertThat(get(path(first.getId()), Identity.merchant(OWNER)).status()).isEqualTo(500);
        assertThat(get(path(second.getId()), Identity.merchant(OWNER)).status()).isEqualTo(200);
    }

    // ----- vai trò -----

    @Test
    void aCustomerIs403() {
        long documentId = fixtures().restaurant(OWNER).create().documents().get(0).getId();

        Response response = get(path(documentId), Identity.customer(OWNER));

        assertThat(response.status()).isEqualTo(403);
        assertThat(response.json().get("code").asString()).isEqualTo("FORBIDDEN");
        assertThat(response.body()).isNotEqualTo(TestFiles.pdf());
    }

    @Test
    void aMissingUserIdIs401() {
        long documentId = fixtures().restaurant(OWNER).create().documents().get(0).getId();

        Response response = get(path(documentId), Identity.anonymous());

        assertThat(response.status()).isEqualTo(401);
        assertThat(response.json().get("code").asString()).isEqualTo("UNAUTHENTICATED");
        assertThat(response.body()).isNotEqualTo(TestFiles.pdf());
    }
}
