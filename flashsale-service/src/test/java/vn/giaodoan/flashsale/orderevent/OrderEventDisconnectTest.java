package vn.giaodoan.flashsale.orderevent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import vn.giaodoan.flashsale.redis.FlashSaleKeys;
import vn.giaodoan.flashsale.release.DependencyUnavailableException;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;
import vn.giaodoan.flashsale.support.OrderEventFixtures;

/**
 * Kết nối cơ sở dữ liệu đứt GIỮA giao dịch ở bên nhận {@code order-events} (tính năng 015; FR-209; research.md D244).
 * Trigger ném SQLState {@code 57P01} lúc ghi lượt giữ: HikariCP bỏ kết nối đó, nên lệnh hoàn tác cũng lỗi theo. Gọi thẳng
 * {@link OrderEventListener#onMessage}, không qua Kafka.
 */
class OrderEventDisconnectTest extends FlashSaleIntegrationTest {

    private static final Instant NOW = Instant.parse("2030-01-03T05:00:00Z");
    private static final long ORDER = 412;

    @Autowired
    private OrderEventListener listener;

    private long itemId;
    private UUID reservationId;

    @BeforeEach
    void oneHeldReservation() {
        clock.setInstant(NOW);
        itemId = loadedItem(activeSession(), 901, 10, 2, null);
        // Lượt RESERVED chiếm 2 suất, như đường mua để lại
        reservationId = UUID.randomUUID();
        jdbc.update("UPDATE flash_sale_items SET sold_quantity = 2 WHERE id = ?", itemId);
        redis.opsForValue().set(FlashSaleKeys.stock(itemId), "8");
        redis.opsForSet().add(FlashSaleKeys.buyers(itemId), "501");
        jdbc.update("""
                INSERT INTO flash_sale_reservations (id, item_id, customer_id, unit_price, quantity, status,
                    expires_at, created_at)
                VALUES (?, ?, 501, 30000, 2, 'RESERVED', ?, ?)""", reservationId, itemId,
                NOW.plusSeconds(240).atOffset(ZoneOffset.UTC), NOW.minusSeconds(60).atOffset(ZoneOffset.UTC));
    }

    @AfterEach
    void reconnect() {
        jdbc.execute("DROP TRIGGER IF EXISTS test_disconnect ON flash_sale_reservations");
        jdbc.execute("DROP FUNCTION IF EXISTS test_disconnect()");
    }

    private void failReservationWrites(String sqlState) {
        jdbc.execute("""
                CREATE FUNCTION test_disconnect() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN
                    RAISE EXCEPTION 'test: ghi lỗi' USING ERRCODE = '%s';
                END $$""".formatted(sqlState));
        jdbc.execute("""
                CREATE TRIGGER test_disconnect BEFORE UPDATE ON flash_sale_reservations
                FOR EACH ROW EXECUTE FUNCTION test_disconnect()""");
    }

    private void deliver(OrderEventFixtures event) {
        listener.onMessage(new ConsumerRecord<>(OrderEventFixtures.TOPIC, 0, 7L, "412", event.json()));
    }

    private String status() {
        return jdbc.queryForObject("SELECT status FROM flash_sale_reservations WHERE id = ?", String.class,
                reservationId);
    }

    private int version() {
        return jdbc.queryForObject("SELECT version FROM flash_sale_reservations WHERE id = ?", Integer.class,
                reservationId);
    }

    private long marks(OrderEventFixtures event) {
        return jdbc.queryForObject("SELECT count(*) FROM processed_events WHERE event_id = ?", Long.class,
                event.eventId());
    }

    /** Lần giao đầu gặp đứt kết nối: xếp là phụ thuộc không dùng được và không để lại gì. */
    private void assertWaitsAndLeavesNoTrace(OrderEventFixtures event) {
        SaleState before = saleState(itemId);
        failReservationWrites("57P01");

        Throwable failure = catchThrowable(() -> deliver(event));

        assertThat(failure).isInstanceOf(DependencyUnavailableException.class).hasNoCause();
        assertThat(failure.getMessage()).contains(reservationId.toString(), event.eventId().toString(),
                "sqlState=57P01");
        assertThat(saleState(itemId)).as("sold_quantity và Redis không đổi").isEqualTo(before);
        assertThat(status()).isEqualTo("RESERVED");
        assertThat(marks(event)).as("chưa ghi dấu").isZero();
        reconnect();
    }

    @Test
    void anOrderCreatedCutOffInTheMiddleWaitsAndIsThenProcessedOnce() {
        OrderEventFixtures created = OrderEventFixtures.flashSale("OrderCreated", ORDER, reservationId);
        assertWaitsAndLeavesNoTrace(created);

        deliver(created);
        deliver(created);

        assertThat(status()).isEqualTo("ORDERED");
        assertThat(version()).isEqualTo(1);
        assertThat(marks(created)).isEqualTo(1);
        assertThat(soldQuantity()).isEqualTo(2);
    }

    @Test
    void anOrderCancelledCutOffInTheMiddleWaitsAndIsThenProcessedOnce() {
        OrderEventFixtures cancelled = OrderEventFixtures.flashSale("OrderCancelled", ORDER, reservationId);
        assertWaitsAndLeavesNoTrace(cancelled);

        deliver(cancelled);
        deliver(cancelled);

        assertThat(soldQuantity()).isZero();
        assertThat(redis.opsForValue().get(FlashSaleKeys.stock(itemId))).isEqualTo("10");
        assertThat(redis.opsForSet().members(FlashSaleKeys.buyers(itemId))).isEmpty();
        assertThat(status()).isEqualTo("RELEASED");
        assertThat(version()).isEqualTo(1);
        assertThat(marks(cancelled)).isEqualTo(1);
    }

    @Test
    void aDatabaseFailureThatKeepsTheConnectionIsStillAnOrdinaryFailure() {
        OrderEventFixtures created = OrderEventFixtures.flashSale("OrderCreated", ORDER, reservationId);
        failReservationWrites("23514");

        Throwable failure = catchThrowable(() -> deliver(created));

        assertThat(failure).isInstanceOf(OrderEventFailedException.class).hasNoCause();
        assertThat(marks(created)).isZero();
    }

    private int soldQuantity() {
        return jdbc.queryForObject("SELECT sold_quantity FROM flash_sale_items WHERE id = ?", Integer.class, itemId);
    }
}
