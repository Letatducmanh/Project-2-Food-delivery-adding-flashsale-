package vn.giaodoan.payment.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import vn.giaodoan.event.consumer.IdempotentEventProcessor;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.OrderEvents.Builder;
import vn.giaodoan.payment.support.PaymentIntegrationTest;
import vn.giaodoan.payment.support.VnpayFixtures;

/**
 * Sự kiện của đơn Flash Sale (có {@code reservationId}) đi đúng nhánh VNPay của 011, kể cả hoàn tiền (tính năng 015, T022;
 * FR-110, research.md D224). Mỗi ca chạy song song một đơn VNPay thường rồi so hai bản ghi. Mã chính không đổi.
 */
class FlashSaleOrderEventsTest extends PaymentIntegrationTest {

    private static final Instant DEADLINE = Instant.parse("2026-12-09T03:20:30Z");

    @Autowired
    IdempotentEventProcessor processor;

    @Autowired
    OrderEventHandler handler;

    private final long flashSale = OrderEvents.newOrderId();
    private final long ordinary = OrderEvents.newOrderId();

    private static Builder vnpay(String type, long orderId) {
        return OrderEvents.event(type, orderId).vnpay();
    }

    private static Builder flashSale(Builder event) {
        return event.set("orderType", "FLASH_SALE").set("reservationId", UUID.randomUUID().toString());
    }

    private void deliver(Builder event) {
        processor.process("order-events", event.json(), handler);
    }

    private void createBoth() {
        for (long orderId : new long[] {flashSale, ordinary}) {
            Builder created = vnpay("OrderCreated", orderId).set("status", "PENDING_PAYMENT")
                    .set("paymentDeadline", DEADLINE.toString()).remove("confirmDeadline");
            deliver(orderId == flashSale ? flashSale(created) : created);
        }
    }

    private void cancelBoth(String reason, String paymentStatus) {
        for (long orderId : new long[] {flashSale, ordinary}) {
            Builder cancelled = vnpay("OrderCancelled", orderId).set("cancelReason", reason)
                    .set("paymentStatus", paymentStatus);
            deliver(orderId == flashSale ? flashSale(cancelled) : cancelled);
        }
    }

    private Map<String, Object> payment(long orderId) {
        return jdbc.queryForMap("SELECT method, status, amount, customer_id, payment_deadline, paid_at FROM payments"
                + " WHERE order_id = ?", orderId);
    }

    private List<String> refundReasons(long orderId) {
        return jdbc.queryForList("SELECT r.reason FROM refunds r JOIN payments p ON p.id = r.payment_id"
                + " WHERE p.order_id = ?", String.class, orderId);
    }

    @Test
    void orderCreatedMakesAPendingVnpayPaymentWithTheReservationDeadline() {
        createBoth();

        assertThat(payment(flashSale)).containsEntry("method", "VNPAY").containsEntry("status", "PENDING")
                .containsEntry("payment_deadline", Timestamp.from(DEADLINE))
                .isEqualTo(payment(ordinary));
    }

    @Test
    void orderCancelledBeforePaymentCancelsThePayment() {
        createBoth();

        cancelBoth("PAYMENT_TIMEOUT", "UNPAID");

        assertThat(payment(flashSale)).containsEntry("status", "CANCELLED").isEqualTo(payment(ordinary));
        assertThat(refundReasons(flashSale)).isEmpty();
    }

    @Test
    void orderCancelledAfterPaymentRequestsARefund() {
        createBoth();
        VnpayFixtures fixtures = new VnpayFixtures(jdbc);
        for (long orderId : new long[] {flashSale, ordinary}) {
            long paymentId = jdbc.queryForObject("SELECT id FROM payments WHERE order_id = ?", Long.class, orderId);
            jdbc.update("UPDATE payments SET status = 'PAID', paid_at = ? WHERE id = ?",
                    Timestamp.from(VnpayFixtures.PAID_AT), paymentId);
            fixtures.transaction(paymentId, "SUCCESS", OrderEvents.TOTAL_AMOUNT);
        }

        cancelBoth("CUSTOMER_CANCELLED", "PAID");

        assertThat(refundReasons(flashSale)).hasSize(1).isEqualTo(refundReasons(ordinary));
    }
}
