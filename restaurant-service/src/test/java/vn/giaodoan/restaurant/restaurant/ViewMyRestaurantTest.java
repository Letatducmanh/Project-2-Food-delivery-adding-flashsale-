package vn.giaodoan.restaurant.restaurant;

import static org.assertj.core.api.Assertions.assertThat;
import static vn.giaodoan.restaurant.document.DocumentStatus.APPROVED;
import static vn.giaodoan.restaurant.document.DocumentStatus.PENDING;
import static vn.giaodoan.restaurant.document.DocumentStatus.REJECTED;
import static vn.giaodoan.restaurant.document.DocumentStatus.SUPERSEDED;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.support.RestaurantIntegrationTest;

/**
 * US1, đường 3 của contracts/restaurant-api.md: xem hồ sơ của tôi ({@code GET /restaurants/me}).
 *
 * <p>Phủ: FR-015, FR-016, FR-040, FR-041, FR-014a (giấy {@code SUPERSEDED} không hiển thị). Hồ sơ được dựng trực tiếp
 * bằng repository ({@code RestaurantFixtures}) nên test này độc lập với luồng nộp hồ sơ. Mọi giá trị kỳ vọng lấy từ
 * contracts/restaurant-api.md mục 0 và 3.
 */
class ViewMyRestaurantTest extends RestaurantIntegrationTest {

    private static final String PATH = "/restaurants/me";
    private static final Instant SUBMITTED = Instant.parse("2026-11-21T09:00:00Z");

    private static final Set<String> RESTAURANT_VIEW_FIELDS = Set.of("id", "version", "ownerId", "name", "phone",
            "street", "ward", "province", "deliveryFee", "approvalStatus", "reviewNote", "reviewedBy", "reviewedAt",
            "operatingStatus", "submittedAt", "cuisines", "documents", "description", "hasLogo", "hasCover");
    private static final Set<String> DOCUMENT_VIEW_FIELDS = Set.of("id", "docType", "fileName", "contentType",
            "fileSizeBytes", "status", "reviewNote", "reviewedBy", "reviewedAt", "uploadedAt");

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

    /** Gọi {@code GET /restaurants/me} và khẳng định 200 (để ca lỗi báo "sai mã HTTP" thay vì lỗi đọc JSON). */
    private JsonNode viewOf(long owner) {
        Response response = get(PATH, Identity.merchant(owner));
        assertThat(response.status()).as(response.text()).isEqualTo(200);
        return response.json();
    }

    private static Set<String> propertyNames(JsonNode node) {
        return new LinkedHashSet<>(node.propertyNames());
    }

    private static JsonNode documentOf(JsonNode view, String docType) {
        for (JsonNode document : view.get("documents")) {
            if (document.get("docType").asString().equals(docType)) {
                return document;
            }
        }
        return null;
    }

    // ----- chưa nộp hồ sơ -----

    @Test
    void ownerWithoutARestaurantGets404RestaurantNotFoundInTheStandardFormat() {
        Response response = get(PATH, Identity.merchant(42));

        assertThat(response.status()).isEqualTo(404);
        assertThat(response.header("Content-Type")).startsWith("application/json");
        JsonNode body = response.json();
        assertThat(body.get("code").asString()).isEqualTo("RESTAURANT_NOT_FOUND");
        assertThat(body.get("message").asString()).isNotBlank();
        assertThat(body.get("timestamp").asString()).isNotBlank();
        assertThat(body.get("traceId").asString()).isNotBlank();
    }

    // ----- hồ sơ đang chờ duyệt -----

    @Test
    void pendingRestaurantIsReturnedWithEveryFieldOfRestaurantView() {
        var created = fixtures().restaurant(42).name("Quán Bún Bò Cô Ba").createdAt(SUBMITTED).deliveryFee(15000)
                .cuisines(2, 1).create();

        Response response = get(PATH, Identity.merchant(42));

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.header("Content-Type")).startsWith("application/json");
        JsonNode view = response.json();
        assertThat(propertyNames(view)).isEqualTo(RESTAURANT_VIEW_FIELDS);
        assertThat(view.get("id").asLong()).isEqualTo(created.restaurant().getId());
        assertThat(view.get("version").asInt()).isZero();
        assertThat(view.get("ownerId").asLong()).isEqualTo(42);
        assertThat(view.get("name").asString()).isEqualTo("Quán Bún Bò Cô Ba");
        assertThat(view.get("phone").asString()).isEqualTo("0901234567");
        assertThat(view.get("street").asString()).isEqualTo("12 Nguyễn Trãi");
        assertThat(view.get("ward").asString()).isEqualTo("Phường Bến Thành");
        assertThat(view.get("province").asString()).isEqualTo("TP. Hồ Chí Minh");
        assertThat(view.get("deliveryFee").asLong()).isEqualTo(15000);
        assertThat(view.get("approvalStatus").asString()).isEqualTo("PENDING");
        assertThat(view.get("operatingStatus").asString()).isEqualTo("PAUSED");
        assertThat(view.get("reviewNote").isNull()).isTrue();
        assertThat(view.get("reviewedBy").isNull()).isTrue();
        assertThat(view.get("reviewedAt").isNull()).isTrue();
        assertThat(view.get("submittedAt").asString()).isEqualTo("2026-11-21T09:00:00Z");
    }

    @Test
    void cuisinesAreListedByPositionWithTheirDetails() {
        fixtures().restaurant(42).cuisines(2, 1).create();

        JsonNode cuisines = viewOf(42).get("cuisines");

        assertThat(cuisines).hasSize(2);
        assertThat(cuisines.get(0).get("id").asInt()).isEqualTo(2);
        assertThat(cuisines.get(0).get("name").asString()).isEqualTo("Bún, phở, miến");
        assertThat(cuisines.get(0).get("slug").asString()).isEqualTo("bun-pho-mien");
        assertThat(cuisines.get(0).get("icon").asString()).isEqualTo("/icons/cuisine/bun-pho-mien.svg");
        assertThat(cuisines.get(0).get("position").asInt()).isEqualTo(1);
        assertThat(cuisines.get(1).get("id").asInt()).isEqualTo(1);
        assertThat(cuisines.get(1).get("name").asString()).isEqualTo("Cơm");
        assertThat(cuisines.get(1).get("position").asInt()).isEqualTo(2);
    }

    @Test
    void documentsShowTypeFileNameContentTypeSizeStatusAndUploadTime() {
        var created = fixtures().restaurant(42).createdAt(SUBMITTED).create();

        JsonNode view = viewOf(42);

        assertThat(view.get("documents")).hasSize(2);
        JsonNode license = documentOf(view, "BUSINESS_LICENSE");
        JsonNode certificate = documentOf(view, "FOOD_SAFETY_CERTIFICATE");
        assertThat(propertyNames(license)).isEqualTo(DOCUMENT_VIEW_FIELDS);
        assertThat(propertyNames(certificate)).isEqualTo(DOCUMENT_VIEW_FIELDS);
        assertThat(license.get("id").asLong())
                .isEqualTo(created.document(vn.giaodoan.restaurant.document.DocumentType.BUSINESS_LICENSE, PENDING)
                        .getId());
        assertThat(license.get("fileName").asString()).isEqualTo("gpkd.pdf");
        assertThat(license.get("contentType").asString()).isEqualTo("application/pdf");
        assertThat(license.get("fileSizeBytes").asInt()).isPositive();
        assertThat(license.get("status").asString()).isEqualTo("PENDING");
        assertThat(license.get("reviewNote").isNull()).isTrue();
        assertThat(license.get("reviewedBy").isNull()).isTrue();
        assertThat(license.get("reviewedAt").isNull()).isTrue();
        assertThat(license.get("uploadedAt").asString()).isEqualTo("2026-11-21T09:00:00Z");
        assertThat(certificate.get("fileName").asString()).isEqualTo("attp.pdf");
    }

    // ----- hồ sơ bị từ chối và đã duyệt -----

    @Test
    void rejectedRestaurantShowsTheReasonAndWhoReviewedItAndWhen() {
        fixtures().restaurant(42).createdAt(SUBMITTED).approval(ApprovalStatus.REJECTED)
                .reviewNote("Địa chỉ không khớp giấy phép").create();

        JsonNode view = viewOf(42);

        assertThat(view.get("approvalStatus").asString()).isEqualTo("REJECTED");
        assertThat(view.get("reviewNote").asString()).isEqualTo("Địa chỉ không khớp giấy phép");
        assertThat(view.get("reviewedBy").asLong()).isEqualTo(1);
        assertThat(view.get("reviewedAt").asString()).isEqualTo("2026-11-21T09:01:00Z");
        assertThat(view.get("operatingStatus").asString()).isEqualTo("PAUSED");
    }

    @Test
    void rejectedDocumentShowsItsOwnReasonAndReviewer() {
        fixtures().restaurant(42).createdAt(SUBMITTED).approval(ApprovalStatus.REJECTED)
                .license(REJECTED).safetyCertificate(APPROVED).create();

        JsonNode view = viewOf(42);

        JsonNode license = documentOf(view, "BUSINESS_LICENSE");
        assertThat(license.get("status").asString()).isEqualTo("REJECTED");
        assertThat(license.get("reviewNote").asString()).isEqualTo("Giấy tờ không đạt");
        assertThat(license.get("reviewedBy").asLong()).isEqualTo(1);
        assertThat(license.get("reviewedAt").asString()).isNotBlank();
        assertThat(documentOf(view, "FOOD_SAFETY_CERTIFICATE").get("status").asString()).isEqualTo("APPROVED");
    }

    @Test
    void approvedAndOpenRestaurantShowsOpenAndNoReviewNote() {
        fixtures().restaurant(42).createdAt(SUBMITTED).approval(ApprovalStatus.APPROVED)
                .operating(OperatingStatus.OPEN).create();

        JsonNode view = viewOf(42);

        assertThat(view.get("approvalStatus").asString()).isEqualTo("APPROVED");
        assertThat(view.get("operatingStatus").asString()).isEqualTo("OPEN");
        assertThat(view.get("reviewNote").isNull()).isTrue();
        assertThat(view.get("reviewedBy").asLong()).isEqualTo(1);
        assertThat(view.get("reviewedAt").asString()).isEqualTo("2026-11-21T09:01:00Z");
        for (JsonNode document : view.get("documents")) {
            assertThat(document.get("status").asString()).isEqualTo("APPROVED");
        }
    }

    // ----- giấy SUPERSEDED không hiển thị -----

    @Test
    void supersededDocumentsAreNeverListed() {
        var created = fixtures().restaurant(42).createdAt(SUBMITTED).approval(ApprovalStatus.APPROVED)
                .license(SUPERSEDED, SUPERSEDED, APPROVED, PENDING).safetyCertificate(SUPERSEDED, APPROVED).create();
        assertThat(created.documents()).hasSize(6);

        JsonNode view = viewOf(42);

        List<String> statuses = new java.util.ArrayList<>();
        for (JsonNode document : view.get("documents")) {
            statuses.add(document.get("status").asString());
        }
        assertThat(statuses).hasSize(3).doesNotContain("SUPERSEDED");
        assertThat(statuses).containsExactlyInAnyOrder("APPROVED", "PENDING", "APPROVED");
    }

    // ----- chỉ thấy quán của mình -----

    @Test
    void anotherOwnerDoesNotSeeMyRestaurantAndGetsTheSame404AsSomeoneWithNone() {
        fixtures().restaurant(42).name("Quán của A").create();

        Response other = get(PATH, Identity.merchant(43));
        Response nobody = get(PATH, Identity.merchant(99));

        assertThat(other.status()).isEqualTo(404);
        assertThat(other.json().get("code").asString()).isEqualTo("RESTAURANT_NOT_FOUND");
        assertThat(other.text()).doesNotContain("Quán của A");
        assertThat(nobody.status()).isEqualTo(404);
        assertThat(nobody.json().get("code").asString()).isEqualTo("RESTAURANT_NOT_FOUND");
        assertThat(nobody.json().get("message").asString()).isEqualTo(other.json().get("message").asString());
    }

    @Test
    void eachOwnerSeesOnlyTheirOwnRestaurantAndDocuments() {
        var a = fixtures().restaurant(42).name("Quán của A").cuisines(1).create();
        var b = fixtures().restaurant(43).name("Quán của B").cuisines(3, 4).create();

        JsonNode viewA = viewOf(42);
        JsonNode viewB = viewOf(43);

        assertThat(viewA.get("id").asLong()).isEqualTo(a.restaurant().getId());
        assertThat(viewA.get("ownerId").asLong()).isEqualTo(42);
        assertThat(viewA.get("name").asString()).isEqualTo("Quán của A");
        assertThat(viewA.get("cuisines")).hasSize(1);
        assertThat(viewB.get("id").asLong()).isEqualTo(b.restaurant().getId());
        assertThat(viewB.get("ownerId").asLong()).isEqualTo(43);
        assertThat(viewB.get("name").asString()).isEqualTo("Quán của B");
        assertThat(viewB.get("cuisines")).hasSize(2);
        Set<Long> idsA = new LinkedHashSet<>();
        for (JsonNode document : viewA.get("documents")) {
            idsA.add(document.get("id").asLong());
        }
        for (JsonNode document : viewB.get("documents")) {
            assertThat(idsA).doesNotContain(document.get("id").asLong());
        }
    }

    @Test
    void theRestaurantIsFoundByTheCallerIdentityAndNotByAnythingTheCallerSends() {
        fixtures().restaurant(42).name("Quán của A").create();
        fixtures().restaurant(43).name("Quán của B").create();

        Response response = get(PATH + "?ownerId=43&id=1", Identity.merchant(42));

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.json().get("name").asString()).isEqualTo("Quán của A");
    }

    // ----- không lộ chi tiết nội bộ -----

    @Test
    void noDescriptionImageOrOpeningHoursFieldAppears() {
        fixtures().restaurant(42).create();

        JsonNode view = viewOf(42);

        assertThat(propertyNames(view)).isEqualTo(RESTAURANT_VIEW_FIELDS).doesNotContain("logoUrl", "coverImageUrl", "openTime",
                "closeTime", "openingHours", "ratingAvg", "ratingCount", "searchText", "createdAt", "updatedAt");
    }

    @Test
    void responseAndLogsNeverContainTheStorageDirectoryOrStoredFileNames() {
        var created = fixtures().restaurant(42).create();
        rootLogger.setLevel(Level.DEBUG);

        Response response = get(PATH, Identity.merchant(42));

        assertThat(response.status()).isEqualTo(200);
        String dir = documentsDir().toString();
        assertThat(response.text()).doesNotContain(dir).doesNotContain("file_url").doesNotContain("fileUrl")
                .doesNotContain("storageKey");
        for (var document : created.documents()) {
            assertThat(response.text()).doesNotContain(document.getStorageKey());
        }
        for (ILoggingEvent event : logs.list) {
            assertThat(event.getFormattedMessage()).doesNotContain(dir);
            assertThat(String.valueOf(event.getThrowableProxy())).doesNotContain(dir);
        }
    }

    // ----- vai trò -----

    @Test
    void aCustomerIs403() {
        fixtures().restaurant(42).create();

        Response response = get(PATH, Identity.customer(42));

        assertThat(response.status()).isEqualTo(403);
        assertThat(response.json().get("code").asString()).isEqualTo("FORBIDDEN");
    }

    @Test
    void anAdminIs403() {
        Response response = get(PATH, Identity.admin(1));

        assertThat(response.status()).isEqualTo(403);
        assertThat(response.json().get("code").asString()).isEqualTo("FORBIDDEN");
    }

    @Test
    void aMissingUserIdIs401() {
        fixtures().restaurant(42).create();

        Response response = get(PATH, Identity.anonymous());

        assertThat(response.status()).isEqualTo(401);
        assertThat(response.json().get("code").asString()).isEqualTo("UNAUTHENTICATED");
    }
}
