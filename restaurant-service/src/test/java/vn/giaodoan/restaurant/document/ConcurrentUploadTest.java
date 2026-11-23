package vn.giaodoan.restaurant.document;

import static org.assertj.core.api.Assertions.assertThat;
import static vn.giaodoan.restaurant.document.DocumentStatus.APPROVED;
import static vn.giaodoan.restaurant.document.DocumentStatus.PENDING;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.support.MerchantIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantFixtures.Created;
import vn.giaodoan.restaurant.support.RestaurantRequests;
import vn.giaodoan.restaurant.support.StoreState;
import vn.giaodoan.restaurant.support.TestFiles;

/**
 * SC-005 và FR-014b cho đường nộp giấy tờ của quán {@code APPROVED}: hai yêu cầu đồng thời (hai lần nộp, hoặc nộp cùng lúc
 * Admin duyệt giấy) luôn cho kết quả hợp lệ theo thứ tự khóa, bất biến giấy luôn đúng, không tệp mồ côi, không {@code .part}.
 *
 * <p>Phủ: FR-014b (mỗi loại giấy tối đa một {@code APPROVED} và tối đa một {@code PENDING}/{@code REJECTED}, kể cả khi hai yêu
 * cầu đến cùng lúc), FR-026, FR-027, FR-031, FR-010 (không tệp mồ côi), FR-037 (không sự kiện); SC-005, SC-009. PostgreSQL
 * thật, Tomcat thật, hai luồng ({@code ExecutorService}) xuất phát cùng lúc ({@code CountDownLatch}) như
 * {@code ConcurrentReviewTest}; mỗi kịch bản lặp {@value #ROUNDS} vòng, mỗi vòng một quán mới. Sau mỗi vòng kiểm lại bất biến
 * giấy, số tệp trong kho bằng số dòng giấy, mọi tệp đều có bản ghi và không còn {@code .part}.
 *
 * <p>VÌ SAO CÁC KỊCH BẢN SẼ ĐỎ NẾU ĐƯỜNG NỘP GIẤY KHÔNG KHÓA DÒNG QUÁN: V1 không có chỉ mục duy nhất trên
 * {@code restaurant_documents}, và PostgreSQL chạy ở mức cô lập READ COMMITTED, nên bất biến FR-014b chỉ được giữ nhờ khóa
 * dòng {@code restaurants} ({@code SELECT ... FOR UPDATE}) ở đầu mỗi thao tác ghi. Mức độ bằng chứng của từng kịch bản khác
 * nhau:
 *
 * <p>(1) ĐÃ chứng minh bằng đột biến. Đổi {@code findByOwnerIdForUpdate} thành {@code findByOwnerId} trong
 * {@code DocumentUploadWriter} (chỉ bỏ việc khóa) làm kịch bản này đỏ ngay ở vòng 1 với "đúng một giấy PENDING, expected 1
 * but was 2". Không khóa thì cả hai lần nộp cùng đọc "chưa có giấy mở" (chỉ có giấy {@code APPROVED}) và cùng chèn một dòng
 * {@code PENDING}: sau vòng đó có HAI dòng {@code PENDING} cùng loại, và khẳng định "đúng một {@code PENDING}, một
 * {@code SUPERSEDED}" (cùng {@code assertDocumentInvariant}) thất bại.
 *
 * <p>(2) CHƯA bị đột biến đó bắt trong 20 vòng, vì cửa sổ cạnh tranh hẹp: việc nộp phải đọc trạng thái giấy trước khi Admin
 * commit rồi mới ghi sau đó. Kịch bản này kiểm đúng hai kết quả hợp lệ ({@code 200}: giấy chờ cũ {@code APPROVED} và giấy
 * {@code APPROVED} cũ {@code SUPERSEDED}; {@code 409 ALREADY_PROCESSED}: giấy chờ cũ {@code SUPERSEDED} và giấy
 * {@code APPROVED} cũ nguyên) và không chấp nhận kết quả thứ ba. Việc hai đường dùng chung một khóa được bảo đảm bởi kịch
 * bản (1) cộng với việc Admin cũng khóa cùng dòng quán ({@code findByIdForUpdate} trong {@code AdminReviewService}), chứ
 * không phải bởi riêng kịch bản này.
 *
 * <p>(3) KHÔNG phải phép thử khóa. Kịch bản này chỉ kiểm việc thay giấy không gộp nhầm hai loại: hai lần nộp khác loại đồng
 * thời đều thành công, mỗi loại đúng một {@code PENDING} và giấy {@code APPROVED} của mỗi loại còn nguyên.
 *
 * <p>Kỳ vọng lấy từ spec.md (FR-014b, FR-027, FR-031, SC-005), data-model.md mục 4 và 6 (khóa dòng, thứ tự khóa: quán trước, giấy
 * sau; người đến sau đọc dữ liệu đã commit) và contracts/restaurant-api.md mục 6 và 13 ({@code 409 ALREADY_PROCESSED} cho Admin
 * khi giấy không còn {@code PENDING}). Nhánh quán {@code APPROVED} của đường nộp giấy do T078 bảo đảm. Viết trước mã
 * (test-first): ở lần chạy đầu cả ba kịch bản đỏ vì quán {@code APPROVED} nhận {@code 409 RESTAURANT_STATE_INVALID}; xanh sau
 * T078.
 */
class ConcurrentUploadTest extends MerchantIntegrationTest {

    private static final int ROUNDS = 20;
    private static final String LICENSE = "BUSINESS_LICENSE";
    private static final String CERTIFICATE = "FOOD_SAFETY_CERTIFICATE";

    private ExecutorService pool;

    @BeforeEach
    void startPool() {
        pool = Executors.newFixedThreadPool(2);
    }

    @AfterEach
    void stopPool() {
        pool.shutdownNow();
    }

    /** Chạy hai yêu cầu xuất phát cùng lúc và trả hai phản hồi theo thứ tự đã truyền. */
    private List<Response> race(Supplier<Response> first, Supplier<Response> second) throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        Callable<Response> a = () -> {
            ready.countDown();
            assertThat(go.await(10, TimeUnit.SECONDS)).isTrue();
            return first.get();
        };
        Callable<Response> b = () -> {
            ready.countDown();
            assertThat(go.await(10, TimeUnit.SECONDS)).isTrue();
            return second.get();
        };
        Future<Response> fa = pool.submit(a);
        Future<Response> fb = pool.submit(b);
        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
        go.countDown();
        return List.of(fa.get(60, TimeUnit.SECONDS), fb.get(60, TimeUnit.SECONDS));
    }

    private Response uploadAs(Identity who, String docType, String fileName) {
        return upload(who, docType, RestaurantRequests.upload(fileName, "application/pdf", TestFiles.pdf()));
    }

    private Created approvedRestaurant(long owner) {
        return fixtures().restaurant(owner).createdAt(T0).approval(ApprovalStatus.APPROVED)
                .operating(OperatingStatus.OPEN).create();
    }

    /** Số tệp trong kho bằng số dòng giấy, mọi tệp đều có bản ghi, không còn {@code .part}; không sự kiện. */
    private void assertStoreConsistent(int round) {
        long rows = jdbc.queryForObject("SELECT COUNT(*) FROM restaurant_documents", Long.class);
        assertThat(StoreState.filesIn(documentsDir())).as("vòng %d: số tệp bằng số dòng giấy", round).hasSize((int) rows);
        assertStoreMatchesRows();
        assertThat(outboxCount()).as("vòng %d: không sự kiện", round).isZero();
    }

    private long count(long restaurantId, String docType, String status) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM restaurant_documents WHERE restaurant_id = ? AND doc_type = ? AND status = ?",
                Long.class, restaurantId, docType, status);
    }

    // ===== (1) hai lần nộp cùng loại, cùng quán, cùng lúc =====

    @Test
    void twoConcurrentUploadsOfTheSameTypeLeaveExactlyOnePendingAndSupersedeTheOther() throws Exception {
        for (int round = 1; round <= ROUNDS; round++) {
            long owner = 40_000 + round;
            Identity who = Identity.merchant(owner);
            Created created = approvedRestaurant(owner);
            long id = created.restaurant().getId();
            long approvedId = created.document(DocumentType.BUSINESS_LICENSE, APPROVED).getId();

            List<Response> responses = race(() -> uploadAs(who, LICENSE, "lan-a.pdf"),
                    () -> uploadAs(who, LICENSE, "lan-b.pdf"));

            assertThat(responses.stream().map(Response::status).toList())
                    .as("vòng %d: cả hai nộp đều thành công (lần sau thay lần trước): %s", round,
                            responses.stream().map(Response::text).toList())
                    .containsExactly(201, 201);
            Set<Long> newIds = new HashSet<>();
            responses.forEach(response -> newIds.add(response.json().get("id").asLong()));
            assertThat(newIds).as("vòng %d: hai giấy mới khác nhau", round).hasSize(2);

            assertThat(count(id, LICENSE, "PENDING")).as("vòng %d: đúng một giấy PENDING", round).isEqualTo(1L);
            assertThat(count(id, LICENSE, "SUPERSEDED")).as("vòng %d: giấy còn lại SUPERSEDED", round).isEqualTo(1L);
            assertThat(count(id, LICENSE, "APPROVED")).as("vòng %d: giấy APPROVED còn nguyên", round).isEqualTo(1L);
            assertThat(count(id, LICENSE, "REJECTED")).isZero();
            assertThat(documentRow(approvedId).get("status")).isEqualTo("APPROVED");
            long pendingId = jdbc.queryForObject(
                    "SELECT id FROM restaurant_documents WHERE restaurant_id = ? AND doc_type = ? AND status = 'PENDING'",
                    Long.class, id, LICENSE);
            assertThat(newIds).as("vòng %d: giấy PENDING là một trong hai giấy vừa nộp", round).contains(pendingId);
            assertThat(statusesOf(id, CERTIFICATE)).as("giấy loại kia không đổi").containsExactly("APPROVED");
            assertThat(restaurantRow(id).get("approval_status")).isEqualTo("APPROVED");
            assertThat(restaurantRow(id).get("operating_status")).isEqualTo("OPEN");
            assertDocumentInvariant(id);
            assertStoreConsistent(round);
        }
        // mọi tệp của giấy SUPERSEDED còn trong kho: mỗi vòng 2 tệp có sẵn + 2 tệp mới
        assertThat(StoreState.filesIn(documentsDir())).hasSize(4 * ROUNDS);
    }

    // ===== (2) nộp giấy đồng thời với Admin duyệt đúng giấy PENDING hiện có =====

    @Test
    void anUploadRacingWithTheAdminApprovingTheCurrentPendingDocumentGivesOneOfTwoValidOutcomes() throws Exception {
        int adminFirst = 0;
        int uploadFirst = 0;
        for (int round = 1; round <= ROUNDS; round++) {
            long owner = 50_000 + round;
            Identity who = Identity.merchant(owner);
            Created created = fixtures().restaurant(owner).createdAt(T0).approval(ApprovalStatus.APPROVED)
                    .operating(OperatingStatus.OPEN).license(APPROVED, PENDING).safetyCertificate(APPROVED).create();
            long id = created.restaurant().getId();
            long oldApproved = created.document(DocumentType.BUSINESS_LICENSE, APPROVED).getId();
            long oldPending = created.document(DocumentType.BUSINESS_LICENSE, PENDING).getId();

            List<Response> responses = race(() -> uploadAs(who, LICENSE, "giay-moi.pdf"),
                    () -> approveDocument(id, oldPending, Identity.admin(ADMIN_ID)));
            Response upload = responses.get(0);
            Response approve = responses.get(1);

            assertThat(upload.status()).as("vòng %d: nộp luôn thành công: %s", round, upload.text()).isEqualTo(201);
            long newId = upload.json().get("id").asLong();
            assertThat(documentRow(newId).get("status")).as("vòng %d: giấy mới luôn là giấy chờ xem", round)
                    .isEqualTo("PENDING");
            if (approve.status() == 200) {
                // (a) Admin duyệt trước: giấy chờ cũ thành APPROVED, giấy APPROVED cũ SUPERSEDED, rồi giấy mới nộp thành PENDING
                adminFirst++;
                assertThat(documentRow(oldPending).get("status")).as("vòng %d (a)", round).isEqualTo("APPROVED");
                assertThat(documentRow(oldApproved).get("status")).as("vòng %d (a)", round).isEqualTo("SUPERSEDED");
            } else {
                // (b) nộp trước: giấy chờ cũ bị thay, giấy APPROVED cũ giữ nguyên, Admin nhận ALREADY_PROCESSED
                uploadFirst++;
                assertThat(approve.status()).as("vòng %d: %s", round, approve.text()).isEqualTo(409);
                assertThat(approve.json().get("code").asString()).as("vòng %d", round).isEqualTo("ALREADY_PROCESSED");
                assertThat(documentRow(oldPending).get("status")).as("vòng %d (b)", round).isEqualTo("SUPERSEDED");
                assertThat(documentRow(oldApproved).get("status")).as("vòng %d (b)", round).isEqualTo("APPROVED");
            }
            assertThat(count(id, LICENSE, "PENDING")).as("vòng %d: đúng một giấy PENDING (giấy mới)", round)
                    .isEqualTo(1L);
            assertThat(count(id, LICENSE, "APPROVED")).as("vòng %d: đúng một giấy APPROVED", round).isEqualTo(1L);
            assertThat(count(id, LICENSE, "REJECTED")).isZero();
            assertThat(statusesOf(id, CERTIFICATE)).containsExactly("APPROVED");
            assertThat(restaurantRow(id).get("approval_status")).isEqualTo("APPROVED");
            assertDocumentInvariant(id);
            assertStoreConsistent(round);
        }
        // hai thứ tự đều hợp lệ; tổng đúng bằng số vòng (không có kết quả thứ ba nào ở trên được tính)
        assertThat(adminFirst + uploadFirst).isEqualTo(ROUNDS);
    }

    // ===== (3) hai yêu cầu nộp khác loại cùng lúc =====

    @Test
    void twoConcurrentUploadsOfDifferentTypesDoNotAffectEachOther() throws Exception {
        for (int round = 1; round <= ROUNDS; round++) {
            long owner = 60_000 + round;
            Identity who = Identity.merchant(owner);
            Created created = approvedRestaurant(owner);
            long id = created.restaurant().getId();
            long approvedLicense = created.document(DocumentType.BUSINESS_LICENSE, APPROVED).getId();
            long approvedCertificate = created.document(DocumentType.FOOD_SAFETY_CERTIFICATE, APPROVED).getId();

            List<Response> responses = race(() -> uploadAs(who, LICENSE, "gpkd.pdf"),
                    () -> uploadAs(who, CERTIFICATE, "attp.pdf"));

            assertThat(responses.stream().map(Response::status).toList())
                    .as("vòng %d: %s", round, responses.stream().map(Response::text).toList()).containsExactly(201, 201);
            assertThat(responses.get(0).json().get("docType").asString()).isEqualTo(LICENSE);
            assertThat(responses.get(1).json().get("docType").asString()).isEqualTo(CERTIFICATE);
            assertThat(statusesOf(id, LICENSE)).as("vòng %d", round).containsExactly("APPROVED", "PENDING");
            assertThat(statusesOf(id, CERTIFICATE)).as("vòng %d", round).containsExactly("APPROVED", "PENDING");
            assertThat(documentRow(approvedLicense).get("status")).isEqualTo("APPROVED");
            assertThat(documentRow(approvedCertificate).get("status")).isEqualTo("APPROVED");
            assertDocumentInvariant(id);
            assertStoreConsistent(round);
        }
        assertThat(StoreState.filesIn(documentsDir())).hasSize(4 * ROUNDS);
    }
}
