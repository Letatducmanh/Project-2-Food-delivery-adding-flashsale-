package vn.giaodoan.payment.payment;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import vn.giaodoan.event.consumer.IdempotentEventProcessor;
import vn.giaodoan.payment.event.OrderEventHandler;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.PaymentIntegrationTest;

/**
 * Hai sự kiện của cùng một đơn xử lý đồng thời (US2 kịch bản 8; research.md D139; yêu cầu bắt buộc 4 của plan): chèn có
 * xử lý xung đột ({@code ON CONFLICT ON CONSTRAINT uq_payments_order DO NOTHING}) và cập nhật có điều kiện theo
 * {@code version} giữ đúng một bản ghi, không để lỗi trùng khóa hay xung đột lọt ra ngoài.
 */
class PaymentConcurrencyTest extends PaymentIntegrationTest {

    private static final int ROUNDS = 20;

    @Autowired
    IdempotentEventProcessor processor;

    @Autowired
    OrderEventHandler handler;

    private ExecutorService pool;

    @BeforeEach
    void startPool() {
        pool = Executors.newFixedThreadPool(2);
    }

    @AfterEach
    void stopPool() {
        pool.shutdownNow();
    }

    /** Chạy hai thông điệp cùng lúc trên hai luồng; ném lại lỗi đầu tiên nếu có. */
    private void together(String first, String second) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        for (String value : List.of(first, second)) {
            futures.add(pool.submit(() -> {
                start.await();
                processor.process("order-events", value, handler);
                return null;
            }));
        }
        start.countDown();
        for (Future<?> future : futures) {
            future.get(30, TimeUnit.SECONDS);
        }
    }

    private Map<String, Object> onlyRow(long orderId) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT status, version, paid_at FROM payments"
                + " WHERE order_id = ?", orderId);
        assertThat(rows).as("số bản ghi của đơn " + orderId).hasSize(1);
        return rows.get(0);
    }

    @Test
    void orderCreatedAndOrderCompletedTogetherLeaveOnePaidRecord() throws Exception {
        for (int i = 0; i < ROUNDS; i++) {
            long orderId = OrderEvents.newOrderId();
            String created = OrderEvents.event("OrderCreated", orderId).json();
            String completed = OrderEvents.event("OrderCompleted", orderId).json();

            together(i % 2 == 0 ? created : completed, i % 2 == 0 ? completed : created);

            Map<String, Object> row = onlyRow(orderId);
            assertThat(row.get("status")).as("vòng " + i).isEqualTo("PAID");
            assertThat(row.get("paid_at")).isNotNull();
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM processed_events", Integer.class)).isEqualTo(2 * ROUNDS);
    }

    @Test
    void twoOrderCompletedEventsTogetherChangeAPendingRecordOnce() throws Exception {
        for (int i = 0; i < ROUNDS; i++) {
            long orderId = OrderEvents.newOrderId();
            processor.process("order-events", OrderEvents.event("OrderCreated", orderId).json(), handler);

            together(OrderEvents.event("OrderCompleted", orderId).json(),
                    OrderEvents.event("OrderCompleted", orderId).json());

            Map<String, Object> row = onlyRow(orderId);
            assertThat(row.get("status")).isEqualTo("PAID");
            assertThat(((Number) row.get("version")).intValue()).as("vòng " + i).isEqualTo(1);
        }
    }
}
