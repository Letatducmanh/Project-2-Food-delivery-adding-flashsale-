package vn.giaodoan.restaurant.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static vn.giaodoan.restaurant.document.DocumentStatus.APPROVED;
import static vn.giaodoan.restaurant.document.DocumentStatus.PENDING;
import static vn.giaodoan.restaurant.document.DocumentStatus.REJECTED;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mockito;
import org.mockito.invocation.InvocationOnMock;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.storage.DocumentStorage;
import vn.giaodoan.restaurant.support.MerchantIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantFixtures.Created;
import vn.giaodoan.restaurant.support.RestaurantRequests;
import vn.giaodoan.restaurant.support.StoreState;
import vn.giaodoan.restaurant.support.TableDump;
import vn.giaodoan.restaurant.support.TestFiles;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;

/**
 * US3, SC-003 cho đường nộp giấy tờ ({@code POST /restaurants/me/documents/{docType}}), D2: nộp giấy thay thế trọn vẹn hoặc
 * không gì cả. Lỗi giữa chừng không để lại tệp mới nào (kể cả {@code .part}), không thêm dòng giấy, không đổi giấy cũ sang
 * {@code SUPERSEDED}, không sự kiện, và việc dọn tệp chỉ xóa tệp của lần nộp vừa lỗi, không xóa tệp của giấy cũ. Ca tương tự
 * cho quán {@code APPROVED} nằm ở mục (e) bên dưới (T075; nhánh nộp giấy của quán {@code APPROVED} do T078 bảo đảm).
 *
 * <p>Phủ: SC-003, FR-017 (giấy cũ chỉ thành "đã được thay" khi giấy mới được ghi trọn), FR-014b (bất biến giấy luôn đúng sau
 * lỗi), FR-010 (không tệp mồ côi), FR-037 (không sự kiện), FR-004 (tinh thần "trọn vẹn hoặc không gì cả" như nộp hồ sơ).
 * PostgreSQL thật và Tomcat thật. Lỗi được chèn đúng chỗ bằng {@code @MockitoSpyBean} bọc repository hoặc
 * {@code DocumentStorage} thật (phần còn lại chạy thật), hoặc bằng trigger tạm trong PostgreSQL để lỗi đến từ chính cơ sở dữ
 * liệu, không phụ thuộc mã gọi {@code save} hay {@code saveAll} hay cập nhật theo đối tượng; trigger luôn được gỡ trong
 * {@code finally}. Quán {@code REJECTED} từ {@code RestaurantFixtures}, giấy hiện hành {@code REJECTED} hoặc {@code PENDING}
 * với tệp cũ thật trong kho. Kỳ vọng lấy từ spec.md (SC-003, FR-017), data-model.md mục 4 và 8 và
 * contracts/restaurant-api.md mục 6 (lỗi ghi tệp hoặc DB là 500 {@code INTERNAL_ERROR}).
 */
class UploadAtomicityTest extends MerchantIntegrationTest {

    private static final String SIMULATED = "mô phỏng: mất kết nối cơ sở dữ liệu";
    private static final String DOC_TYPE = "BUSINESS_LICENSE";

    @MockitoSpyBean
    RestaurantDocumentRepository documentRepository;

    @MockitoSpyBean
    DocumentStorage storage;

    // ----- tiện ích -----

    private record Before(Map<String, List<Map<String, Object>>> tables, StoreState store,
            Map<String, byte[]> contents, long restaurantId, long oldDocumentId) {
    }

    private Created rejectedRestaurantWith(DocumentStatus licenseStatus) {
        return fixtures().restaurant(OWNER).createdAt(T0).approval(ApprovalStatus.REJECTED)
                .reviewNote("Địa chỉ không khớp giấy phép").license(licenseStatus).safetyCertificate(APPROVED).create();
    }

    private Map<String, byte[]> contents() throws IOException {
        Map<String, byte[]> contents = new TreeMap<>();
        for (String name : StoreState.filesIn(documentsDir())) {
            contents.put(name, Files.readAllBytes(documentsDir().resolve(name)));
        }
        return contents;
    }

    private Before snapshot(Created created) throws IOException {
        long oldId = created.documents().stream().filter(d -> d.getDocType() == DocumentType.BUSINESS_LICENSE).findFirst()
                .orElseThrow().getId();
        return new Before(TableDump.take(jdbc), StoreState.take(jdbc, documentsDir()), contents(),
                created.restaurant().getId(), oldId);
    }

    private Response uploadReplacement() {
        return uploadPdf(owner(), DOC_TYPE);
    }

    private void assertInternalErrorWithoutLeak(Response response) {
        assertThat(response.status()).as(response.text()).isEqualTo(500);
        assertThat(response.header("Content-Type")).startsWith("application/json");
        JsonNode body = response.json();
        assertThat(body.get("code").asString()).isEqualTo("INTERNAL_ERROR");
        assertThat(body.get("message").asString()).isNotBlank();
        assertThat(body.get("traceId").asString()).isNotBlank();
        assertThat(response.text()).doesNotContain(SIMULATED).doesNotContain("mô phỏng")
                .doesNotContain(documentsDir().toString()).doesNotContain("Exception").doesNotContain("trg_test");
    }

    /**
     * Sau lỗi: không tệp mới nào (kể cả {@code .part}), tệp cũ còn nguyên nội dung, giấy cũ vẫn ở trạng thái ban đầu (không
     * {@code SUPERSEDED}), không dòng mới, không sự kiện, mọi bảng giống hệt trước khi nộp, bất biến giấy đúng.
     */
    private void assertNothingChanged(Before before, DocumentStatus oldStatus) throws IOException {
        assertThat(StoreState.filesIn(documentsDir())).as("kho tệp: không tệp mới, không .part, không mất tệp cũ")
                .isEqualTo(before.store().files());
        assertNoPartFiles();
        Map<String, byte[]> after = contents();
        assertThat(after.keySet()).isEqualTo(before.contents().keySet());
        before.contents().forEach((name, bytes) -> assertThat(after.get(name)).as("nội dung tệp cũ %s", name)
                .isEqualTo(bytes));
        assertThat(documentRow(before.oldDocumentId()).get("status")).as("giấy cũ không thành SUPERSEDED")
                .isEqualTo(oldStatus.name());
        assertThat(statusesOf(before.restaurantId(), DOC_TYPE)).as("không có dòng giấy mới")
                .containsExactly(oldStatus.name());
        assertThat(StoreState.take(jdbc, documentsDir()).rowCounts()).isEqualTo(before.store().rowCounts());
        assertThat(outboxCount()).as("không sự kiện").isZero();
        assertThat(TableDump.take(jdbc)).as("mọi bảng giống hệt trước khi nộp").isEqualTo(before.tables());
        assertThat(restaurantRow(before.restaurantId()).get("approval_status")).isEqualTo("REJECTED");
        assertDocumentInvariant(before.restaurantId());
        assertStoreMatchesRows();
    }

    /** Gỡ lỗi chèn rồi nộp lại được: chứng tỏ không còn trạng thái nửa vời nào chặn. */
    private void assertUploadWorksAfterwards(Before before) {
        Mockito.reset(documentRepository, storage);

        Response retry = uploadReplacement();

        assertThat(retry.status()).as(retry.text()).isEqualTo(201);
        assertThat(statusesOf(before.restaurantId(), DOC_TYPE)).hasSize(2).endsWith("PENDING").startsWith("SUPERSEDED");
        assertThat(StoreState.filesIn(documentsDir())).hasSize(before.store().files().size() + 1)
                .containsAll(before.store().files());
        assertStoreMatchesRows();
        assertDocumentInvariant(before.restaurantId());
    }

    private Object failDatabase(InvocationOnMock invocation) {
        throw new DataAccessResourceFailureException(SIMULATED);
    }

    // ===== (a) ghi dòng giấy mới thất bại sau khi tệp mới đã ghi =====

    @ParameterizedTest(name = "giấy hiện hành {0}: save ném lỗi sau khi tệp mới đã ghi")
    @EnumSource(value = DocumentStatus.class, names = { "REJECTED", "PENDING" })
    void aRepositorySaveFailureAfterTheNewFileWasWrittenLeavesNothingBehind(DocumentStatus oldStatus) throws Exception {
        Before before = snapshot(rejectedRestaurantWith(oldStatus));
        doAnswer(this::failDatabase).when(documentRepository).save(any(RestaurantDocument.class));
        doAnswer(this::failDatabase).when(documentRepository).saveAndFlush(any(RestaurantDocument.class));
        doAnswer(this::failDatabase).when(documentRepository).saveAll(any());
        doAnswer(this::failDatabase).when(documentRepository).saveAllAndFlush(any());

        Response response = uploadReplacement();

        assertInternalErrorWithoutLeak(response);
        verify(storage, atLeastOnce()).store(any(), any());
        assertNothingChanged(before, oldStatus);
        assertUploadWorksAfterwards(before);
    }

    // ===== (a2) lỗi chèn dòng giấy mới do chính PostgreSQL =====

    private static final String INSERT_TRIGGER = "trg_test_fail_new_pending_document";
    private static final String INSERT_FUNCTION = "test_fail_new_pending_document";
    private static final String UPDATE_TRIGGER = "trg_test_fail_supersede_document";
    private static final String UPDATE_FUNCTION = "test_fail_supersede_document";

    private void createTrigger(String trigger, String function, String timingEvent, String condition) {
        jdbc.execute("CREATE OR REPLACE FUNCTION " + function + "() RETURNS trigger AS $$ BEGIN IF " + condition
                + " THEN RAISE EXCEPTION 'mô phỏng: lỗi của cơ sở dữ liệu'; END IF; RETURN NEW; END; $$ LANGUAGE plpgsql");
        jdbc.execute("CREATE TRIGGER " + trigger + " " + timingEvent
                + " ON restaurant_documents FOR EACH ROW EXECUTE FUNCTION " + function + "()");
    }

    private void dropTrigger(String trigger, String function) {
        jdbc.execute("DROP TRIGGER IF EXISTS " + trigger + " ON restaurant_documents");
        jdbc.execute("DROP FUNCTION IF EXISTS " + function + "()");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM pg_trigger WHERE tgname = ?", Long.class, trigger))
                .as("trigger tạm đã được gỡ").isZero();
    }

    @ParameterizedTest(name = "giấy hiện hành {0}: PostgreSQL từ chối chèn dòng giấy mới")
    @EnumSource(value = DocumentStatus.class, names = { "REJECTED", "PENDING" })
    void aDatabaseFailureInsertingTheNewDocumentRowLeavesNothingBehind(DocumentStatus oldStatus) throws Exception {
        Before before = snapshot(rejectedRestaurantWith(oldStatus));
        createTrigger(INSERT_TRIGGER, INSERT_FUNCTION, "BEFORE INSERT", "NEW.status = 'PENDING'");
        try {
            Response response = uploadReplacement();

            assertInternalErrorWithoutLeak(response);
            verify(storage, atLeastOnce()).store(any(), any());
            assertNothingChanged(before, oldStatus);
        } finally {
            dropTrigger(INSERT_TRIGGER, INSERT_FUNCTION);
        }
        assertUploadWorksAfterwards(before);
    }

    // ===== (b) lỗi khi đổi giấy cũ sang SUPERSEDED =====

    @ParameterizedTest(name = "giấy hiện hành {0}: PostgreSQL từ chối đổi giấy cũ sang SUPERSEDED")
    @EnumSource(value = DocumentStatus.class, names = { "REJECTED", "PENDING" })
    void aFailureSupersedingTheOldDocumentLeavesTheOldDocumentAndTheStoreUntouched(DocumentStatus oldStatus)
            throws Exception {
        Before before = snapshot(rejectedRestaurantWith(oldStatus));
        createTrigger(UPDATE_TRIGGER, UPDATE_FUNCTION, "BEFORE UPDATE",
                "NEW.status = 'SUPERSEDED' AND OLD.status <> 'SUPERSEDED'");
        try {
            Response response = uploadReplacement();

            assertInternalErrorWithoutLeak(response);
            verify(storage, atLeastOnce()).store(any(), any());
            assertNothingChanged(before, oldStatus);
        } finally {
            dropTrigger(UPDATE_TRIGGER, UPDATE_FUNCTION);
        }
        assertUploadWorksAfterwards(before);
    }

    // ===== (c) ghi tệp mới thất bại =====

    @Test
    void aFailureWritingTheNewFileLeavesTheDocumentsAndTheOldFileUntouched() throws Exception {
        Before before = snapshot(rejectedRestaurantWith(REJECTED));
        doAnswer(invocation -> {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR,
                    "Đã xảy ra lỗi, vui lòng thử lại sau");
        }).when(storage).store(any(), any());

        Response response = uploadReplacement();

        assertInternalErrorWithoutLeak(response);
        verify(storage, atLeastOnce()).store(any(), any());
        assertNothingChanged(before, REJECTED);
        assertUploadWorksAfterwards(before);
    }

    // ===== (e) quán APPROVED nộp giấy mới (T075; nhánh nộp giấy của quán APPROVED do T078 bảo đảm) =====

    private Created approvedRestaurantWith(DocumentStatus... licenseStatuses) {
        return fixtures().restaurant(OWNER).createdAt(T0).approval(ApprovalStatus.APPROVED)
                .operating(OperatingStatus.OPEN).license(licenseStatuses).safetyCertificate(APPROVED).create();
    }

    /**
     * Sau lỗi ở quán {@code APPROVED}: không tệp mới nào (kể cả {@code .part}), tệp cũ còn nguyên nội dung, giấy
     * {@code APPROVED} cũ và giấy {@code PENDING}/{@code REJECTED} cũ giữ nguyên trạng thái, không dòng mới, không sự kiện,
     * mọi bảng giống hệt trước khi nộp (kể cả {@code restaurants}: quán vẫn {@code APPROVED} và {@code OPEN}).
     */
    private void assertApprovedNothingChanged(Before before, List<String> licenseStatusesBefore) throws IOException {
        assertThat(StoreState.filesIn(documentsDir())).as("kho tệp: không tệp mới, không .part, không mất tệp cũ")
                .isEqualTo(before.store().files());
        assertNoPartFiles();
        Map<String, byte[]> after = contents();
        assertThat(after.keySet()).isEqualTo(before.contents().keySet());
        before.contents().forEach((name, bytes) -> assertThat(after.get(name)).as("nội dung tệp cũ %s", name)
                .isEqualTo(bytes));
        assertThat(statusesOf(before.restaurantId(), DOC_TYPE)).as("giấy cũ giữ nguyên trạng thái, không dòng mới")
                .isEqualTo(licenseStatusesBefore);
        assertThat(StoreState.take(jdbc, documentsDir()).rowCounts()).isEqualTo(before.store().rowCounts());
        assertThat(outboxCount()).as("không sự kiện").isZero();
        assertThat(TableDump.take(jdbc)).as("mọi bảng giống hệt trước khi nộp").isEqualTo(before.tables());
        assertThat(restaurantRow(before.restaurantId()).get("approval_status")).isEqualTo("APPROVED");
        assertThat(restaurantRow(before.restaurantId()).get("operating_status")).isEqualTo("OPEN");
        assertDocumentInvariant(before.restaurantId());
        assertStoreMatchesRows();
    }

    /** Gỡ lỗi chèn rồi nộp lại được; mọi giấy cũ cùng loại ở trạng thái mở thành {@code SUPERSEDED}, {@code APPROVED} còn nguyên. */
    private void assertApprovedUploadWorksAfterwards(Before before, List<String> licenseStatusesAfterRetry) {
        Mockito.reset(documentRepository, storage);

        Response retry = uploadReplacement();

        assertThat(retry.status()).as(retry.text()).isEqualTo(201);
        assertThat(statusesOf(before.restaurantId(), DOC_TYPE)).isEqualTo(licenseStatusesAfterRetry);
        assertThat(StoreState.filesIn(documentsDir())).hasSize(before.store().files().size() + 1)
                .containsAll(before.store().files());
        assertThat(restaurantRow(before.restaurantId()).get("approval_status")).isEqualTo("APPROVED");
        assertThat(restaurantRow(before.restaurantId()).get("operating_status")).isEqualTo("OPEN");
        assertStoreMatchesRows();
        assertDocumentInvariant(before.restaurantId());
    }

    static Stream<Arguments> approvedRestaurantDocuments() {
        return Stream.of(
                Arguments.of("chỉ có giấy APPROVED", new DocumentStatus[] { APPROVED }, List.of("APPROVED"),
                        List.of("APPROVED", "PENDING")),
                Arguments.of("APPROVED và một giấy PENDING cũ", new DocumentStatus[] { APPROVED, PENDING },
                        List.of("APPROVED", "PENDING"), List.of("APPROVED", "SUPERSEDED", "PENDING")),
                Arguments.of("APPROVED và một giấy REJECTED cũ", new DocumentStatus[] { APPROVED, REJECTED },
                        List.of("APPROVED", "REJECTED"), List.of("APPROVED", "SUPERSEDED", "PENDING")));
    }

    @ParameterizedTest(name = "quán APPROVED, {0}: save ném lỗi sau khi tệp mới đã ghi")
    @MethodSource("approvedRestaurantDocuments")
    void aRepositorySaveFailureWhileAnApprovedRestaurantUploadsLeavesNothingBehind(String label,
            DocumentStatus[] license, List<String> before, List<String> afterRetry) throws Exception {
        Before snapshot = snapshot(approvedRestaurantWith(license));
        doAnswer(this::failDatabase).when(documentRepository).save(any(RestaurantDocument.class));
        doAnswer(this::failDatabase).when(documentRepository).saveAndFlush(any(RestaurantDocument.class));
        doAnswer(this::failDatabase).when(documentRepository).saveAll(any());
        doAnswer(this::failDatabase).when(documentRepository).saveAllAndFlush(any());

        Response response = uploadReplacement();

        assertInternalErrorWithoutLeak(response);
        verify(storage, atLeastOnce()).store(any(), any());
        assertApprovedNothingChanged(snapshot, before);
        assertApprovedUploadWorksAfterwards(snapshot, afterRetry);
    }

    /** Lỗi do chính PostgreSQL khi đổi giấy {@code PENDING} cũ sang {@code SUPERSEDED}: giấy mới đã chèn (nếu có) cũng bị hoàn tác. */
    @Test
    void aFailureSupersedingThePendingDocumentOfAnApprovedRestaurantLeavesEverythingUntouched() throws Exception {
        Before snapshot = snapshot(approvedRestaurantWith(APPROVED, PENDING));
        createTrigger(UPDATE_TRIGGER, UPDATE_FUNCTION, "BEFORE UPDATE",
                "NEW.status = 'SUPERSEDED' AND OLD.status <> 'SUPERSEDED'");
        try {
            Response response = uploadReplacement();

            assertInternalErrorWithoutLeak(response);
            verify(storage, atLeastOnce()).store(any(), any());
            assertApprovedNothingChanged(snapshot, List.of("APPROVED", "PENDING"));
        } finally {
            dropTrigger(UPDATE_TRIGGER, UPDATE_FUNCTION);
        }
        assertApprovedUploadWorksAfterwards(snapshot, List.of("APPROVED", "SUPERSEDED", "PENDING"));
    }

    // ===== (d) kiểm tra xong trước khi ghi tệp: lỗi dữ liệu không đụng tới kho =====

    @Test
    void aFileOfTheWrongTypeNeverReachesTheStorage() throws Exception {
        Before before = snapshot(rejectedRestaurantWith(REJECTED));

        Response response = upload(owner(), DOC_TYPE, RestaurantRequests.upload("gia.pdf",
                "application/pdf", TestFiles.textPretendingToBePdf()));

        assertThat(response.status()).as(response.text()).isEqualTo(400);
        assertThat(response.json().get("code").asString()).isEqualTo("VALIDATION_ERROR");
        Mockito.verify(storage, Mockito.never()).store(any(), any());
        assertNothingChanged(before, REJECTED);
    }

    @Test
    void aLockedRestaurantNeverLeavesAFileBehind() throws Exception {
        Created created = fixtures().restaurant(OWNER).createdAt(T0).license(PENDING).safetyCertificate(PENDING).create();
        Before before = snapshot(created);

        Response response = uploadReplacement();

        assertError(response, 409, "RESTAURANT_LOCKED");
        assertThat(StoreState.filesIn(documentsDir())).as("không tệp mới, không .part").isEqualTo(before.store().files());
        assertThat(TableDump.take(jdbc)).isEqualTo(before.tables());
        assertThat(outboxCount()).isZero();
        assertStoreMatchesRows();
    }
}
