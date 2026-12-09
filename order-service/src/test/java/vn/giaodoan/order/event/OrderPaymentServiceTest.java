package vn.giaodoan.order.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.sql.Timestamp;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import vn.giaodoan.event.consumer.EventEnvelope;
import vn.giaodoan.event.consumer.InvalidEventException;
import vn.giaodoan.order.order.OrderRepository;
import vn.giaodoan.order.support.OrderIntegrationTest;
import vn.giaodoan.order.support.PaymentOrderFixtures;

/**
 * {@link OrderPaymentService} trên PostgreSQL thật (tasks.md T035; research.md D155, D156; FR-160–FR-163, FR-166):
 * {@code PaymentCompleted} và {@code PaymentFailed} đổi đơn {@code PENDING_PAYMENT} bằng cập nhật có điều kiện; đơn đã
 * sang trạng thái khác thì KHÔNG đổi (không hồi sinh); không có sự kiện {@code order-events} cho bước đã trả (FR-103).
 */
class OrderPaymentServiceTest extends OrderIntegrationTest {

    private static final Instant T0 = Instant.parse("2026-12-09T03:00:00Z");
    private static final Instant NOW = T0.plusSeconds(120);
    private static final Instant PAID_AT = T0.plusSeconds(100);

    @Autowired
    OrderPaymentService service;

    @MockitoSpyBean
    OrderRepository orders;

    @Autowired
    PlatformTransactionManager transactionManager;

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

    private long insert(String status) {
        return fixtures.insert(PaymentOrderFixtures.order().status(status).createdAt(T0));
    }

    private static EventEnvelope event(String type, UUID eventId, String orderIdJson, String extra) {
        String json = "{\"eventId\":\"" + eventId + "\",\"eventType\":\"" + type + "\",\"occurredAt\":\""
                + NOW + "\",\"orderId\":" + orderIdJson + ",\"orderCode\":\"DH2612090001\",\"customerId\":501,"
                + "\"amount\":105000,\"paymentMethod\":\"VNPAY\"" + extra + "}";
        return EventEnvelope.parse("payment-events", json, JSON);
    }

    private static EventEnvelope completed(long orderId) {
        return event("PaymentCompleted", UUID.randomUUID(), Long.toString(orderId), ",\"paidAt\":\"" + PAID_AT + "\"");
    }

    private static EventEnvelope failed(long orderId) {
        return event("PaymentFailed", UUID.randomUUID(), Long.toString(orderId), ",\"vnpResponseCode\":\"24\"");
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

    private List<Map<String, Object>> outbox(long id) {
        return jdbc.queryForList("SELECT event_type, payload::text AS payload FROM outbox_events WHERE aggregate_id = ?",
                Long.toString(id));
    }

    private List<ILoggingEvent> warnings() {
        return logs.list.stream().filter(e -> e.getLevel().isGreaterOrEqual(Level.WARN)).toList();
    }

    // ------------------------------------------------------------------ PaymentCompleted

    @Test
    void paymentCompletedMovesAPendingPaymentOrderToPendingConfirmationPaid() {
        long id = insert("PENDING_PAYMENT");

        service.handle(completed(id));

        assertThat(row(id)).containsEntry("status", "PENDING_CONFIRMATION").containsEntry("payment_status", "PAID")
                .containsEntry("version", 1).containsEntry("cancel_reason", null);
        assertThat(instant(id, "paid_at")).isEqualTo(PAID_AT);
        // A5: hạn xác nhận tính từ lúc order-service xử lý (mặc định Y = 7 phút), không theo paidAt
        assertThat(instant(id, "confirm_deadline")).isEqualTo(NOW.plusSeconds(7 * 60));
        assertThat(instant(id, "updated_at")).isEqualTo(NOW);
    }

    @Test
    void paymentCompletedWritesASystemHistoryEntryAndNoOrderEvent() {
        long id = insert("PENDING_PAYMENT");

        service.handle(completed(id));

        Map<String, Object> entry = jdbc.queryForMap("SELECT from_status, to_status, actor_type, actor_id, note"
                + " FROM order_status_history WHERE order_id = ? AND from_status IS NOT NULL", id);
        assertThat(entry).containsEntry("from_status", "PENDING_PAYMENT")
                .containsEntry("to_status", "PENDING_CONFIRMATION").containsEntry("actor_type", "SYSTEM")
                .containsEntry("actor_id", null).containsEntry("note", "Đã thanh toán VNPay");
        assertThat(historyCount(id)).isEqualTo(2);
        // FR-103: không phát OrderConfirmed hay sự kiện nào khác cho bước đã trả
        assertThat(outbox(id)).isEmpty();
    }

    @Test
    void anIpnThatArrivesAfterTheDeadlineButBeforeTheSweepIsStillApplied() {
        long id = fixtures.insert(PaymentOrderFixtures.order().status("PENDING_PAYMENT").createdAt(T0)
                .paymentDeadline(NOW.minusSeconds(300)));

        service.handle(completed(id));

        assertThat(row(id)).containsEntry("status", "PENDING_CONFIRMATION").containsEntry("payment_status", "PAID");
        assertThat(instant(id, "confirm_deadline")).isEqualTo(NOW.plusSeconds(7 * 60));
        assertThat(outbox(id)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"CANCELLED", "PENDING_CONFIRMATION", "CONFIRMED", "PREPARING", "DELIVERING", "COMPLETED"})
    void paymentCompletedDoesNotChangeAnOrderThatIsNoLongerPendingPayment(String status) {
        long id = insert(status);
        Map<String, Object> before = row(id);

        service.handle(completed(id));

        assertThat(row(id)).isEqualTo(before);
        assertThat(historyCount(id)).isEqualTo(1);
        assertThat(outbox(id)).isEmpty();
    }

    @Test
    void aCancelledOrderIsNotBroughtBackToLife() {
        long id = fixtures.insert(PaymentOrderFixtures.order().status("CANCELLED").cancelReason("PAYMENT_TIMEOUT")
                .createdAt(T0));

        service.handle(completed(id));

        assertThat(row(id)).containsEntry("status", "CANCELLED").containsEntry("cancel_reason", "PAYMENT_TIMEOUT")
                .containsEntry("payment_status", "UNPAID").containsEntry("paid_at", null);
    }

    @Test
    void theSameEventDeliveredAgainDoesNothingMore() {
        long id = insert("PENDING_PAYMENT");
        EventEnvelope event = completed(id);

        service.handle(event);
        Map<String, Object> afterFirst = row(id);
        service.handle(event);

        assertThat(row(id)).isEqualTo(afterFirst);
        assertThat(historyCount(id)).isEqualTo(2);
    }

    // ------------------------------------------------------------------ PaymentFailed

    @Test
    void paymentFailedCancelsAPendingPaymentOrderWithReasonPaymentFailed() {
        long id = insert("PENDING_PAYMENT");

        service.handle(failed(id));

        assertThat(row(id)).containsEntry("status", "CANCELLED").containsEntry("cancel_reason", "PAYMENT_FAILED")
                .containsEntry("payment_status", "UNPAID").containsEntry("version", 1)
                .containsEntry("paid_at", null);
        assertThat(instant(id, "cancelled_at")).isEqualTo(NOW);
        Map<String, Object> entry = jdbc.queryForMap("SELECT from_status, to_status, actor_type, actor_id"
                + " FROM order_status_history WHERE order_id = ? AND from_status IS NOT NULL", id);
        assertThat(entry).containsEntry("from_status", "PENDING_PAYMENT").containsEntry("to_status", "CANCELLED")
                .containsEntry("actor_type", "SYSTEM").containsEntry("actor_id", null);
    }

    @Test
    void paymentFailedWritesOneOrderCancelledEventWithPaymentStatusUnpaid() {
        long id = insert("PENDING_PAYMENT");

        service.handle(failed(id));

        List<Map<String, Object>> events = outbox(id);
        assertThat(events).hasSize(1);
        assertThat(events.get(0).get("event_type")).isEqualTo("OrderCancelled");
        var payload = JSON.readTree((String) events.get(0).get("payload"));
        assertThat(payload.get("cancelReason").asString()).isEqualTo("PAYMENT_FAILED");
        assertThat(payload.get("paymentStatus").asString()).isEqualTo("UNPAID");
        assertThat(payload.get("paymentMethod").asString()).isEqualTo("VNPAY");
        assertThat(payload.get("status").asString()).isEqualTo("CANCELLED");
    }

    @ParameterizedTest
    @ValueSource(strings = {"CANCELLED", "PENDING_CONFIRMATION", "CONFIRMED", "COMPLETED"})
    void paymentFailedDoesNotChangeAnOrderThatIsNoLongerPendingPayment(String status) {
        long id = insert(status);
        Map<String, Object> before = row(id);

        service.handle(failed(id));

        assertThat(row(id)).isEqualTo(before);
        assertThat(outbox(id)).isEmpty();
    }

    @Test
    void paymentFailedDeliveredTwiceCancelsOnceAndWritesOneEvent() {
        long id = insert("PENDING_PAYMENT");
        EventEnvelope event = failed(id);

        service.handle(event);
        service.handle(event);

        assertThat(row(id)).containsEntry("version", 1);
        assertThat(outbox(id)).hasSize(1);
        assertThat(historyCount(id)).isEqualTo(2);
    }

    // ------------------------------------------------------------------ dữ liệu sai hoặc thiếu

    @Test
    void anOrderThatDoesNotExistIsIgnoredWithAWarning() {
        long missing = 987_654_321L;

        service.handle(completed(missing));
        service.handle(failed(missing));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM orders", Integer.class)).isZero();
        assertThat(warnings()).hasSize(2);
        assertThat(warnings().get(0).getFormattedMessage()).contains(Long.toString(missing));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-5", "1.5", "\"61\"", "null", "true", "[]"})
    void anOrderIdThatIsNotAPositiveIntegerIsABrokenMessage(String orderIdJson) {
        EventEnvelope event = event("PaymentCompleted", UUID.randomUUID(), orderIdJson,
                ",\"paidAt\":\"" + PAID_AT + "\"");

        assertThatThrownBy(() -> service.handle(event)).isInstanceOf(InvalidEventException.class);
    }

    @Test
    void aMissingOrderIdIsABrokenMessage() {
        EventEnvelope event = EventEnvelope.parse("payment-events",
                "{\"eventId\":\"" + UUID.randomUUID() + "\",\"eventType\":\"PaymentFailed\",\"amount\":1}", JSON);

        assertThatThrownBy(() -> service.handle(event)).isInstanceOf(InvalidEventException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {",\"paidAt\":null", ",\"paidAt\":\"hôm qua\"", ",\"paidAt\":\"\"", ",\"paidAt\":12345", ""})
    void aMissingOrInvalidPaidAtIsABrokenMessageAndTheOrderIsNotChanged(String extra) {
        long id = insert("PENDING_PAYMENT");
        EventEnvelope event = event("PaymentCompleted", UUID.randomUUID(), Long.toString(id), extra);
        Map<String, Object> before = row(id);

        assertThatThrownBy(() -> service.handle(event)).isInstanceOf(InvalidEventException.class);

        assertThat(row(id)).isEqualTo(before);
    }

    @Test
    void anUnknownEventTypeIsIgnored() {
        long id = insert("PENDING_PAYMENT");
        Map<String, Object> before = row(id);

        service.handle(event("SomethingElse", UUID.randomUUID(), Long.toString(id), ""));

        assertThat(row(id)).isEqualTo(before);
        assertThat(warnings()).isEmpty();
    }

    // ------------------------------------------------------------------ tranh chấp version

    @Test
    void aVersionChangedByAnotherPartyIsRetriedThreeTimesThenATransientError() {
        long id = insert("PENDING_PAYMENT");
        Map<String, Object> before = row(id);
        doReturn(0).when(orders).paymentCompleted(anyLong(), anyInt(), any(), any(), any());

        assertThatThrownBy(() -> service.handle(completed(id))).isInstanceOf(OrderUpdateConflictException.class);

        verify(orders, times(3)).paymentCompleted(anyLong(), anyInt(), any(), any(), any());
        assertThat(row(id)).isEqualTo(before);
    }

    // ------------------------------------------------------------------ câu UPDATE của PAYMENT_COMPLETED (T041)

    private int paymentCompletedUpdate(long id, int version) {
        return new TransactionTemplate(transactionManager).execute(status -> orders.paymentCompleted(id, version,
                PAID_AT, NOW.plusSeconds(420), NOW));
    }

    @Test
    void theUpdateChangesAllFourColumnsInOneStatementWhenStatusAndVersionMatch() {
        long id = insert("PENDING_PAYMENT");

        assertThat(paymentCompletedUpdate(id, 0)).isEqualTo(1);

        assertThat(row(id)).containsEntry("status", "PENDING_CONFIRMATION").containsEntry("payment_status", "PAID")
                .containsEntry("version", 1);
        assertThat(instant(id, "paid_at")).isEqualTo(PAID_AT);
        assertThat(instant(id, "confirm_deadline")).isEqualTo(NOW.plusSeconds(420));
    }

    @Test
    void theUpdateChangesNothingWhenTheStatusIsRightButTheVersionIsStale() {
        long id = fixtures.insert(PaymentOrderFixtures.order().status("PENDING_PAYMENT").createdAt(T0).version(3));
        Map<String, Object> before = row(id);

        assertThat(paymentCompletedUpdate(id, 2)).isZero();

        assertThat(row(id)).isEqualTo(before);
    }

    @Test
    void theUpdateChangesNothingWhenTheVersionIsRightButTheStatusIsCancelled() {
        long id = fixtures.insert(PaymentOrderFixtures.order().status("CANCELLED").createdAt(T0).version(1));
        Map<String, Object> before = row(id);

        assertThat(paymentCompletedUpdate(id, 1)).isZero();

        assertThat(row(id)).isEqualTo(before);
        assertThat(((Timestamp) row(id).get("updated_at")).toInstant()).isEqualTo(T0);
    }
}
