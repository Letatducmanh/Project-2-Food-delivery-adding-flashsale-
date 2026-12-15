package vn.giaodoan.order.expiry;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import vn.giaodoan.order.support.PaymentOrderFixtures;

/**
 * Hai bản bộ hủy đơn quá hạn cùng chạy (tasks.md T102; spec SC-007, FR-304; research.md D157; bất biến 8 của
 * data-model.md): hai luồng cùng gọi {@link OrderExpiryService#runOnce(Instant)} lặp lại trên MỘT PostgreSQL với 100 đơn
 * quá hạn. Khóa dòng {@code SKIP LOCKED} cộng cập nhật có điều kiện làm mỗi đơn được hủy đúng một lần: đúng một dòng lịch
 * sử {@code SYSTEM → CANCELLED}, {@code version} tăng đúng một, và đúng một {@code OrderCancelled} trong outbox.
 *
 * <p>Cùng một bean dùng cho hai luồng (như {@code OutboxPublisherConcurrencyTest} của 010): hai bản order-service khác nhau
 * chỉ khác ở chỗ chung cơ sở dữ liệu, mà cơ chế loại trừ nằm ở PostgreSQL, không ở bộ nhớ của bản chạy.
 */
class OrderExpiryParallelTest extends OrderExpiryIntegrationTest {

    private static final int UNPAID = 60;
    private static final int AWAITING = 40;
    private static final Instant T0 = Instant.parse("2026-12-09T03:00:00Z");
    private static final Instant NOW = T0.plus(Duration.ofHours(2));

    @Autowired
    OrderExpiryService service;

    private int overdueRemaining() {
        return jdbc.queryForObject("SELECT count(*) FROM orders WHERE status IN ('PENDING_PAYMENT',"
                + " 'PENDING_CONFIRMATION')", Integer.class);
    }

    @Test
    void twoSweepersRunningTogetherCancelEveryOverdueOrderExactlyOnce() throws Exception {
        PaymentOrderFixtures fixtures = new PaymentOrderFixtures(jdbc);
        List<Long> unpaid = new ArrayList<>();
        List<Long> awaiting = new ArrayList<>();
        for (int i = 0; i < UNPAID; i++) {
            unpaid.add(fixtures.insert(PaymentOrderFixtures.order().createdAt(T0)
                    .paymentDeadline(T0.plusSeconds(600 + i))));
        }
        for (int i = 0; i < AWAITING; i++) {
            awaiting.add(fixtures.insert(PaymentOrderFixtures.order().cod().status("PENDING_CONFIRMATION").createdAt(T0)
                    .confirmDeadline(T0.plusSeconds(600 + i))));
        }
        assertThat(overdueRemaining()).isEqualTo(UNPAID + AWAITING);
        clock.setInstant(NOW);

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<?>> workers = new ArrayList<>();
            for (int t = 0; t < 2; t++) {
                workers.add(pool.submit(() -> {
                    start.await();
                    long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
                    // lặp như bộ lập lịch thật: lượt này không còn dòng nào chọn được (dòng kia bị luồng bên kia khóa)
                    // thì lượt sau chọn tiếp, tới khi hết đơn quá hạn
                    while (overdueRemaining() > 0 && System.nanoTime() < deadline) {
                        service.runOnce(NOW);
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> worker : workers) {
                worker.get(60, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(overdueRemaining()).as("còn đơn quá hạn chưa hủy").isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM orders WHERE status = 'CANCELLED'", Integer.class))
                .isEqualTo(UNPAID + AWAITING);

        // mỗi đơn: hủy đúng một lần (version 0 → 1), đúng một dòng lịch sử hệ thống, đúng một OrderCancelled
        List<Map<String, Object>> orders = jdbc.queryForList("SELECT id, cancel_reason, version FROM orders");
        assertThat(orders).hasSize(UNPAID + AWAITING);
        assertThat(orders).allSatisfy(o -> assertThat(o).containsEntry("version", 1));
        assertThat(orders.stream().filter(o -> "PAYMENT_TIMEOUT".equals(o.get("cancel_reason"))).count())
                .isEqualTo(UNPAID);
        assertThat(orders.stream().filter(o -> "CONFIRMATION_TIMEOUT".equals(o.get("cancel_reason"))).count())
                .isEqualTo(AWAITING);

        Map<Long, Integer> cancelledEvents = new HashMap<>();
        jdbc.query("SELECT aggregate_id, count(*) AS n FROM outbox_events WHERE event_type = 'OrderCancelled'"
                + " GROUP BY aggregate_id",
                rs -> {
                    cancelledEvents.put(Long.parseLong(rs.getString("aggregate_id")), rs.getInt("n"));
                });
        assertThat(cancelledEvents).hasSize(UNPAID + AWAITING);
        assertThat(cancelledEvents.values()).allSatisfy(n -> assertThat(n).isEqualTo(1));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events", Integer.class))
                .isEqualTo(UNPAID + AWAITING);

        Map<Long, Integer> systemSteps = new HashMap<>();
        jdbc.query("SELECT order_id, count(*) AS n FROM order_status_history WHERE actor_type = 'SYSTEM'"
                + " AND to_status = 'CANCELLED' GROUP BY order_id",
                rs -> {
                    systemSteps.put(rs.getLong("order_id"), rs.getInt("n"));
                });
        assertThat(systemSteps).hasSize(UNPAID + AWAITING);
        assertThat(systemSteps.values()).allSatisfy(n -> assertThat(n).isEqualTo(1));
    }
}
