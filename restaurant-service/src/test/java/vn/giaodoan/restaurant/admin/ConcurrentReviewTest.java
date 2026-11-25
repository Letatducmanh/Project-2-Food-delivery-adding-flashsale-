package vn.giaodoan.restaurant.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static vn.giaodoan.restaurant.document.DocumentStatus.APPROVED;
import static vn.giaodoan.restaurant.document.DocumentStatus.PENDING;

import java.time.Instant;
import java.util.List;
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
import vn.giaodoan.restaurant.document.DocumentType;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.support.AdminIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantFixtures.Created;

/**
 * SC-005 và FR-036: hai Admin xử lý đồng thời cùng một hồ sơ hoặc cùng một giấy tờ cho đúng một kết quả thành công và một
 * thông báo "đã được xử lý", không có sự kiện trùng, và bất biến giấy (FR-014b) luôn đúng.
 *
 * <p>Phủ: FR-014b, FR-030, FR-031, FR-033, FR-034, FR-036, FR-037, FR-038; SC-004, SC-005; acceptance scenario 8 của US2.
 * PostgreSQL thật, Tomcat thật, hai luồng ({@code ExecutorService}) xuất phát cùng lúc ({@code CountDownLatch}); mỗi kịch bản lặp
 * {@value #ROUNDS} vòng để bắt chạy đua, và sau mỗi vòng kiểm lại bất biến giấy và số sự kiện. Kỳ vọng lấy từ spec.md
 * (FR-036, SC-005) và contracts/restaurant-api.md mục 12 đến 16 ({@code 409 ALREADY_PROCESSED} cho bên thua).
 *
 * <p>Vai trò của khóa dòng quán và mức bằng chứng. Mọi thao tác ghi của Admin khóa dòng {@code restaurants}
 * ({@code SELECT ... FOR UPDATE} trong {@code AdminReviewService.lockRestaurant}) trước khi đọc giấy và kiểm trạng thái. Đã
 * kiểm bằng đột biến: đổi {@code findByIdForUpdate} thành {@code findById} (chỉ bỏ việc khóa) làm 7 trong 8 kịch bản đỏ ngay
 * ở vòng 1:
 * <ul>
 *   <li>Ba kịch bản trên hồ sơ quán (hai Admin duyệt, hai Admin từ chối, một duyệt một từ chối) nhận {@code [200, 500]}
 *       thay vì {@code [200, 409]}: {@code @Version} của {@code restaurants} vẫn chặn ghi chồng, nhưng lỗi trả ra là
 *       {@code 500} do {@code ObjectOptimisticLockingFailureException}, không phải {@code 409 ALREADY_PROCESSED}.</li>
 *   <li>Bốn kịch bản trên giấy tờ (hai Admin duyệt cùng một giấy, hai Admin từ chối cùng một giấy, một duyệt một từ chối,
 *       hai Admin duyệt giấy mới của quán đã duyệt) nhận {@code [200, 200]} thay vì {@code [200, 409]}: bảng
 *       {@code restaurant_documents} không có cột {@code version} nên khóa dòng quán là lớp bảo vệ duy nhất.</li>
 * </ul>
 * Kịch bản {@code approvingADocumentWhileTheRestaurantIsBeingApprovedNeverLeavesAnInconsistentState} KHÔNG bị đột biến đó
 * bắt trong 20 vòng: nó không phải phép thử khóa mà kiểm bất biến sau mọi thứ tự xen kẽ hợp lệ (duyệt giấy xong rồi duyệt
 * hồ sơ thì hồ sơ {@code APPROVED} kèm đúng một sự kiện; duyệt hồ sơ trước thì {@code 409 DOCUMENTS_NOT_APPROVED}, hồ sơ vẫn
 * {@code PENDING} và không có sự kiện; giấy luôn {@code APPROVED} và bất biến giấy luôn đúng).
 */
class ConcurrentReviewTest extends AdminIntegrationTest {

    private static final int ROUNDS = 20;
    private static final Instant T0 = Instant.parse("2026-11-21T09:00:00Z");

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

    /** Đúng một 200 và một 409 ALREADY_PROCESSED; trả phản hồi thắng. */
    private Response assertExactlyOneWinner(List<Response> responses, int round) {
        List<Integer> statuses = responses.stream().map(Response::status).sorted().toList();
        assertThat(statuses).as("vòng %d: %s", round, responses.stream().map(Response::text).toList())
                .containsExactly(200, 409);
        Response loser = responses.stream().filter(r -> r.status() == 409).findFirst().orElseThrow();
        assertThat(loser.json().get("code").asString()).as("vòng %d", round).isEqualTo("ALREADY_PROCESSED");
        return responses.stream().filter(r -> r.status() == 200).findFirst().orElseThrow();
    }

    private String restaurantStatus(long id) {
        return jdbc.queryForObject("SELECT approval_status FROM restaurants WHERE id = ?", String.class, id);
    }

    private List<String> eventTypes() {
        return jdbc.queryForList("SELECT event_type FROM outbox_events ORDER BY created_at, id", String.class);
    }

    private Created readyToApprove(long owner) {
        return fixtures().restaurant(owner).createdAt(T0).license(APPROVED).safetyCertificate(APPROVED).create();
    }

    // ----- hai Admin cùng xử lý một hồ sơ -----

    @Test
    void twoAdminsApprovingTheSameRestaurantGiveOneWinnerAndOneEvent() throws Exception {
        for (int round = 1; round <= ROUNDS; round++) {
            long id = readyToApprove(10_000 + round).restaurant().getId();

            Response winner = assertExactlyOneWinner(
                    race(() -> approveRestaurant(id, Identity.admin(101)), () -> approveRestaurant(id, Identity.admin(102))),
                    round);

            assertThat(winner.json().get("approvalStatus").asString()).isEqualTo("APPROVED");
            assertThat(restaurantStatus(id)).isEqualTo("APPROVED");
            assertThat(eventTypes()).as("vòng %d: số sự kiện cộng dồn", round).hasSize(round)
                    .containsOnly("RestaurantApproved");
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM outbox_events WHERE aggregate_id = ?", Long.class,
                    String.valueOf(id))).as("đúng một sự kiện cho quán vòng %d", round).isEqualTo(1L);
            long reviewer = jdbc.queryForObject("SELECT reviewed_by FROM restaurants WHERE id = ?", Long.class, id);
            assertThat(reviewer).as("người duyệt là người thắng").isIn(101L, 102L);
            assertThat(winner.json().get("reviewedBy").asLong()).isEqualTo(reviewer);
            assertDocumentInvariant(id);
        }
    }

    @Test
    void anApproveAndARejectRacingOnTheSameRestaurantGiveOneWinnerAndOneMatchingEvent() throws Exception {
        for (int round = 1; round <= ROUNDS; round++) {
            long id = readyToApprove(20_000 + round).restaurant().getId();

            List<Response> responses = race(() -> approveRestaurant(id, Identity.admin(101)),
                    () -> rejectRestaurant(id, reasonJson("Không đạt"), Identity.admin(102)));
            Response winner = assertExactlyOneWinner(responses, round);

            boolean approveWon = responses.get(0).status() == 200;
            String expectedState = approveWon ? "APPROVED" : "REJECTED";
            assertThat(winner.json().get("approvalStatus").asString()).as("vòng %d", round).isEqualTo(expectedState);
            assertThat(restaurantStatus(id)).as("vòng %d", round).isEqualTo(expectedState);
            List<String> types = jdbc.queryForList(
                    "SELECT event_type FROM outbox_events WHERE aggregate_id = ?", String.class, String.valueOf(id));
            assertThat(types).as("vòng %d: đúng một sự kiện, khớp bên thắng", round)
                    .containsExactly(approveWon ? "RestaurantApproved" : "RestaurantRejected");
            assertThat(outboxCount()).as("tổng sự kiện sau vòng %d", round).isEqualTo(round);
            assertDocumentInvariant(id);
        }
    }

    @Test
    void twoAdminsRejectingTheSameRestaurantGiveOneWinnerAndOneEvent() throws Exception {
        for (int round = 1; round <= ROUNDS; round++) {
            long id = readyToApprove(30_000 + round).restaurant().getId();

            Response winner = assertExactlyOneWinner(
                    race(() -> rejectRestaurant(id, reasonJson("Lý do của Admin 101"), Identity.admin(101)),
                            () -> rejectRestaurant(id, reasonJson("Lý do của Admin 102"), Identity.admin(102))),
                    round);

            assertThat(restaurantStatus(id)).isEqualTo("REJECTED");
            String note = jdbc.queryForObject("SELECT review_note FROM restaurants WHERE id = ?", String.class, id);
            assertThat(winner.json().get("reviewNote").asString()).as("lý do của người thắng").isEqualTo(note);
            String reason = jdbc.queryForObject("SELECT payload->>'reason' FROM outbox_events WHERE aggregate_id = ?",
                    String.class, String.valueOf(id));
            assertThat(reason).as("sự kiện mang lý do của người thắng").isEqualTo(note);
            assertThat(outboxCount()).as("tổng sự kiện sau vòng %d", round).isEqualTo(round);
            assertDocumentInvariant(id);
        }
    }

    // ----- hai Admin cùng xử lý một giấy -----

    @Test
    void twoAdminsApprovingTheSameDocumentGiveOneWinner() throws Exception {
        for (int round = 1; round <= ROUNDS; round++) {
            Created created = fixtures().restaurant(40_000 + round).createdAt(T0).create();
            long id = created.restaurant().getId();
            long documentId = created.document(DocumentType.BUSINESS_LICENSE, PENDING).getId();

            Response winner = assertExactlyOneWinner(race(() -> approveDocument(id, documentId, Identity.admin(101)),
                    () -> approveDocument(id, documentId, Identity.admin(102))), round);

            assertThat(winner.json().get("status").asString()).isEqualTo("APPROVED");
            assertThat(jdbc.queryForObject("SELECT status FROM restaurant_documents WHERE id = ?", String.class,
                    documentId)).isEqualTo("APPROVED");
            assertThat(winner.json().get("reviewedBy").asLong()).isIn(101L, 102L);
            assertThat(outboxCount()).as("xử lý giấy không ghi sự kiện (vòng %d)", round).isZero();
            assertDocumentInvariant(id);
        }
    }

    @Test
    void twoAdminsRejectingTheSameDocumentGiveOneWinnerWithItsOwnReason() throws Exception {
        for (int round = 1; round <= ROUNDS; round++) {
            Created created = fixtures().restaurant(50_000 + round).createdAt(T0).create();
            long id = created.restaurant().getId();
            long documentId = created.document(DocumentType.BUSINESS_LICENSE, PENDING).getId();

            Response winner = assertExactlyOneWinner(
                    race(() -> rejectDocument(id, documentId, reasonJson("Lý do 101"), Identity.admin(101)),
                            () -> rejectDocument(id, documentId, reasonJson("Lý do 102"), Identity.admin(102))),
                    round);

            String note = jdbc.queryForObject("SELECT review_note FROM restaurant_documents WHERE id = ?",
                    String.class, documentId);
            assertThat(winner.json().get("reviewNote").asString()).isEqualTo(note);
            assertThat(winner.json().get("status").asString()).isEqualTo("REJECTED");
            long reviewer = jdbc.queryForObject("SELECT reviewed_by FROM restaurant_documents WHERE id = ?",
                    Long.class, documentId);
            assertThat(note).as("lý do và người xử lý cùng của một Admin").isEqualTo("Lý do " + reviewer);
            assertThat(outboxCount()).isZero();
            assertDocumentInvariant(id);
        }
    }

    @Test
    void anApproveAndARejectRacingOnTheSameDocumentGiveOneWinner() throws Exception {
        for (int round = 1; round <= ROUNDS; round++) {
            Created created = fixtures().restaurant(60_000 + round).createdAt(T0).create();
            long id = created.restaurant().getId();
            long documentId = created.document(DocumentType.FOOD_SAFETY_CERTIFICATE, PENDING).getId();

            List<Response> responses = race(() -> approveDocument(id, documentId, Identity.admin(101)),
                    () -> rejectDocument(id, documentId, reasonJson("Không đạt"), Identity.admin(102)));
            Response winner = assertExactlyOneWinner(responses, round);

            String expected = responses.get(0).status() == 200 ? "APPROVED" : "REJECTED";
            assertThat(winner.json().get("status").asString()).isEqualTo(expected);
            assertThat(jdbc.queryForObject("SELECT status FROM restaurant_documents WHERE id = ?", String.class,
                    documentId)).isEqualTo(expected);
            assertThat(outboxCount()).isZero();
            assertDocumentInvariant(id);
        }
    }

    @Test
    void twoAdminsApprovingTheSameNewDocumentOfAnApprovedRestaurantKeepExactlyOneApprovedRow() throws Exception {
        for (int round = 1; round <= ROUNDS; round++) {
            Created created = fixtures().restaurant(70_000 + round).createdAt(T0).approval(ApprovalStatus.APPROVED)
                    .license(APPROVED, PENDING).safetyCertificate(APPROVED).create();
            long id = created.restaurant().getId();
            long oldApproved = created.document(DocumentType.BUSINESS_LICENSE, APPROVED).getId();
            long fresh = created.document(DocumentType.BUSINESS_LICENSE, PENDING).getId();

            assertExactlyOneWinner(race(() -> approveDocument(id, fresh, Identity.admin(101)),
                    () -> approveDocument(id, fresh, Identity.admin(102))), round);

            assertThat(jdbc.queryForObject("SELECT status FROM restaurant_documents WHERE id = ?", String.class,
                    fresh)).isEqualTo("APPROVED");
            assertThat(jdbc.queryForObject("SELECT status FROM restaurant_documents WHERE id = ?", String.class,
                    oldApproved)).as("giấy cũ thành SUPERSEDED đúng một lần").isEqualTo("SUPERSEDED");
            assertThat(jdbc.queryForObject(
                    "SELECT COUNT(*) FROM restaurant_documents WHERE restaurant_id = ? AND doc_type = 'BUSINESS_LICENSE' "
                            + "AND status = 'APPROVED'", Long.class, id)).isEqualTo(1L);
            assertDocumentInvariant(id);
        }
    }

    // ----- xử lý giấy và hồ sơ đồng thời -----

    @Test
    void approvingADocumentWhileTheRestaurantIsBeingApprovedNeverLeavesAnInconsistentState() throws Exception {
        for (int round = 1; round <= ROUNDS; round++) {
            Created created = fixtures().restaurant(80_000 + round).createdAt(T0).license(PENDING)
                    .safetyCertificate(APPROVED).create();
            long id = created.restaurant().getId();
            long documentId = created.document(DocumentType.BUSINESS_LICENSE, PENDING).getId();

            List<Response> responses = race(() -> approveDocument(id, documentId, Identity.admin(101)),
                    () -> approveRestaurant(id, Identity.admin(102)));

            int documentStatus = responses.get(0).status();
            int restaurantStatus = responses.get(1).status();
            assertThat(documentStatus).as("vòng %d: %s", round, responses.stream().map(Response::text).toList())
                    .isEqualTo(200);
            // duyệt hồ sơ chỉ thành công nếu giấy đã được duyệt trước; ngược lại báo giấy chưa đạt, không đổi gì
            assertThat(restaurantStatus).isIn(200, 409);
            List<String> mine = jdbc.queryForList("SELECT event_type FROM outbox_events WHERE aggregate_id = ?",
                    String.class, String.valueOf(id));
            if (restaurantStatus == 200) {
                assertThat(restaurantStatus(id)).isEqualTo("APPROVED");
                assertThat(mine).as("vòng %d: đúng một sự kiện", round).containsExactly("RestaurantApproved");
            } else {
                assertThat(responses.get(1).json().get("code").asString()).isEqualTo("DOCUMENTS_NOT_APPROVED");
                assertThat(restaurantStatus(id)).isEqualTo("PENDING");
                assertThat(mine).as("vòng %d: hồ sơ không đổi thì không có sự kiện", round).isEmpty();
            }
            assertThat(jdbc.queryForObject("SELECT status FROM restaurant_documents WHERE id = ?", String.class,
                    documentId)).isEqualTo("APPROVED");
            assertDocumentInvariant(id);
        }
    }
}
