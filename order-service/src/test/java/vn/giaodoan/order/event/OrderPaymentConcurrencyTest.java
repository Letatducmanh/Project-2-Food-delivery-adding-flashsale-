package vn.giaodoan.order.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import vn.giaodoan.event.consumer.EventEnvelope;
import vn.giaodoan.order.support.OrderIntegrationTest;
import vn.giaodoan.order.support.PaymentOrderFixtures;

/**
 * Hủy của khách và {@code PaymentCompleted} đồng thời trên cùng một đơn {@code PENDING_PAYMENT} (tasks.md T036; SC-008,
 * kịch bản 26; research.md D156): cả hai là {@code UPDATE ... WHERE status = 'PENDING_PAYMENT' AND version = ?} nên đúng
 * một bên đổi được dòng. Bên thua không ghi đè và không lỗi ({@code PaymentCompleted} thua thì bị bỏ qua; khách thua thì
 * {@code 409 INVALID_STATUS_TRANSITION}). Lặp 60 lần; mỗi lần kiểm đơn không ở trạng thái mâu thuẫn.
 */
class OrderPaymentConcurrencyTest extends OrderIntegrationTest {

    private static final long CUSTOMER = 501;
    private static final int ROUNDS = 60;
    private static final Instant T0 = Instant.parse("2026-12-09T03:00:00Z");
    private static final Instant NOW = T0.plusSeconds(120);

    @Autowired
    OrderPaymentService service;

    private ExecutorService pool;
    private PaymentOrderFixtures fixtures;

    @BeforeEach
    void setUp() {
        clock.setInstant(NOW);
        pool = Executors.newFixedThreadPool(2);
        fixtures = new PaymentOrderFixtures(jdbc);
    }

    @AfterEach
    void stopPool() {
        pool.shutdownNow();
    }

    private static EventEnvelope completed(long orderId) {
        String json = "{\"eventId\":\"" + UUID.randomUUID() + "\",\"eventType\":\"PaymentCompleted\",\"orderId\":"
                + orderId + ",\"paidAt\":\"" + T0.plusSeconds(100) + "\"}";
        return EventEnvelope.parse("payment-events", json, JSON);
    }

    private List<Map<String, Object>> cancelEvents(long id) {
        return jdbc.queryForList("SELECT payload::text AS payload FROM outbox_events WHERE aggregate_id = ?"
                + " AND event_type = 'OrderCancelled'", Long.toString(id));
    }

    @Test
    void exactlyOneOfCustomerCancelAndPaymentCompletedWinsAndNothingContradicts() throws Exception {
        int cancelWon = 0;
        int paymentWon = 0;
        for (int round = 0; round < ROUNDS; round++) {
            long id = fixtures.insert(PaymentOrderFixtures.order().customer(CUSTOMER).status("PENDING_PAYMENT")
                    .createdAt(T0));
            EventEnvelope event = completed(id);
            CountDownLatch start = new CountDownLatch(1);
            Future<Response> cancel = pool.submit(() -> {
                start.await();
                return call("POST", "/orders/" + id + "/cancel", asCustomer(CUSTOMER));
            });
            Future<Boolean> payment = pool.submit(() -> {
                start.await();
                service.handle(event);
                return true;
            });
            start.countDown();
            Response cancelResponse = cancel.get(30, TimeUnit.SECONDS);
            // PaymentCompleted thua cũng không ném lỗi (FR-163, FR-302)
            assertThat(payment.get(30, TimeUnit.SECONDS)).as("vòng %d", round).isTrue();

            Map<String, Object> order = jdbc.queryForMap("SELECT status, payment_status, version FROM orders"
                    + " WHERE id = ?", id);
            int history = jdbc.queryForObject("SELECT count(*) FROM order_status_history WHERE order_id = ?",
                    Integer.class, id);
            List<Map<String, Object>> cancelled = cancelEvents(id);
            String status = (String) order.get("status");
            String paymentStatus = (String) order.get("payment_status");
            String context = "vòng " + round + ": " + order + ", HTTP " + cancelResponse.status();

            // Mỗi bước đổi trạng thái đúng một mốc lịch sử và +1 version, không bước nào bị ghi đè
            assertThat((int) order.get("version")).as(context).isEqualTo(history - 1);
            assertThat(cancelResponse.status()).as(context).isIn(200, 409);
            if (status.equals("CANCELLED")) {
                // Khách thắng (hủy trước, UNPAID) hoặc hủy sau khi đã trả (từ PENDING_CONFIRMATION, PAID): đúng một sự kiện
                assertThat(cancelResponse.status()).as(context).isEqualTo(200);
                assertThat(cancelled).as(context).hasSize(1);
                String eventPaymentStatus = JSON.readTree((String) cancelled.get(0).get("payload"))
                        .get("paymentStatus").asString();
                assertThat(eventPaymentStatus).as(context).isEqualTo(paymentStatus);
                if (paymentStatus.equals("UNPAID")) {
                    cancelWon++;
                    assertThat(history).as(context).isEqualTo(2);
                }
            } else {
                // PaymentCompleted thắng: đơn chờ quán xác nhận, đã trả, khách thua nhận 409, không có sự kiện hủy
                assertThat(status).as(context).isEqualTo("PENDING_CONFIRMATION");
                assertThat(paymentStatus).as(context).isEqualTo("PAID");
                assertThat(cancelResponse.status()).as(context).isEqualTo(409);
                assertThat(cancelResponse.json().get("code").asString()).as(context)
                        .isEqualTo("INVALID_STATUS_TRANSITION");
                assertThat(cancelled).as(context).isEmpty();
                assertThat(history).as(context).isEqualTo(2);
                paymentWon++;
            }
            // Không bao giờ: chưa hủy mà vẫn UNPAID khi đã chuyển bước, hoặc đã hủy khi chưa trả mà còn dấu đã trả
            assertThat(status.equals("PENDING_CONFIRMATION") && paymentStatus.equals("UNPAID")).as(context).isFalse();
        }
        System.out.println("[011] SC-008: " + ROUNDS + " vòng, khách hủy thắng " + cancelWon
                + ", thanh toán thắng hoặc hủy sau khi trả " + paymentWon);
    }
}
