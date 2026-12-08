package vn.giaodoan.order.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vn.giaodoan.order.support.OrderFixtures;
import vn.giaodoan.order.support.OrderIntegrationTest;

/**
 * Hai thao tác đổi trạng thái cùng lúc trên một đơn (FR-043, SC-005, US2 kịch bản 10): cập nhật có điều kiện cho đúng một
 * bên thắng; bên thua nhận {@code 409 INVALID_STATUS_TRANSITION}; chỉ một mốc lịch sử, một sự kiện, {@code version} +1.
 */
class ConcurrentTransitionTest extends OrderIntegrationTest {

    private static final long OWNER = 77;
    private static final int ROUNDS = 20;

    private ExecutorService pool;
    private OrderFixtures fixtures;

    @BeforeEach
    void startPool() {
        pool = Executors.newFixedThreadPool(2);
        fixtures = new OrderFixtures(jdbc);
    }

    @AfterEach
    void stopPool() {
        pool.shutdownNow();
    }

    /** Chạy hai yêu cầu cùng lúc (thả cùng một chốt) và trả hai phản hồi. */
    private List<Response> race(Supplier<Response> first, Supplier<Response> second) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        Future<Response> a = pool.submit(() -> {
            start.await();
            return first.get();
        });
        Future<Response> b = pool.submit(() -> {
            start.await();
            return second.get();
        });
        start.countDown();
        return List.of(a.get(30, TimeUnit.SECONDS), b.get(30, TimeUnit.SECONDS));
    }

    private void assertOneWinner(long id, List<Response> responses) {
        assertThat(responses).extracting(Response::status).containsExactlyInAnyOrder(200, 409);
        Response loser = responses.stream().filter(r -> r.status() == 409).findFirst().orElseThrow();
        assertThat(loser.json().get("code").asString()).isEqualTo("INVALID_STATUS_TRANSITION");
        assertThat(jdbc.queryForObject("SELECT version FROM orders WHERE id = ?", Integer.class, id)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM order_status_history WHERE order_id = ?",
                Integer.class, id)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE aggregate_id = ?",
                Integer.class, Long.toString(id))).isEqualTo(1);
    }

    @Test
    void twoConfirmsAtOnceHaveExactlyOneWinner() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            long id = fixtures.insert(OrderFixtures.order().merchant(OWNER));
            String path = "/merchant/orders/" + id + "/confirm";

            List<Response> responses = race(() -> call("POST", path, asMerchant(OWNER)),
                    () -> call("POST", path, asMerchant(OWNER)));

            assertOneWinner(id, responses);
            assertThat(responses.stream().filter(r -> r.status() == 409).findFirst().orElseThrow().json()
                    .get("details").get("currentStatus").asString()).isEqualTo("CONFIRMED");
        }
    }

    @Test
    void confirmAndRejectAtOnceHaveExactlyOneWinner() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            long id = fixtures.insert(OrderFixtures.order().merchant(OWNER));

            List<Response> responses = race(
                    () -> call("POST", "/merchant/orders/" + id + "/confirm", asMerchant(OWNER)),
                    () -> postJson("/merchant/orders/" + id + "/reject", asMerchant(OWNER), "{\"reason\":\"Hết món\"}"));

            assertOneWinner(id, responses);
            String status = jdbc.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, id);
            assertThat(status).isIn("CONFIRMED", "CANCELLED");
        }
    }
}
