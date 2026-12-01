package vn.giaodoan.restaurant.admin;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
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
import vn.giaodoan.restaurant.support.MenuIntegrationTest;

/**
 * SC-006, FR-031 (mẫu {@code ConcurrentReviewTest} của 004): hai Admin xử lý đồng thời cùng một món cho đúng MỘT bên
 * thành công và một {@code 409 ALREADY_PROCESSED}, đúng một sự kiện, trạng thái cuối khớp sự kiện và người xử lý.
 * PostgreSQL thật, Tomcat thật, hai luồng xuất phát cùng lúc ({@code CountDownLatch}); mỗi kịch bản lặp {@value #ROUNDS}
 * vòng, mỗi vòng một món mới.
 */
class ConcurrentDishReviewTest extends MenuIntegrationTest {

    private static final int ROUNDS = 20;

    private ExecutorService pool;
    private long restaurantId;

    @BeforeEach
    void startPool() {
        pool = Executors.newFixedThreadPool(2);
        restaurantId = approvedRestaurantOf(OWNER).getId();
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

    private Response assertExactlyOneWinner(List<Response> responses, int round) {
        assertThat(responses.stream().map(Response::status).sorted().toList())
                .as("vòng %d: %s", round, responses.stream().map(Response::text).toList()).containsExactly(200, 409);
        Response loser = responses.stream().filter(r -> r.status() == 409).findFirst().orElseThrow();
        assertThat(loser.json().get("code").asString()).as("vòng %d", round).isEqualTo("ALREADY_PROCESSED");
        return responses.stream().filter(r -> r.status() == 200).findFirst().orElseThrow();
    }

    private List<Map<String, Object>> eventsOf(long dishId) {
        return jdbc.queryForList("SELECT event_type, payload->>'reason' AS reason FROM outbox_events "
                + "WHERE aggregate_type = 'Dish' AND aggregate_id = ?", String.valueOf(dishId));
    }

    @Test
    void twoAdminsApprovingTheSameDishGiveOneWinnerAndOneEvent() throws Exception {
        for (int round = 1; round <= ROUNDS; round++) {
            long id = dishes().dish(restaurantId).create().getId();

            Response winner = assertExactlyOneWinner(
                    race(() -> approveDish(id, Identity.admin(101)), () -> approveDish(id, Identity.admin(102))),
                    round);

            Map<String, Object> row = dishRow(id);
            assertThat(row.get("approval_status")).isEqualTo("APPROVED");
            assertThat((Long) row.get("reviewed_by")).isIn(101L, 102L)
                    .isEqualTo(winner.json().get("reviewedBy").asLong());
            assertThat(row.get("version")).as("đổi đúng một lần").isEqualTo(1);
            assertThat(eventsOf(id)).as("vòng %d", round).extracting(e -> e.get("event_type"))
                    .containsExactly("DishApproved");
            assertThat(outboxCount()).as("tổng sự kiện sau vòng %d", round).isEqualTo(round);
        }
    }

    @Test
    void anApproveAndARejectRacingOnTheSameDishGiveOneWinnerAndOneMatchingEvent() throws Exception {
        for (int round = 1; round <= ROUNDS; round++) {
            long id = dishes().dish(restaurantId).create().getId();

            List<Response> responses = race(() -> approveDish(id, Identity.admin(101)),
                    () -> rejectDish(id, "Không đạt", Identity.admin(102)));
            Response winner = assertExactlyOneWinner(responses, round);

            boolean approveWon = responses.get(0).status() == 200;
            String expected = approveWon ? "APPROVED" : "REJECTED";
            Map<String, Object> row = dishRow(id);
            assertThat(row.get("approval_status")).as("vòng %d", round).isEqualTo(expected);
            assertThat(winner.json().get("approvalStatus").asString()).isEqualTo(expected);
            assertThat(row.get("reviewed_by")).isEqualTo(approveWon ? 101L : 102L);
            assertThat(row.get("review_note")).isEqualTo(approveWon ? null : "Không đạt");
            assertThat(eventsOf(id)).as("vòng %d: đúng một sự kiện khớp bên thắng", round)
                    .extracting(e -> e.get("event_type"))
                    .containsExactly(approveWon ? "DishApproved" : "DishRejected");
            assertThat(outboxCount()).isEqualTo(round);
        }
    }

    @Test
    void twoAdminsRejectingTheSameDishGiveOneWinnerWithItsOwnReason() throws Exception {
        for (int round = 1; round <= ROUNDS; round++) {
            long id = dishes().dish(restaurantId).create().getId();

            Response winner = assertExactlyOneWinner(
                    race(() -> rejectDish(id, "Lý do 101", Identity.admin(101)),
                            () -> rejectDish(id, "Lý do 102", Identity.admin(102))),
                    round);

            Map<String, Object> row = dishRow(id);
            assertThat(row.get("review_note")).as("lý do và người xử lý cùng của một Admin")
                    .isEqualTo("Lý do " + row.get("reviewed_by"));
            assertThat(winner.json().get("reviewNote").asString()).isEqualTo(row.get("review_note"));
            assertThat(eventsOf(id)).hasSize(1);
            assertThat(eventsOf(id).get(0).get("reason")).isEqualTo(row.get("review_note"));
            assertThat(outboxCount()).isEqualTo(round);
        }
    }
}
