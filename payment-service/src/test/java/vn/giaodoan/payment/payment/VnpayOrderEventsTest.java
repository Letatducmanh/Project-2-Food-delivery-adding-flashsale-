package vn.giaodoan.payment.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.core.task.TaskExecutor;
import org.springframework.test.context.bean.override.convention.TestBean;
import vn.giaodoan.event.consumer.IdempotentEventProcessor;
import vn.giaodoan.event.consumer.InvalidEventException;
import vn.giaodoan.payment.event.OrderEventHandler;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.OrderEvents.Builder;
import vn.giaodoan.payment.support.PaymentIntegrationTest;
import vn.giaodoan.payment.support.VnpayFixtures;

/**
 * Quy tắc ghi {@code payments} của đơn VNPAY khi nhận {@code order-events} (FR-150–FR-153; research.md D152), gọi
 * {@link IdempotentEventProcessor} với {@link OrderEventHandler} thật, không qua Kafka. Bản ghi xuất phát chèn bằng JDBC.
 * {@code OrderCancelled} khi {@code payments} đã {@code PAID} tạo lệnh hoàn (chi tiết ở {@code VnpayCancelledPaidTest}).
 */
class VnpayOrderEventsTest extends PaymentIntegrationTest {

    private static final String TOPIC = "order-events";
    private static final Instant DEADLINE = OrderEvents.OCCURRED_AT.plusSeconds(600);

    @TestBean(name = "refundTaskExecutor")
    TaskExecutor refundTaskExecutor;

    static TaskExecutor refundTaskExecutor() {
        return new SyncTaskExecutor();
    }

    @Autowired
    IdempotentEventProcessor processor;

    @Autowired
    OrderEventHandler handler;

    private VnpayFixtures fixtures;

    @BeforeEach
    void fixtures() {
        fixtures = new VnpayFixtures(jdbc);
    }

    private void process(Builder event) {
        processor.process(TOPIC, event.json(), handler);
    }

    private static Builder created(long orderId) {
        return OrderEvents.event("OrderCreated", orderId).vnpay().set("paymentDeadline", DEADLINE.toString());
    }

    private static Builder cancelled(long orderId, String reason) {
        return OrderEvents.event("OrderCancelled", orderId).vnpay().set("cancelReason", reason);
    }

    private List<Map<String, Object>> rows(long orderId) {
        return jdbc.queryForList("SELECT * FROM payments WHERE order_id = ?", orderId);
    }

    private Map<String, Object> row(long orderId) {
        assertThat(rows(orderId)).as("số bản ghi của đơn " + orderId).hasSize(1);
        return rows(orderId).get(0);
    }

    private boolean processed(UUID eventId) {
        return jdbc.queryForObject("SELECT count(*) FROM processed_events WHERE event_id = ?", Integer.class,
                eventId) == 1;
    }

    private static Instant instant(Object value) {
        return value == null ? null : ((Timestamp) value).toInstant();
    }

    // ---- OrderCreated ----

    @Test
    void orderCreatedMakesAPendingVnpayPaymentWithTheDeadline() {
        long orderId = OrderEvents.newOrderId();
        Builder event = created(orderId);

        process(event);

        Map<String, Object> row = row(orderId);
        assertThat(row.get("method")).isEqualTo("VNPAY");
        assertThat(row.get("status")).isEqualTo("PENDING");
        assertThat(((Number) row.get("amount")).longValue()).isEqualTo(OrderEvents.TOTAL_AMOUNT);
        assertThat(((Number) row.get("customer_id")).longValue()).isEqualTo(OrderEvents.CUSTOMER_ID);
        assertThat(row.get("order_code")).isEqualTo(OrderEvents.orderCode(orderId));
        assertThat(instant(row.get("payment_deadline"))).isEqualTo(DEADLINE);
        assertThat(row.get("paid_at")).isNull();
        assertThat(((Number) row.get("version")).intValue()).isZero();
        assertThat(processed(event.eventId())).isTrue();
    }

    @Test
    void aSecondOrderCreatedOrARedeliveryCreatesNothingMore() {
        long orderId = OrderEvents.newOrderId();
        Builder first = created(orderId);
        process(first);
        long id = ((Number) row(orderId).get("id")).longValue();

        process(created(orderId).set("totalAmount", 999_000).set("paymentDeadline", DEADLINE.plusSeconds(60).toString()));
        processor.process(TOPIC, first.json(), handler);

        Map<String, Object> row = row(orderId);
        assertThat(((Number) row.get("id")).longValue()).isEqualTo(id);
        assertThat(((Number) row.get("amount")).longValue()).isEqualTo(OrderEvents.TOTAL_AMOUNT);
        assertThat(instant(row.get("payment_deadline"))).isEqualTo(DEADLINE);
        assertThat(((Number) row.get("version")).intValue()).isZero();
    }

    @ParameterizedTest(name = "OrderCreated khi {0} giữ nguyên")
    @ValueSource(strings = {"PAID", "FAILED", "CANCELLED", "REFUNDED"})
    void orderCreatedArrivingLateLeavesAnExistingRecordAlone(String status) {
        long orderId = OrderEvents.newOrderId();
        fixtures.payment(orderId, status, null);

        process(created(orderId));

        Map<String, Object> row = row(orderId);
        assertThat(row.get("status")).isEqualTo(status);
        assertThat(row.get("payment_deadline")).isNull();
        assertThat(((Number) row.get("version")).intValue()).isZero();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidCreated")
    void orderCreatedWithoutAUsablePaymentDeadlineIsInvalid(String name, UnaryOperator<Builder> change) {
        Builder event = change.apply(created(OrderEvents.newOrderId()));

        assertThatThrownBy(() -> process(event)).isInstanceOf(InvalidEventException.class);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM payments", Integer.class)).isZero();
        assertThat(processed(event.eventId())).isFalse();
    }

    static Stream<Arguments> invalidCreated() {
        return Stream.of(
                Arguments.of("thiếu paymentDeadline", (UnaryOperator<Builder>) b -> b.remove("paymentDeadline")),
                Arguments.of("paymentDeadline sai dạng",
                        (UnaryOperator<Builder>) b -> b.set("paymentDeadline", "mười phút nữa")),
                Arguments.of("thiếu totalAmount", (UnaryOperator<Builder>) b -> b.remove("totalAmount")),
                Arguments.of("thiếu orderCode", (UnaryOperator<Builder>) b -> b.remove("orderCode")));
    }

    @Test
    void aNullPaymentDeadlineIsInvalidForVnpay() {
        long orderId = OrderEvents.newOrderId();
        Builder event = OrderEvents.event("OrderCreated", orderId).vnpay();

        assertThatThrownBy(() -> process(event)).isInstanceOf(InvalidEventException.class);
        assertThat(rows(orderId)).isEmpty();
    }

    // ---- OrderCancelled ----

    @Test
    void orderCancelledWithNoRecordMakesACancelledRecordWithoutADeadline() {
        long orderId = OrderEvents.newOrderId();
        Builder event = cancelled(orderId, "PAYMENT_TIMEOUT");

        process(event);

        Map<String, Object> row = row(orderId);
        assertThat(row.get("method")).isEqualTo("VNPAY");
        assertThat(row.get("status")).isEqualTo("CANCELLED");
        assertThat(row.get("payment_deadline")).isNull();
        assertThat(((Number) row.get("amount")).longValue()).isEqualTo(OrderEvents.TOTAL_AMOUNT);
        assertThat(processed(event.eventId())).isTrue();
    }

    @Test
    void orderCancelledOnAPendingRecordCancelsItAndRaisesTheVersion() {
        long orderId = OrderEvents.newOrderId();
        fixtures.payment(orderId, "PENDING", DEADLINE);

        process(cancelled(orderId, "CUSTOMER_CANCELLED"));

        Map<String, Object> row = row(orderId);
        assertThat(row.get("status")).isEqualTo("CANCELLED");
        assertThat(((Number) row.get("version")).intValue()).isEqualTo(1);
        assertThat(instant(row.get("payment_deadline"))).isEqualTo(DEADLINE);
    }

    @ParameterizedTest(name = "OrderCancelled khi {0} không làm gì")
    @ValueSource(strings = {"FAILED", "CANCELLED", "REFUNDED"})
    void orderCancelledOnAnEndedRecordDoesNothing(String status) {
        long orderId = OrderEvents.newOrderId();
        fixtures.payment(orderId, status, null);
        Builder event = cancelled(orderId, "RESTAURANT_REJECTED");

        process(event);

        Map<String, Object> row = row(orderId);
        assertThat(row.get("status")).isEqualTo(status);
        assertThat(((Number) row.get("version")).intValue()).isZero();
        assertThat(processed(event.eventId())).isTrue();
    }

    @Test
    void orderCancelledOnAPaidRecordRequestsARefundAndMarksTheEventProcessed() {
        long orderId = OrderEvents.newOrderId();
        long paymentId = fixtures.payment(orderId, "PAID", DEADLINE);
        fixtures.transaction(paymentId, "SUCCESS");
        Builder event = cancelled(orderId, "CUSTOMER_CANCELLED");

        process(event);

        assertThat(processed(event.eventId())).isTrue();
        assertThat(jdbc.queryForObject("SELECT reason FROM refunds WHERE payment_id = ?", String.class, paymentId))
                .isEqualTo("CUSTOMER_CANCELLED");
        // refundTaskExecutor đồng bộ và cổng giả nhận: lệnh hoàn đã xong ngay sau commit
        assertThat(row(orderId).get("status")).isEqualTo("REFUNDED");
    }

    @ParameterizedTest(name = "cancelReason {0} → thông điệp hỏng")
    @ValueSource(strings = {"", "KHONG_CO", "customer_cancelled"})
    void orderCancelledWithAnUnknownReasonIsInvalid(String reason) {
        long orderId = OrderEvents.newOrderId();
        Builder event = cancelled(orderId, reason);

        assertThatThrownBy(() -> process(event)).isInstanceOf(InvalidEventException.class);

        assertThat(rows(orderId)).isEmpty();
        assertThat(processed(event.eventId())).isFalse();
    }

    @Test
    void orderCancelledWithoutAReasonIsInvalidEvenWhenARecordExists() {
        long orderId = OrderEvents.newOrderId();
        fixtures.payment(orderId, "PENDING", DEADLINE);
        Builder event = OrderEvents.event("OrderCancelled", orderId).vnpay().remove("cancelReason");

        assertThatThrownBy(() -> process(event)).isInstanceOf(InvalidEventException.class);

        assertThat(row(orderId).get("status")).isEqualTo("PENDING");
    }

    @ParameterizedTest(name = "lý do {0} hợp lệ")
    @ValueSource(strings = {"CUSTOMER_CANCELLED", "RESTAURANT_REJECTED", "CONFIRMATION_TIMEOUT", "PAYMENT_TIMEOUT",
            "PAYMENT_FAILED"})
    void everyOrderCancelReasonIsAccepted(String reason) {
        long orderId = OrderEvents.newOrderId();
        fixtures.payment(orderId, "PENDING", DEADLINE);

        process(cancelled(orderId, reason));

        assertThat(row(orderId).get("status")).isEqualTo("CANCELLED");
    }

    /** F4: quyết định theo {@code payments}, không đọc {@code OrderCancelled.paymentStatus}. */
    @Test
    void thePaymentStatusInsideOrderCancelledIsNotUsed() {
        long pending = OrderEvents.newOrderId();
        fixtures.payment(pending, "PENDING", DEADLINE);
        process(cancelled(pending, "CUSTOMER_CANCELLED").set("paymentStatus", "PAID"));
        assertThat(row(pending).get("status")).isEqualTo("CANCELLED");

        long paid = OrderEvents.newOrderId();
        long paymentId = fixtures.payment(paid, "PAID", DEADLINE);
        fixtures.transaction(paymentId, "SUCCESS");
        process(cancelled(paid, "CUSTOMER_CANCELLED").set("paymentStatus", "UNPAID"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM refunds WHERE payment_id = ?", Integer.class, paymentId))
                .isEqualTo(1);
    }

    @Test
    void aRedeliveredOrderCancelledIsIgnored() {
        long orderId = OrderEvents.newOrderId();
        fixtures.payment(orderId, "PENDING", DEADLINE);
        Builder event = cancelled(orderId, "CUSTOMER_CANCELLED");

        process(event);
        processor.process(TOPIC, event.json(), handler);

        assertThat(((Number) row(orderId).get("version")).intValue()).isEqualTo(1);
    }

    // ---- Các loại sự kiện không đổi dữ liệu (FR-151) ----

    @ParameterizedTest(name = "{0} không đổi dữ liệu, chỉ đánh dấu đã xử lý")
    @ValueSource(strings = {"OrderCompleted", "OrderConfirmed", "OrderDelivering"})
    void otherEventsOfAVnpayOrderChangeNoData(String eventType) {
        long withRecord = OrderEvents.newOrderId();
        fixtures.payment(withRecord, "PAID", DEADLINE);
        long withoutRecord = OrderEvents.newOrderId();
        Builder first = OrderEvents.event(eventType, withRecord).vnpay();
        Builder second = OrderEvents.event(eventType, withoutRecord).vnpay();

        process(first);
        process(second);

        assertThat(row(withRecord).get("status")).isEqualTo("PAID");
        assertThat(((Number) row(withRecord).get("version")).intValue()).isZero();
        assertThat(rows(withoutRecord)).isEmpty();
        assertThat(processed(first.eventId())).isTrue();
        assertThat(processed(second.eventId())).isTrue();
    }

    @Test
    void theHandlerPicksTheServiceByPaymentMethod() {
        long cod = OrderEvents.newOrderId();
        long vnpay = OrderEvents.newOrderId();

        process(OrderEvents.event("OrderCreated", cod));
        process(created(vnpay));

        assertThat(row(cod).get("method")).isEqualTo("COD");
        assertThat(row(cod).get("payment_deadline")).isNull();
        assertThat(row(vnpay).get("method")).isEqualTo("VNPAY");
    }
}
