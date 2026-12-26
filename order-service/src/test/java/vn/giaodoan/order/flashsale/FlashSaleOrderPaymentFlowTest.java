package vn.giaodoan.order.flashsale;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import tools.jackson.databind.JsonNode;

import vn.giaodoan.event.consumer.IdempotentEventProcessor;
import vn.giaodoan.order.event.PaymentEventHandler;
import vn.giaodoan.order.expiry.OrderExpiryService;
import vn.giaodoan.order.support.FlashSaleEventFixtures;
import vn.giaodoan.order.support.OrderIntegrationTest;
import vn.giaodoan.order.support.PaymentOrderFixtures;

/**
 * Đơn Flash Sale đi đúng luồng thanh toán của 011 (tính năng 015, T019; US1-14; FR-110): mỗi kịch bản chạy trên một đơn
 * Flash Sale và một đơn VNPay thường cùng hạn, rồi so trạng thái của hai đơn.
 */
class FlashSaleOrderPaymentFlowTest extends OrderIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");
    private static final Instant EXPIRES = Instant.parse("2026-12-25T10:05:00Z");

    @Autowired
    private FlashSaleOrderService service;
    @Autowired
    private IdempotentEventProcessor processor;
    @Autowired
    private PaymentEventHandler payments;
    @Autowired
    private OrderExpiryService expiry;

    private long flashSale;
    private long ordinary;
    private UUID reservationId;

    @BeforeEach
    void twoOrders() {
        clock.setInstant(NOW);
        RESTAURANT.putOpenRestaurant(144, "Quán Cơm Tấm Ba Ghiền", 77, 15_000)
                .putSellableDish(901, 144, "Cơm tấm sườn bì chả", 50_000);
        FlashSaleEventFixtures event = FlashSaleEventFixtures.reserved();
        reservationId = event.reservationId();
        service.process(FlashSaleEventFixtures.TOPIC, event.json());
        flashSale = jdbc.queryForObject("SELECT id FROM orders WHERE flash_sale_reservation_id = ?", Long.class,
                reservationId);
        ordinary = new PaymentOrderFixtures(jdbc)
                .insert(PaymentOrderFixtures.order().createdAt(NOW).paymentDeadline(EXPIRES));
    }

    private void payment(String type, long orderId) {
        String paidAt = "PaymentCompleted".equals(type) ? ",\"paidAt\":\"" + clock.instant() + "\"" : "";
        processor.process("payment-events", "{\"eventId\":\"" + UUID.randomUUID() + "\",\"eventType\":\"" + type
                + "\",\"orderId\":" + orderId + paidAt + "}", payments);
    }

    private Map<String, Object> state(long orderId) {
        return jdbc.queryForMap("SELECT status, payment_status, cancel_reason, paid_at, confirm_deadline,"
                + " cancelled_at FROM orders WHERE id = ?", orderId);
    }

    private JsonNode cancelledEvent(long orderId) {
        List<String> payloads = jdbc.queryForList("SELECT payload::text FROM outbox_events"
                + " WHERE aggregate_id = ? AND event_type = 'OrderCancelled'", String.class, Long.toString(orderId));
        assertThat(payloads).hasSize(1);
        return JSON.readTree(payloads.get(0));
    }

    private void assertSameState(String status, String cancelReason) {
        assertThat(state(flashSale)).containsEntry("status", status).containsEntry("cancel_reason", cancelReason)
                .isEqualTo(state(ordinary));
    }

    private void assertCancelledEventHasTheReservationIdOnlyForTheFlashSaleOrder() {
        assertThat(cancelledEvent(flashSale).get("reservationId").asString()).isEqualTo(reservationId.toString());
        assertThat(cancelledEvent(ordinary).has("reservationId")).isFalse();
    }

    @Test
    void paymentCompletedInTimeSendsTheOrderToTheRestaurant() {
        clock.setInstant(NOW.plusSeconds(60));

        payment("PaymentCompleted", flashSale);
        payment("PaymentCompleted", ordinary);

        assertSameState("PENDING_CONFIRMATION", null);
        assertThat(state(flashSale)).containsEntry("payment_status", "PAID");
    }

    @Test
    void paymentFailedCancelsTheOrder() {
        payment("PaymentFailed", flashSale);
        payment("PaymentFailed", ordinary);

        assertSameState("CANCELLED", "PAYMENT_FAILED");
        assertCancelledEventHasTheReservationIdOnlyForTheFlashSaleOrder();
    }

    @Test
    void theUnpaidOrderIsCancelledAfterTheDeadlineAndTheGrace() {
        clock.setInstant(EXPIRES.plusSeconds(31));

        expiry.runOnce(clock.instant());

        assertSameState("CANCELLED", "PAYMENT_TIMEOUT");
        assertCancelledEventHasTheReservationIdOnlyForTheFlashSaleOrder();
    }

    @Test
    void theCustomerCancellingAfterPayingCancelsWithThePaidMoneyToRefund() {
        payment("PaymentCompleted", flashSale);
        payment("PaymentCompleted", ordinary);

        assertThat(postJson("/orders/" + flashSale + "/cancel", asCustomer(501), "{}").status()).isEqualTo(200);
        assertThat(postJson("/orders/" + ordinary + "/cancel", asCustomer(501), "{}").status()).isEqualTo(200);

        assertSameState("CANCELLED", "CUSTOMER_CANCELLED");
        assertCancelledEventHasTheReservationIdOnlyForTheFlashSaleOrder();
        assertThat(cancelledEvent(flashSale).get("paymentStatus").asString()).isEqualTo("PAID")
                .isEqualTo(cancelledEvent(ordinary).get("paymentStatus").asString());

        payment("PaymentRefunded", flashSale);
        payment("PaymentRefunded", ordinary);
        assertThat(state(flashSale)).containsEntry("payment_status", "REFUNDED").isEqualTo(state(ordinary));
    }
}
