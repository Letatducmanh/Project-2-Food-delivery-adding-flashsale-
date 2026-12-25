package vn.giaodoan.order.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import vn.giaodoan.order.support.OrderIntegrationTest;

/**
 * Ánh xạ hai cột mà đơn Flash Sale dùng (tính năng 015, T004; research.md D228; FR-104, FR-105):
 * {@code orders.flash_sale_reservation_id} và {@code order_items.original_price}. Đơn thường vẫn ghi {@code NULL} ở cả hai.
 */
class FlashSaleOrderMappingTest extends OrderIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");
    private static final Order.Delivery DELIVERY = new Order.Delivery("Nguyễn Văn A", "0901234567", "12 Lê Lợi",
            "Bến Nghé", "TP. Hồ Chí Minh", null);

    @Autowired
    private OrderRepository orders;

    @Autowired
    private OrderItemRepository items;

    private static OrderPricing pricing() {
        return OrderPricing.of(List.of(new OrderPricing.Line(30_000, 2)), 15_000);
    }

    @Test
    void aFlashSaleOrderKeepsItsReservationIdAndItsItemKeepsTheOriginalPrice() {
        UUID reservationId = UUID.randomUUID();
        Order saved = orders.saveAndFlush(Order.newFlashSale("DH2612250001", 501, 144, "Quán A", 77, DELIVERY,
                pricing(), NOW, NOW.plusSeconds(300), reservationId));
        items.saveAndFlush(OrderItem.flashSale(saved.getId(), 901, "Cơm tấm", null, 30_000, 50_000, 2, 60_000));

        Order read = orders.findById(saved.getId()).orElseThrow();
        assertThat(read.getFlashSaleReservationId()).isEqualTo(reservationId);
        assertThat(read.getOrderType()).isEqualTo(OrderType.FLASH_SALE);
        assertThat(read.getPaymentMethod()).isEqualTo(PaymentMethod.VNPAY);
        assertThat(read.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(read.getPaymentStatus()).isEqualTo(PaymentStatus.UNPAID);
        assertThat(read.getPaymentDeadline()).isEqualTo(NOW.plusSeconds(300));
        assertThat(read.getConfirmDeadline()).isNull();
        Map<String, Object> row = jdbc.queryForMap("SELECT flash_sale_reservation_id, idempotency_key,"
                + " request_fingerprint FROM orders WHERE id = ?", saved.getId());
        assertThat(row.get("flash_sale_reservation_id")).isEqualTo(reservationId);
        assertThat(row.get("idempotency_key")).isNull();
        assertThat(row.get("request_fingerprint")).isNull();
        assertThat(jdbc.queryForObject("SELECT original_price FROM order_items WHERE order_id = ?", Long.class,
                saved.getId())).isEqualTo(50_000);
    }

    @Test
    void anOrdinaryOrderStillWritesNullInBothColumns() {
        Order saved = orders.saveAndFlush(Order.newCod("DH2612250002", 501, 144, "Quán A", 77, DELIVERY, pricing(),
                NOW, NOW.plusSeconds(420), "key-1", "fingerprint-1"));
        items.saveAndFlush(OrderItem.of(saved.getId(), 901, "Cơm tấm", null, 30_000, 2, null, 60_000));

        assertThat(saved.getFlashSaleReservationId()).isNull();
        assertThat(jdbc.queryForMap("SELECT flash_sale_reservation_id FROM orders WHERE id = ?", saved.getId())
                .get("flash_sale_reservation_id")).isNull();
        assertThat(jdbc.queryForMap("SELECT original_price FROM order_items WHERE order_id = ?", saved.getId())
                .get("original_price")).isNull();
    }

    @Test
    void theDatabaseRejectsAnOriginalPriceBelowTheUnitPrice() {
        Order saved = orders.saveAndFlush(Order.newFlashSale("DH2612250003", 501, 144, "Quán A", 77, DELIVERY,
                pricing(), NOW, NOW.plusSeconds(300), UUID.randomUUID()));

        assertThatThrownBy(() -> items.saveAndFlush(
                OrderItem.flashSale(saved.getId(), 901, "Cơm tấm", null, 30_000, 29_999, 2, 60_000)))
                        .isInstanceOf(DataIntegrityViolationException.class)
                        .hasStackTraceContaining("ck_order_items_price");
    }
}
