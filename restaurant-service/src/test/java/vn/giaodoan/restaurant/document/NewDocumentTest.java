package vn.giaodoan.restaurant.document;

import static org.assertj.core.api.Assertions.assertThat;
import static vn.giaodoan.restaurant.document.DocumentStatus.APPROVED;

import java.io.IOException;
import java.nio.file.Files;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.support.MerchantIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantFixtures.Created;
import vn.giaodoan.restaurant.support.RestaurantRequests;
import vn.giaodoan.restaurant.support.RestaurantRequests.Multipart;
import vn.giaodoan.restaurant.support.StoreState;
import vn.giaodoan.restaurant.support.TableDump;
import vn.giaodoan.restaurant.support.TestFiles;

/**
 * US5, đường 6 (nhánh quán {@code APPROVED}) và đường 13, 14 của contracts/restaurant-api.md: quán đã duyệt nộp giấy tờ
 * mới trong lúc vẫn hoạt động, Admin duyệt hoặc từ chối giấy mới đó.
 *
 * <p>Phủ: FR-026 (chủ quán đã duyệt nộp được giấy mới, chờ xem; giấy hiện hành cũ giữ nguyên hiệu lực; quán tiếp tục hoạt
 * động, trạng thái duyệt và nhận đơn không đổi), FR-027 (mọi giấy {@code PENDING} hoặc {@code REJECTED} cũ cùng loại thành
 * "đã được thay", giấy {@code APPROVED} giữ nguyên), FR-031 (Admin duyệt giấy mới thì giấy {@code APPROVED} cũ cùng loại thành
 * "đã được thay"; Admin từ chối thì giấy cũ vẫn hợp lệ), FR-014b (bất biến giấy sau MỖI bước), FR-009, FR-010 và FR-011 (tệp:
 * kích thước, loại theo nội dung; tệp của giấy bị thay vẫn còn trong kho), FR-016, FR-037 (không sự kiện ở bất kỳ bước nào);
 * SC-009 (quán đã duyệt nộp giấy mới rồi chờ xem vẫn đã duyệt và nhận đơn bình thường, kể cả khi giấy mới bị từ chối).
 *
 * <p>Quán {@code APPROVED} dựng bằng {@code RestaurantFixtures}, kể cả đang {@code OPEN} và đang {@code PAUSED}; mỗi bước nộp
 * hoặc xử lý đi qua HTTP thật. Mọi ca khẳng định phản hồi, cả bốn bảng, kho tệp và {@code outbox_events} (KHÔNG đổi số
 * dòng, vì không có sự kiện nào ở đường của phase này). Ca bị từ chối khẳng định cả bốn bảng và kho tệp giống hệt trước.
 * Kỳ vọng lấy từ spec.md (FR-026, FR-027, FR-031, SC-009), data-model.md mục 4 (bảng chuyển trạng thái giấy) và mục 5, và
 * contracts/restaurant-api.md mục 6, 13, 14. Nhánh quán {@code APPROVED} của đường nộp giấy do T078 bảo đảm; việc Admin duyệt
 * và từ chối giấy do T059 bảo đảm (T080 đã rà soát, không phải sửa). Viết trước mã (test-first): các ca nộp thành công đỏ ở
 * lần chạy đầu vì quán {@code APPROVED} nhận {@code 409 RESTAURANT_STATE_INVALID}, xanh sau T078. Ca tệp sai loại hoặc quá
 * cỡ và ca {@code docType} sai xanh ngay từ đầu vì mã kiểm tệp và {@code docType} chạy trước khi kiểm trạng thái quán, nên
 * chúng vẫn xanh sau T078.
 */
class NewDocumentTest extends MerchantIntegrationTest {

    private static final String LICENSE = "BUSINESS_LICENSE";
    private static final String CERTIFICATE = "FOOD_SAFETY_CERTIFICATE";

    private record Snapshot(Map<String, List<Map<String, Object>>> tables, StoreState store) {
    }

    private Snapshot snapshot() {
        return new Snapshot(TableDump.take(jdbc), StoreState.take(jdbc, documentsDir()));
    }

    private void assertUnchanged(Snapshot before) {
        assertThat(TableDump.take(jdbc)).as("không đổi dữ liệu nào").isEqualTo(before.tables());
        assertThat(StoreState.take(jdbc, documentsDir())).as("kho tệp không đổi (không tệp mới, không .part)")
                .isEqualTo(before.store());
        assertThat(outboxCount()).as("không sự kiện").isZero();
    }

    private Created approved(OperatingStatus operating) {
        return fixtures().restaurant(OWNER).createdAt(T0).approval(ApprovalStatus.APPROVED).operating(operating)
                .cuisines(1, 2).deliveryFee(5000).create();
    }

    private Response uploadNew(String docType, String fileName) {
        return upload(owner(), docType, RestaurantRequests.upload(fileName, "application/pdf", TestFiles.pdf()));
    }

    /** Đã nộp thành công (201) và trả mã giấy mới. */
    private long uploaded(String docType, String fileName) {
        Response response = uploadNew(docType, fileName);
        assertThat(response.status()).as(response.text()).isEqualTo(201);
        return response.json().get("id").asLong();
    }

    private byte[] bytesOf(long documentId) throws IOException {
        return Files.readAllBytes(documentsDir().resolve((String) documentRow(documentId).get("file_url")));
    }

    /** Dòng quán không đổi ở MỌI cột (nộp giấy không ghi bảng {@code restaurants}, kể cả {@code version}, {@code updated_at}). */
    private void assertRestaurantUntouched(long id, Map<String, Object> before, OperatingStatus operating) {
        Map<String, Object> row = restaurantRow(id);
        before.keySet().forEach(column -> assertThat(row.get(column)).as("cột %s của quán không đổi", column)
                .isEqualTo(before.get(column)));
        assertThat(row.get("approval_status")).isEqualTo("APPROVED");
        assertThat(row.get("operating_status")).isEqualTo(operating.name());
    }

    private static JsonNode documentOf(JsonNode view, String docType, String status) {
        for (JsonNode document : view.get("documents")) {
            if (document.get("docType").asString().equals(docType)
                    && document.get("status").asString().equals(status)) {
                return document;
            }
        }
        return null;
    }

    // ===== nộp giấy mới =====

    static Stream<Arguments> operatingAndTypes() {
        return Stream.of(
                Arguments.of(OperatingStatus.OPEN, LICENSE, CERTIFICATE),
                Arguments.of(OperatingStatus.OPEN, CERTIFICATE, LICENSE),
                Arguments.of(OperatingStatus.PAUSED, LICENSE, CERTIFICATE),
                Arguments.of(OperatingStatus.PAUSED, CERTIFICATE, LICENSE));
    }

    @ParameterizedTest(name = "quán APPROVED đang {0}, nộp giấy mới loại {1}")
    @MethodSource("operatingAndTypes")
    void uploadingANewDocumentLeavesTheRestaurantApprovedAndTheOldDocumentValid(OperatingStatus operating,
            String docType, String otherType) throws IOException {
        Created created = approved(operating);
        long id = created.restaurant().getId();
        DocumentType type = DocumentType.valueOf(docType);
        long oldId = created.document(type, APPROVED).getId();
        byte[] oldBytes = bytesOf(oldId);
        Map<String, Object> restaurantBefore = restaurantRow(id);
        List<String> filesBefore = StoreState.filesIn(documentsDir());
        var otherBefore = jdbc.queryForList(
                "SELECT * FROM restaurant_documents WHERE restaurant_id = ? AND doc_type = ? ORDER BY id", id,
                otherType);
        Instant beforeCall = Instant.now().minusSeconds(5);

        Response response = upload(owner(), docType,
                RestaurantRequests.upload("moi.png", "image/png", TestFiles.png()));

        assertThat(response.status()).as(response.text()).isEqualTo(201);
        assertThat(response.header("Content-Type")).startsWith("application/json");
        JsonNode view = response.json();
        assertThat(propertyNames(view)).isEqualTo(DOCUMENT_VIEW_FIELDS);
        assertThat(view.get("id").asLong()).isNotEqualTo(oldId);
        assertThat(view.get("docType").asString()).isEqualTo(docType);
        assertThat(view.get("fileName").asString()).isEqualTo("moi.png");
        assertThat(view.get("contentType").asString()).isEqualTo("image/png");
        assertThat(view.get("fileSizeBytes").asLong()).isEqualTo(TestFiles.png().length);
        assertThat(view.get("status").asString()).isEqualTo("PENDING");
        assertThat(view.get("reviewNote").isNull()).isTrue();
        assertThat(view.get("reviewedBy").isNull()).isTrue();
        assertThat(Instant.parse(view.get("uploadedAt").asString())).isAfter(beforeCall)
                .isBefore(Instant.now().plusSeconds(5));
        assertThat(response.text()).as("không lộ đường dẫn lưu").doesNotContain(documentsDir().toString());

        assertThat(statusesOf(id, docType)).as("giấy hợp lệ cũ giữ nguyên, thêm một giấy chờ xem")
                .containsExactly("APPROVED", "PENDING");
        assertThat(documentRow(oldId).get("status")).isEqualTo("APPROVED");
        assertThat(jdbc.queryForList(
                "SELECT * FROM restaurant_documents WHERE restaurant_id = ? AND doc_type = ? ORDER BY id", id,
                otherType)).as("giấy của loại kia không đổi").isEqualTo(otherBefore);
        assertRestaurantUntouched(id, restaurantBefore, operating);

        List<String> filesAfter = StoreState.filesIn(documentsDir());
        String newKey = (String) documentRow(view.get("id").asLong()).get("file_url");
        assertThat(filesAfter).as("tệp mới có trong kho, tệp cũ còn nguyên").hasSize(filesBefore.size() + 1)
                .containsAll(filesBefore).contains(newKey);
        assertThat(bytesOf(oldId)).isEqualTo(oldBytes);
        assertThat(bytesOf(view.get("id").asLong())).isEqualTo(TestFiles.png());
        assertStoreMatchesRows();
        assertThat(outboxCount()).isZero();
        assertThat(queueIds(adminQueue())).as("quán đã duyệt không vào hàng chờ hồ sơ").isEmpty();
        assertDocumentInvariant(id);

        JsonNode mine = myView(owner());
        assertThat(mine.get("approvalStatus").asString()).isEqualTo("APPROVED");
        assertThat(mine.get("operatingStatus").asString()).isEqualTo(operating.name());
        assertThat(documentOf(mine, docType, "APPROVED")).as("chủ quán vẫn thấy giấy hợp lệ cũ").isNotNull();
        assertThat(documentOf(mine, docType, "PENDING")).as("và giấy chờ xem mới").isNotNull();
    }

    @Test
    void uploadingForBothTypesWorksIndependently() {
        long id = approved(OperatingStatus.OPEN).restaurant().getId();

        long license = uploaded(LICENSE, "gpkd-moi.pdf");
        long certificate = uploaded(CERTIFICATE, "attp-moi.pdf");

        assertThat(statusesOf(id, LICENSE)).containsExactly("APPROVED", "PENDING");
        assertThat(statusesOf(id, CERTIFICATE)).containsExactly("APPROVED", "PENDING");
        assertThat(documentRow(license).get("doc_type")).isEqualTo(LICENSE);
        assertThat(documentRow(certificate).get("doc_type")).isEqualTo(CERTIFICATE);
        assertThat(StoreState.filesIn(documentsDir())).hasSize(4);
        assertStoreMatchesRows();
        assertDocumentInvariant(id);
        assertThat(outboxCount()).isZero();
    }

    @Test
    void uploadingAgainForTheSameTypeSupersedesThePreviousPendingDocumentAndKeepsItsFile() throws IOException {
        long id = approved(OperatingStatus.OPEN).restaurant().getId();
        long first = uploaded(LICENSE, "lan-1.pdf");
        byte[] firstBytes = bytesOf(first);
        assertDocumentInvariant(id);

        long second = uploaded(LICENSE, "lan-2.pdf");

        assertThat(statusesOf(id, LICENSE)).as("giấy chờ cũ SUPERSEDED, chỉ còn một PENDING")
                .containsExactly("APPROVED", "SUPERSEDED", "PENDING");
        assertThat(documentRow(first).get("status")).isEqualTo("SUPERSEDED");
        assertThat(documentRow(second).get("status")).isEqualTo("PENDING");
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM restaurant_documents WHERE restaurant_id = ? AND doc_type = ? AND status = 'PENDING'",
                Long.class, id, LICENSE)).isEqualTo(1L);
        assertThat(bytesOf(first)).as("tệp của giấy bị thay vẫn còn nguyên").isEqualTo(firstBytes);
        assertThat(StoreState.filesIn(documentsDir())).hasSize(4);
        assertStoreMatchesRows();
        assertDocumentInvariant(id);
        assertThat(outboxCount()).isZero();
        JsonNode mine = myView(owner());
        assertThat(mine.get("documents")).as("không hiển thị giấy SUPERSEDED").hasSize(3);
    }

    // ===== Admin xử lý giấy mới =====

    @ParameterizedTest(name = "quán APPROVED đang {0}: Admin duyệt giấy mới")
    @EnumSource(OperatingStatus.class)
    void whenTheAdminApprovesTheNewDocumentTheOldApprovedOneIsSuperseded(OperatingStatus operating) throws IOException {
        Created created = approved(operating);
        long id = created.restaurant().getId();
        long oldId = created.document(DocumentType.BUSINESS_LICENSE, APPROVED).getId();
        byte[] oldBytes = bytesOf(oldId);
        long newId = uploaded(LICENSE, "moi.pdf");
        Map<String, Object> restaurantBefore = restaurantRow(id);
        long outboxBefore = outboxCount();

        Response response = approveDocument(id, newId, admin());

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(propertyNames(response.json())).isEqualTo(DOCUMENT_VIEW_FIELDS);
        assertThat(response.json().get("status").asString()).isEqualTo("APPROVED");
        assertThat(response.json().get("reviewedBy").asLong()).isEqualTo(ADMIN_ID);
        assertThat(statusesOf(id, LICENSE)).as("giấy APPROVED cũ thành SUPERSEDED, giấy mới APPROVED")
                .containsExactly("SUPERSEDED", "APPROVED");
        assertThat(documentRow(oldId).get("status")).isEqualTo("SUPERSEDED");
        assertThat(documentRow(newId).get("status")).isEqualTo("APPROVED");
        assertThat(bytesOf(oldId)).as("tệp của giấy bị thay vẫn còn nguyên").isEqualTo(oldBytes);
        assertThat(restaurantRow(id)).as("duyệt giấy không đụng dòng quán").isEqualTo(restaurantBefore);
        assertThat(restaurantRow(id).get("operating_status")).isEqualTo(operating.name());
        assertThat(outboxCount()).as("duyệt giấy không sự kiện").isEqualTo(outboxBefore).isZero();
        assertStoreMatchesRows();
        assertDocumentInvariant(id);
        JsonNode mine = myView(owner());
        assertThat(mine.get("approvalStatus").asString()).isEqualTo("APPROVED");
        assertThat(documentOf(mine, LICENSE, "APPROVED").get("id").asLong()).isEqualTo(newId);
    }

    @ParameterizedTest(name = "quán APPROVED đang {0}: Admin từ chối giấy mới")
    @EnumSource(OperatingStatus.class)
    void whenTheAdminRejectsTheNewDocumentTheOldOneStaysValidAndTheRestaurantKeepsWorking(OperatingStatus operating) {
        Created created = approved(operating);
        long id = created.restaurant().getId();
        long oldId = created.document(DocumentType.BUSINESS_LICENSE, APPROVED).getId();
        long newId = uploaded(LICENSE, "moi.pdf");
        Map<String, Object> restaurantBefore = restaurantRow(id);

        Response response = rejectDocument(id, newId, reasonJson("Ảnh mờ, không đọc được"), admin());

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.json().get("status").asString()).isEqualTo("REJECTED");
        assertThat(response.json().get("reviewNote").asString()).isEqualTo("Ảnh mờ, không đọc được");
        assertThat(response.json().get("reviewedBy").asLong()).isEqualTo(ADMIN_ID);
        assertThat(statusesOf(id, LICENSE)).containsExactly("APPROVED", "REJECTED");
        assertThat(documentRow(oldId).get("status")).as("giấy cũ vẫn APPROVED").isEqualTo("APPROVED");
        assertThat(restaurantRow(id)).as("quán không đổi").isEqualTo(restaurantBefore);
        assertThat(outboxCount()).isZero();
        assertDocumentInvariant(id);

        JsonNode mine = myView(owner());
        assertThat(mine.get("approvalStatus").asString()).as("SC-009: vẫn đã duyệt").isEqualTo("APPROVED");
        assertThat(mine.get("operatingStatus").asString()).as("SC-009: nhận đơn như cũ").isEqualTo(operating.name());
        JsonNode rejected = documentOf(mine, LICENSE, "REJECTED");
        assertThat(rejected).as("chủ quán thấy giấy bị từ chối").isNotNull();
        assertThat(rejected.get("reviewNote").asString()).as("và lý do ở documents").isEqualTo("Ảnh mờ, không đọc được");
        assertThat(documentOf(mine, LICENSE, "APPROVED")).isNotNull();

        // quán vẫn bật/tạm ngưng nhận đơn bình thường (SC-009)
        OperatingStatus other = operating == OperatingStatus.OPEN ? OperatingStatus.PAUSED : OperatingStatus.OPEN;
        Response toggled = putJson(ME + "/operating-status", owner(), "{\"status\":\"" + other.name() + "\"}");
        assertThat(toggled.status()).as(toggled.text()).isEqualTo(200);
        assertThat(toggled.json().get("operatingStatus").asString()).isEqualTo(other.name());
    }

    @Test
    void aRejectedNewDocumentCanBeReplacedByUploadingAgain() throws IOException {
        long id = approved(OperatingStatus.OPEN).restaurant().getId();
        long first = uploaded(LICENSE, "lan-1.pdf");
        byte[] firstBytes = bytesOf(first);
        assertThat(rejectDocument(id, first, reasonJson("Thiếu dấu"), admin()).status()).isEqualTo(200);
        assertDocumentInvariant(id);

        long second = uploaded(LICENSE, "lan-2.pdf");

        assertThat(statusesOf(id, LICENSE)).as("giấy REJECTED cũ SUPERSEDED, dòng mới PENDING, giấy APPROVED giữ nguyên")
                .containsExactly("APPROVED", "SUPERSEDED", "PENDING");
        assertThat(documentRow(first).get("status")).isEqualTo("SUPERSEDED");
        assertThat(documentRow(second).get("status")).isEqualTo("PENDING");
        assertThat(bytesOf(first)).as("tệp của giấy bị từ chối bị thay vẫn còn").isEqualTo(firstBytes);
        assertStoreMatchesRows();
        assertDocumentInvariant(id);
        assertThat(outboxCount()).isZero();
        assertThat(myView(owner()).get("approvalStatus").asString()).isEqualTo("APPROVED");
    }

    @Test
    void theWholeCycleKeepsTheInvariantAfterEveryStepAndNeverWritesAnEvent() {
        long id = approved(OperatingStatus.OPEN).restaurant().getId();
        long a = uploaded(LICENSE, "a.pdf");
        assertDocumentInvariant(id);
        long b = uploaded(LICENSE, "b.pdf");
        assertDocumentInvariant(id);
        assertThat(rejectDocument(id, b, reasonJson("Sai"), admin()).status()).isEqualTo(200);
        assertDocumentInvariant(id);
        long c = uploaded(LICENSE, "c.pdf");
        assertDocumentInvariant(id);
        assertThat(approveDocument(id, c, admin()).status()).isEqualTo(200);
        assertDocumentInvariant(id);
        long d = uploaded(LICENSE, "d.pdf");
        assertDocumentInvariant(id);

        assertThat(statusesOf(id, LICENSE)).containsExactly("SUPERSEDED", "SUPERSEDED", "SUPERSEDED", "APPROVED",
                "PENDING");
        assertThat(documentRow(a).get("status")).isEqualTo("SUPERSEDED");
        assertThat(documentRow(b).get("status")).isEqualTo("SUPERSEDED");
        assertThat(documentRow(c).get("status")).isEqualTo("APPROVED");
        assertThat(documentRow(d).get("status")).isEqualTo("PENDING");
        assertThat(StoreState.filesIn(documentsDir())).as("mọi tệp của giấy bị thay vẫn còn: 2 + 4 giấy mới").hasSize(6);
        assertStoreMatchesRows();
        assertThat(outboxCount()).isZero();
        assertThat(restaurantRow(id).get("approval_status")).isEqualTo("APPROVED");
    }

    // ===== tệp không hợp lệ: giấy hiện hành không đổi (mã kiểm tệp chạy trước khi kiểm trạng thái quán và trước khi ghi tệp) =====

    static Stream<Arguments> invalidUploads() {
        return Stream.of(
                Arguments.of("chữ đội lốt PDF", 400, (Supplier<Multipart>) () -> RestaurantRequests.upload("gia.pdf",
                        "application/pdf", TestFiles.textPretendingToBePdf())),
                Arguments.of("khai PDF nhưng nội dung là PNG", 400, (Supplier<Multipart>) () -> RestaurantRequests
                        .upload("a.pdf", "application/pdf", TestFiles.png())),
                Arguments.of("tệp rỗng", 400, (Supplier<Multipart>) () -> RestaurantRequests.upload("rong.pdf",
                        "application/pdf", TestFiles.empty())),
                Arguments.of("quá 10 MiB", 413, (Supplier<Multipart>) () -> new Multipart().filePadded("file",
                        "lon.pdf", "application/pdf", TestFiles.PDF_HEADER, 10 * TestFiles.MIB + 1)));
    }

    @ParameterizedTest(name = "quán APPROVED, tệp {0} → {1} và giấy hiện hành không đổi")
    @MethodSource("invalidUploads")
    void anInvalidFileIsRejectedAndTheCurrentDocumentIsUntouched(String label, int status, Supplier<Multipart> form) {
        long id = approved(OperatingStatus.OPEN).restaurant().getId();
        Snapshot before = snapshot();

        Response response = upload(owner(), LICENSE, form.get());

        assertError(response, status, status == 413 ? "PAYLOAD_TOO_LARGE" : "VALIDATION_ERROR", "file");
        assertUnchanged(before);
        assertThat(statusesOf(id, LICENSE)).containsExactly("APPROVED");
        assertStoreMatchesRows();
        assertDocumentInvariant(id);
    }

    @Test
    void aFileOfExactlyTenMebibytesIsAcceptedForAnApprovedRestaurant() {
        long id = approved(OperatingStatus.OPEN).restaurant().getId();
        Multipart form = new Multipart().filePadded("file", "lon.pdf", "application/pdf", TestFiles.PDF_HEADER,
                10 * TestFiles.MIB);

        Response response = upload(owner(), LICENSE, form);

        assertThat(response.status()).as(response.text()).isEqualTo(201);
        assertThat(response.json().get("fileSizeBytes").asLong()).isEqualTo(10485760L);
        assertThat(statusesOf(id, LICENSE)).containsExactly("APPROVED", "PENDING");
        assertStoreMatchesRows();
    }

    @Test
    void anInvalidDocTypeIs400AndChangesNothingForAnApprovedRestaurant() {
        approved(OperatingStatus.OPEN);
        Snapshot before = snapshot();

        Response response = upload(owner(), "OTHER", RestaurantRequests.upload("a.pdf", "application/pdf",
                TestFiles.pdf()));

        assertError(response, 400, "VALIDATION_ERROR", "docType");
        assertUnchanged(before);
    }

    @Test
    void anOwnerOnlyAddsDocumentsToTheirOwnRestaurant() {
        long mine = approved(OperatingStatus.OPEN).restaurant().getId();
        long theirs = fixtures().restaurant(OWNER + 1).createdAt(T0).approval(ApprovalStatus.APPROVED)
                .operating(OperatingStatus.OPEN).create().restaurant().getId();
        var mineBefore = jdbc.queryForList("SELECT * FROM restaurant_documents WHERE restaurant_id = ? ORDER BY id", mine);

        Response response = upload(Identity.merchant(OWNER + 1), LICENSE,
                RestaurantRequests.upload("a.pdf", "application/pdf", TestFiles.pdf()));

        assertThat(response.status()).as(response.text()).isEqualTo(201);
        assertThat(statusesOf(theirs, LICENSE)).containsExactly("APPROVED", "PENDING");
        assertThat(jdbc.queryForList("SELECT * FROM restaurant_documents WHERE restaurant_id = ? ORDER BY id", mine))
                .as("giấy của chủ quán khác không đổi").isEqualTo(mineBefore);
        assertStoreMatchesRows();
    }
}
