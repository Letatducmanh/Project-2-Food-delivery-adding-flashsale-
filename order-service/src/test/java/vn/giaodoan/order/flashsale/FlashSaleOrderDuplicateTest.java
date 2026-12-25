package vn.giaodoan.order.flashsale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import vn.giaodoan.order.support.FlashSaleEventFixtures;
import vn.giaodoan.order.support.OrderIntegrationTest;

/**
 * Một lượt giữ chỉ một đơn (tính năng 015, T009; US1-5, 6, US2-16; FR-101, FR-102, FR-210; D225, D227). Mọi ca đếm TOÀN
 * BỘ bảng {@code orders}, không lọc theo mã giữ chỗ.
 */
class FlashSaleOrderDuplicateTest extends OrderIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");
    private static final String TOPIC = FlashSaleEventFixtures.TOPIC;
    private static final String CODE_KEY = "order:code-seq:261225";

    @Autowired
    private FlashSaleOrderService service;

    @Autowired
    private DataSource dataSource;

    @BeforeEach
    void restaurant() {
        clock.setInstant(NOW);
        RESTAURANT.putOpenRestaurant(144, "Quán Cơm Tấm Ba Ghiền", 77, 15_000)
                .putSellableDish(901, 144, "Cơm tấm sườn bì chả", 50_000);
    }

    private long orders() {
        return jdbc.queryForObject("SELECT count(*) FROM orders", Long.class);
    }

    private long outbox() {
        return jdbc.queryForObject("SELECT count(*) FROM outbox_events", Long.class);
    }

    private long processed(FlashSaleEventFixtures event) {
        return jdbc.queryForObject("SELECT count(*) FROM processed_events WHERE event_id = ?", Long.class,
                event.eventId());
    }

    private void deliver(FlashSaleEventFixtures event) {
        assertThatCode(() -> service.process(TOPIC, event.json())).doesNotThrowAnyException();
    }

    @Test
    void theSameEventDeliveredAgainMakesNoSecondOrderAndIsNotAnError() {
        FlashSaleEventFixtures event = FlashSaleEventFixtures.reserved();

        deliver(event);
        deliver(event);
        deliver(event);

        assertThat(orders()).isEqualTo(1);
        assertThat(outbox()).isEqualTo(1);
    }

    @Test
    void anotherEventIdForTheSameReservationMakesNoSecondOrderAndCostsNothing() {
        FlashSaleEventFixtures first = FlashSaleEventFixtures.reserved();
        deliver(first);
        int lookups = RESTAURANT.requestCount();
        String codes = redis("GET", CODE_KEY);

        deliver(first.withNewEventId());

        assertThat(orders()).isEqualTo(1);
        assertThat(outbox()).isEqualTo(1);
        assertThat(RESTAURANT.requestCount()).as("sự kiện trùng không gọi order-lookup").isEqualTo(lookups);
        assertThat(redis("GET", CODE_KEY)).as("sự kiện trùng không tốn mã đơn").isEqualTo(codes);
    }

    /**
     * Ca đua: một kết nối riêng giữ một đơn cùng mã giữ chỗ CHƯA commit, nên lượt tra của service không thấy và lệnh chèn
     * của service chờ ở {@code uq_orders_reservation}. Commit ngay khi PostgreSQL cho thấy service đang chờ khóa.
     */
    @Test
    void anOrderForTheSameReservationCommittedByAnotherWriterDuringTheInsertIsSkipped() throws Exception {
        FlashSaleEventFixtures event = FlashSaleEventFixtures.reserved();
        try (Connection other = dataSource.getConnection()) {
            other.setAutoCommit(false);
            insertFlashSaleOrder(other, event.reservationId());
            CompletableFuture<Void> running = CompletableFuture
                    .runAsync(() -> service.process(TOPIC, event.json()));
            awaitLockWaiter();
            other.commit();

            assertThatCode(() -> running.get(10, TimeUnit.SECONDS)).doesNotThrowAnyException();
        }
        assertThat(orders()).isEqualTo(1);
        assertThat(outbox()).isZero();
        assertThat(processed(event)).as("có dấu đã xử lý").isEqualTo(1);
    }

    private void awaitLockWaiter() throws InterruptedException {
        long limit = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (System.nanoTime() < limit) {
            Long waiting = jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity"
                    + " WHERE datname = current_database() AND wait_event_type = 'Lock'", Long.class);
            if (waiting != null && waiting > 0) {
                return;
            }
            Thread.sleep(10);
        }
        throw new AssertionError("service không chờ khóa");
    }

    private static void insertFlashSaleOrder(Connection connection, UUID reservationId) throws Exception {
        try (PreparedStatement insert = connection.prepareStatement("INSERT INTO orders (order_code, customer_id,"
                + " restaurant_id, restaurant_name, merchant_id, order_type, flash_sale_reservation_id,"
                + " payment_method, status, recipient_name, recipient_phone, delivery_street, delivery_ward,"
                + " delivery_province, subtotal, shipping_fee, total_amount, payment_deadline)"
                + " VALUES ('DH0000000001', 501, 144, 'Q', 77, 'FLASH_SALE', ?, 'VNPAY', 'PENDING_PAYMENT', 'A',"
                + " '0900000000', 's', 'w', 'p', 60000, 15000, 75000, ?)")) {
            insert.setObject(1, reservationId);
            insert.setTimestamp(2, Timestamp.from(NOW.plusSeconds(300)));
            insert.executeUpdate();
        }
    }

    /** Đơn thường đã chiếm mã {@code DH261225} + số thứ tự {@code n}. */
    private void occupyCode(int n) {
        jdbc.update("INSERT INTO orders (order_code, customer_id, restaurant_id, restaurant_name, merchant_id,"
                + " payment_method, status, recipient_name, recipient_phone, delivery_street, delivery_ward,"
                + " delivery_province, subtotal, total_amount) VALUES (?, 9, 144, 'Q', 77, 'COD',"
                + " 'PENDING_CONFIRMATION', 'A', '0900000000', 's', 'w', 'p', 1000, 1000)",
                "DH261225" + String.format("%04d", n));
    }

    @Test
    void aDuplicateOrderCodeGetsANewCodeAtMostThreeTimes() {
        occupyCode(1);
        occupyCode(2);
        occupyCode(3);
        FlashSaleEventFixtures event = FlashSaleEventFixtures.reserved();

        deliver(event);

        assertThat(jdbc.queryForObject("SELECT order_code FROM orders WHERE order_type = 'FLASH_SALE'",
                String.class)).isEqualTo("DH2612250004");
        assertThat(processed(event)).isEqualTo(1);
    }

    @Test
    void theFourthDuplicateOrderCodeGivesUp() {
        for (int n = 1; n <= 4; n++) {
            occupyCode(n);
        }
        FlashSaleEventFixtures event = FlashSaleEventFixtures.reserved();

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.process(TOPIC, event.json()))
                .isExactlyInstanceOf(FlashSaleOrderWriter.DuplicateOrderCodeException.class)
                .hasNoCause();

        assertThat(orders()).isEqualTo(4);
        assertThat(redis("GET", CODE_KEY)).as("một lần đầu và 3 lần thử lại").isEqualTo("4");
        assertThat(processed(event)).isZero();
    }

    @Test
    void oneCustomerHoldingSeveralDishesOfASessionGetsOneOrderPerReservation() {
        RESTAURANT.putSellableDish(902, 144, "Bún", 40_000);
        FlashSaleEventFixtures first = FlashSaleEventFixtures.reserved();
        FlashSaleEventFixtures second = FlashSaleEventFixtures.reserved().with("dishId", 902).with("itemId", 32);

        deliver(first);
        deliver(second);

        assertThat(jdbc.queryForList("SELECT flash_sale_reservation_id FROM orders ORDER BY id", UUID.class))
                .containsExactly(first.reservationId(), second.reservationId());
    }

    @Test
    void aNewReservationAfterTheOldOrderWasCancelledGetsASecondOrderAndTheOldOneStays() {
        FlashSaleEventFixtures first = FlashSaleEventFixtures.reserved();
        deliver(first);
        jdbc.update("UPDATE orders SET status = 'CANCELLED', cancel_reason = 'PAYMENT_TIMEOUT', cancelled_at = ?",
                Timestamp.from(NOW));
        List<java.util.Map<String, Object>> before = jdbc.queryForList("SELECT * FROM orders");
        FlashSaleEventFixtures second = FlashSaleEventFixtures.reserved();

        deliver(second);

        assertThat(orders()).isEqualTo(2);
        assertThat(jdbc.queryForList("SELECT * FROM orders WHERE flash_sale_reservation_id = ?",
                first.reservationId())).isEqualTo(before);
    }
}
