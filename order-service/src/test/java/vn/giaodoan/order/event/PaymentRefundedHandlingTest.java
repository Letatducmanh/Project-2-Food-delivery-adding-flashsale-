package vn.giaodoan.order.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;

import vn.giaodoan.event.consumer.EventEnvelope;
import vn.giaodoan.event.consumer.IdempotentEventProcessor;
import vn.giaodoan.event.consumer.InvalidEventException;
import vn.giaodoan.order.support.OrderIntegrationTest;
import vn.giaodoan.order.support.PaymentOrderFixtures;

/**
 * {@code PaymentRefunded} ở order-service (tasks.md T089; research.md D155; FR-166): chỉ đặt
 * {@code payment_status = REFUNDED}; {@code status}, lý do hủy, {@code paid_at} và lịch sử giữ nguyên; không phát sự kiện.
 */
class PaymentRefundedHandlingTest extends OrderIntegrationTest {

    private static final Instant T0 = Instant.parse("2026-12-09T03:00:00Z");
    private static final Instant NOW = T0.plusSeconds(600);
    private static final Instant PAID_AT = T0.plusSeconds(30);

    @Autowired
    OrderPaymentService service;

    @Autowired
    IdempotentEventProcessor processor;

    @Autowired
    PaymentEventHandler handler;

    private PaymentOrderFixtures fixtures;
    private ListAppender<ILoggingEvent> logs;
    private Logger serviceLogger;

    @BeforeEach
    void setUp() {
        clock.setInstant(NOW);
        fixtures = new PaymentOrderFixtures(jdbc);
        serviceLogger = (Logger) LoggerFactory.getLogger(OrderPaymentService.class);
        logs = new ListAppender<>();
        logs.start();
        serviceLogger.addAppender(logs);
    }

    @AfterEach
    void releaseLogs() {
        serviceLogger.detachAppender(logs);
    }

    private long cancelled(String paymentStatus) {
        PaymentOrderFixtures.Spec spec = PaymentOrderFixtures.order().status("CANCELLED")
                .cancelReason("RESTAURANT_REJECTED").paymentStatus(paymentStatus).createdAt(T0).version(2);
        if (!"UNPAID".equals(paymentStatus)) {
            spec.paidAt(PAID_AT);
        }
        return fixtures.insert(spec);
    }

    private static String json(String orderIdJson) {
        return "{\"eventId\":\"" + UUID.randomUUID() + "\",\"eventType\":\"PaymentRefunded\",\"occurredAt\":\"" + NOW
                + "\",\"orderId\":" + orderIdJson + ",\"orderCode\":\"DH2612090001\",\"customerId\":501,"
                + "\"amount\":105000,\"paymentMethod\":\"VNPAY\",\"refundId\":7,"
                + "\"refundReason\":\"RESTAURANT_REJECTED\",\"refundedAt\":\"" + NOW + "\"}";
    }

    private static EventEnvelope refunded(long orderId) {
        return EventEnvelope.parse("payment-events", json(Long.toString(orderId)), JSON);
    }

    private Map<String, Object> row(long id) {
        return jdbc.queryForMap("SELECT * FROM orders WHERE id = ?", id);
    }

    private Instant instant(long id, String column) {
        return jdbc.queryForObject("SELECT " + column + " FROM orders WHERE id = ?", Instant.class, id);
    }

    private int historyCount(long id) {
        return jdbc.queryForObject("SELECT count(*) FROM order_status_history WHERE order_id = ?", Integer.class, id);
    }

    private int outboxCount(long id) {
        return jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE aggregate_id = ?", Integer.class,
                Long.toString(id));
    }

    private List<ILoggingEvent> warnings() {
        return logs.list.stream().filter(e -> e.getLevel().isGreaterOrEqual(Level.WARN)).toList();
    }

    /** {@code PAID}: đã trả rồi bị hủy. {@code UNPAID}: tiền về muộn, order-service chưa từng thấy đơn được trả. */
    @ParameterizedTest(name = "đơn CANCELLED {0} → payment_status REFUNDED, status giữ CANCELLED")
    @ValueSource(strings = {"PAID", "UNPAID"})
    void paymentRefundedOnlyChangesThePaymentStatus(String paymentStatus) {
        long id = cancelled(paymentStatus);
        Map<String, Object> before = row(id);

        service.handle(refunded(id));

        Map<String, Object> after = row(id);
        assertThat(after).containsEntry("payment_status", "REFUNDED").containsEntry("status", "CANCELLED")
                .containsEntry("cancel_reason", "RESTAURANT_REJECTED").containsEntry("version", 3)
                .containsEntry("paid_at", before.get("paid_at"))
                .containsEntry("cancelled_at", before.get("cancelled_at"));
        assertThat(instant(id, "updated_at")).isEqualTo(NOW);
        assertThat(historyCount(id)).isEqualTo(1);
        assertThat(outboxCount(id)).isZero();
        assertThat(warnings()).isEmpty();
    }

    @Test
    void anOrderThatIsAlreadyRefundedIsLeftAlone() {
        long id = cancelled("REFUNDED");
        Map<String, Object> before = row(id);

        service.handle(refunded(id));

        assertThat(row(id)).isEqualTo(before);
        assertThat(warnings()).isEmpty();
    }

    @Test
    void theEventDeliveredAgainChangesTheOrderOnce() {
        long id = cancelled("PAID");
        String message = json(Long.toString(id));

        processor.process("payment-events", message, handler);
        processor.process("payment-events", message, handler);
        // một sự kiện khác cùng nội dung (eventId mới): câu UPDATE có điều kiện không đổi dòng nào
        service.handle(refunded(id));

        assertThat(row(id)).containsEntry("payment_status", "REFUNDED").containsEntry("version", 3);
        assertThat(historyCount(id)).isEqualTo(1);
    }

    @Test
    void anOrderThatDoesNotExistIsIgnoredWithAWarning() {
        long missing = 987_654_321L;

        service.handle(refunded(missing));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM orders", Integer.class)).isZero();
        assertThat(warnings()).hasSize(1);
        assertThat(warnings().get(0).getFormattedMessage()).contains(Long.toString(missing));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-5", "\"61\"", "null"})
    void anOrderIdThatIsNotAPositiveIntegerIsABrokenMessage(String orderIdJson) {
        EventEnvelope event = EventEnvelope.parse("payment-events", json(orderIdJson), JSON);

        assertThatThrownBy(() -> service.handle(event)).isInstanceOf(InvalidEventException.class);
    }
}
