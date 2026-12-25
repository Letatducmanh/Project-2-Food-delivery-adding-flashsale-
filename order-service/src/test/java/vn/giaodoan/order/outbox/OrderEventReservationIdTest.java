package vn.giaodoan.order.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.databind.JsonNode;

import vn.giaodoan.order.order.CancelReason;
import vn.giaodoan.order.order.Order;
import vn.giaodoan.order.order.OrderPricing;
import vn.giaodoan.order.order.OrderRepository;
import vn.giaodoan.order.order.OrderStatus;
import vn.giaodoan.order.order.PaymentStatus;
import vn.giaodoan.order.support.OrderIntegrationTest;

/**
 * Mã giữ chỗ trong {@code order-events} (tính năng 015, T005; research.md D224; FR-120, FR-404; contracts/order-events-delta.md):
 * cả năm loại sự kiện của đơn Flash Sale có {@code reservationId}; đơn thường có ĐÚNG tập khóa của hợp đồng 008, không có
 * khóa {@code reservationId}, kể cả với giá trị {@code null}.
 */
class OrderEventReservationIdTest extends OrderIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");
    private static final Order.Delivery DELIVERY = new Order.Delivery("Nguyễn Văn A", "0901234567", "12 Lê Lợi",
            "Bến Nghé", "TP. Hồ Chí Minh", null);
    private static final List<String> COMMON = List.of("eventId", "eventType", "occurredAt", "orderId", "orderCode",
            "orderType", "customerId", "restaurantId", "merchantId", "paymentMethod", "totalAmount", "status");

    @Autowired
    private OrderRepository orders;

    @Autowired
    private OrderEventWriter events;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate transaction;

    @BeforeEach
    void template() {
        transaction = new TransactionTemplate(transactionManager);
    }

    private static OrderPricing pricing() {
        return OrderPricing.of(List.of(new OrderPricing.Line(30_000, 2)), 15_000);
    }

    /** Ghi đủ năm sự kiện của đơn (đọc lại từ database như đường đổi trạng thái thật). */
    private void writeAllFive(Order saved) {
        transaction.executeWithoutResult(status -> events.writeCreated(saved));
        Order read = orders.findById(saved.getId()).orElseThrow();
        transaction.executeWithoutResult(status -> {
            events.writeTransition(OrderEventWriter.CONFIRMED, read, OrderStatus.CONFIRMED, null,
                    PaymentStatus.PAID, NOW);
            events.writeTransition(OrderEventWriter.DELIVERING, read, OrderStatus.DELIVERING, null,
                    PaymentStatus.PAID, NOW);
            events.writeTransition(OrderEventWriter.COMPLETED, read, OrderStatus.COMPLETED, null,
                    PaymentStatus.PAID, NOW);
            events.writeTransition(OrderEventWriter.CANCELLED, read, OrderStatus.CANCELLED,
                    CancelReason.PAYMENT_TIMEOUT, PaymentStatus.UNPAID, NOW);
        });
    }

    private JsonNode payload(long orderId, String eventType) {
        return JSON.readTree(jdbc.queryForObject(
                "SELECT payload::text FROM outbox_events WHERE aggregate_id = ? AND event_type = ?", String.class,
                Long.toString(orderId), eventType));
    }

    private static List<String> keys(JsonNode node) {
        return new ArrayList<>(node.propertyNames());
    }

    private static List<String> contractKeys(String eventType) {
        List<String> keys = new ArrayList<>(COMMON);
        switch (eventType) {
            case OrderEventWriter.CREATED -> keys.addAll(List.of("confirmDeadline", "paymentDeadline"));
            case OrderEventWriter.COMPLETED -> keys.add("paymentStatus");
            case OrderEventWriter.CANCELLED -> keys.addAll(List.of("cancelReason", "paymentStatus"));
            default -> {
            }
        }
        return keys;
    }

    private static final List<String> TYPES = List.of(OrderEventWriter.CREATED, OrderEventWriter.CONFIRMED,
            OrderEventWriter.DELIVERING, OrderEventWriter.COMPLETED, OrderEventWriter.CANCELLED);

    @Test
    void everyEventOfAFlashSaleOrderCarriesTheReservationId() {
        UUID reservationId = UUID.randomUUID();
        Order saved = orders.saveAndFlush(Order.newFlashSale("DH2612250001", 501, 144, "Quán A", 77, DELIVERY,
                pricing(), NOW, NOW.plusSeconds(300), reservationId));

        writeAllFive(saved);

        for (String type : TYPES) {
            JsonNode payload = payload(saved.getId(), type);
            List<String> expected = contractKeys(type);
            expected.add("reservationId");
            assertThat(keys(payload)).as(type).containsExactlyInAnyOrderElementsOf(expected);
            assertThat(payload.get("reservationId").asString()).as(type).isEqualTo(reservationId.toString());
            assertThat(payload.get("orderType").asString()).as(type).isEqualTo("FLASH_SALE");
        }
    }

    @Test
    void everyEventOfAnOrdinaryOrderHasExactlyTheKeysOfContract008() {
        Order saved = orders.saveAndFlush(Order.newCod("DH2612250002", 501, 144, "Quán A", 77, DELIVERY, pricing(),
                NOW, NOW.plusSeconds(420), "key-1", "fingerprint-1"));

        writeAllFive(saved);

        for (String type : TYPES) {
            assertThat(keys(payload(saved.getId(), type))).as(type)
                    .containsExactlyInAnyOrderElementsOf(contractKeys(type));
        }
    }
}
