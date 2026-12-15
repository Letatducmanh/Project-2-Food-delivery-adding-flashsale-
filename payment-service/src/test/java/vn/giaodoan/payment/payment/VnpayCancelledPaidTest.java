package vn.giaodoan.payment.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.core.task.TaskExecutor;
import org.springframework.test.context.bean.override.convention.TestBean;
import vn.giaodoan.event.consumer.IdempotentEventProcessor;
import vn.giaodoan.event.consumer.InvalidEventException;
import vn.giaodoan.payment.event.OrderEventHandler;
import vn.giaodoan.payment.gateway.MockPaymentGateway;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.OrderEvents.Builder;
import vn.giaodoan.payment.support.PaymentIntegrationTest;
import vn.giaodoan.payment.support.VnpayFixtures;

/**
 * {@code OrderCancelled} của đơn VNPAY đã trả (research.md D152; FR-210, FR-217, FR-218): tạo lệnh hoàn và kích hoạt sau
 * commit.
 */
class VnpayCancelledPaidTest extends PaymentIntegrationTest {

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

    @Autowired
    MockPaymentGateway gateway;

    private VnpayFixtures fixtures;
    private long orderId;

    @BeforeEach
    void setUp() {
        gateway.reset();
        fixtures = new VnpayFixtures(jdbc);
        orderId = OrderEvents.newOrderId();
    }

    private long paid() {
        long paymentId = fixtures.payment(orderId, "PAID", DEADLINE);
        fixtures.transaction(paymentId, "SUCCESS");
        return paymentId;
    }

    private Builder cancelled(String reason) {
        return OrderEvents.event("OrderCancelled", orderId).vnpay().set("cancelReason", reason);
    }

    private void process(Builder event) {
        processor.process("order-events", event.json(), handler);
    }

    private List<Map<String, Object>> refunds(long paymentId) {
        return jdbc.queryForList("SELECT reason, status FROM refunds WHERE payment_id = ?", paymentId);
    }

    @ParameterizedTest(name = "đơn đã trả bị hủy vì {0} → lệnh hoàn {1} chạy sau commit")
    @CsvSource({"CUSTOMER_CANCELLED,CUSTOMER_CANCELLED", "RESTAURANT_REJECTED,RESTAURANT_REJECTED",
            "CONFIRMATION_TIMEOUT,CONFIRMATION_TIMEOUT", "PAYMENT_TIMEOUT,LATE_PAYMENT",
            "PAYMENT_FAILED,LATE_PAYMENT"})
    void cancellingAPaidOrderRefundsIt(String cancelReason, String refundReason) {
        long paymentId = paid();

        process(cancelled(cancelReason));

        assertThat(refunds(paymentId)).containsExactly(Map.of("reason", refundReason, "status", "SUCCESS"));
        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo("REFUNDED");
        assertThat(jdbc.queryForList("SELECT event_type FROM outbox_events", String.class))
                .containsExactly("PaymentRefunded");
    }

    @Test
    void cancellingAnUnpaidOrderCreatesNoRefund() {
        long paymentId = fixtures.payment(orderId, "PENDING", DEADLINE);

        process(cancelled("CUSTOMER_CANCELLED"));

        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo("CANCELLED");
        assertThat(refunds(paymentId)).isEmpty();
        assertThat(gateway.refundCalls()).isZero();
    }

    @ParameterizedTest(name = "thanh toán {0}: giữ nguyên, không lệnh hoàn")
    @ValueSource(strings = {"FAILED", "CANCELLED", "REFUNDED"})
    void anEndedPaymentIsLeftAlone(String status) {
        long paymentId = fixtures.payment(orderId, status, DEADLINE);

        process(cancelled("RESTAURANT_REJECTED"));

        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo(status);
        assertThat(refunds(paymentId)).isEmpty();
        assertThat(gateway.refundCalls()).isZero();
    }

    @Test
    void anUnknownCancelReasonOnAPaidOrderIsInvalidAndRefundsNothing() {
        long paymentId = paid();

        assertThatThrownBy(() -> process(cancelled("KHONG_CO"))).isInstanceOf(InvalidEventException.class);

        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo("PAID");
        assertThat(refunds(paymentId)).isEmpty();
        assertThat(gateway.refundCalls()).isZero();
    }

    /** F4: quyết định theo {@code payments}, không đọc {@code OrderCancelled.paymentStatus}. */
    @Test
    void thePaymentStatusInsideTheEventIsNotUsed() {
        long paymentId = paid();

        process(cancelled("CUSTOMER_CANCELLED").set("paymentStatus", "UNPAID"));

        assertThat(refunds(paymentId)).hasSize(1);
    }

    @Test
    void cancellingACodOrderKeepsTheBehaviourOfFeature010() {
        long paymentId = fixtures.payment(orderId, OrderEvents.CUSTOMER_ID, "COD", "PENDING", null);

        process(OrderEvents.event("OrderCancelled", orderId));

        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo("CANCELLED");
        assertThat(refunds(paymentId)).isEmpty();
        assertThat(gateway.refundCalls()).isZero();
    }
}
