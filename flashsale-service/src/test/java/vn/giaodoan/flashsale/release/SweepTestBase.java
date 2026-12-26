package vn.giaodoan.flashsale.release;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import ch.qos.logback.classic.Level;
import vn.giaodoan.event.consumer.EventHandler;
import vn.giaodoan.event.consumer.IdempotentEventProcessor;
import vn.giaodoan.flashsale.orderevent.OrderEventHandler;
import vn.giaodoan.flashsale.redis.FlashSaleKeys;
import vn.giaodoan.flashsale.support.FakeOrderServer;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;
import vn.giaodoan.flashsale.support.LogCapture;
import vn.giaodoan.flashsale.support.OrderEventFixtures;
import vn.giaodoan.flashsale.support.ScriptSpyConfig;
import vn.giaodoan.flashsale.support.ScriptSpyRedisTemplate;

/**
 * Nền của test job dự phòng (tính năng 015, T058, T059): order-service giả và một món có lượt giữ lớn của khách khác, để
 * hoàn sai KHÔNG chạm {@code ck_flash_sale_items_no_oversell} và test đỏ vì khẳng định.
 */
@Import(ScriptSpyConfig.class)
abstract class SweepTestBase extends FlashSaleIntegrationTest {

    static final FakeOrderServer ORDERS = new FakeOrderServer();
    // Theo giờ thật: khóa Redis của phiên hết hạn ở giờ tuyệt đối (giờ kết thúc cộng một ngày), giờ ghim cứng sẽ quá hạn
    static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    static final long FILLER_CUSTOMER = 900;
    static final int FILLER = 100;

    @DynamicPropertySource
    static void orderService(DynamicPropertyRegistry registry) {
        registry.add(FakeOrderServer.PROPERTY, ORDERS::baseUrl);
    }

    @Autowired
    ReservationSweepService sweep;
    @Autowired
    ScriptSpyRedisTemplate spy;
    @Autowired
    private IdempotentEventProcessor processor;
    @Autowired
    private OrderEventHandler handler;

    long itemId;
    ActiveSession session;

    record Row(String status, Long orderId, String releaseReason, Instant orderedAt, Instant releasedAt) {
    }

    @BeforeEach
    void anItemWithAnotherCustomersBigReservation() {
        ORDERS.reset();
        clock.setInstant(NOW);
        session = activeSession();
        itemId = loadedItem(session, 901, 200, 99, null);
        redis.opsForValue().set(FlashSaleKeys.stock(itemId), "200");
        reservation(FILLER_CUSTOMER, 99, "ORDERED", 900_000L, NOW.minusSeconds(600));
        reservation(FILLER_CUSTOMER + 1, 1, "ORDERED", 900_001L, NOW.minusSeconds(600));
        dropFailures();
        spy.resetCounts();
    }

    @AfterEach
    void dropFailures() {
        jdbc.execute("DROP TRIGGER IF EXISTS test_sweep_failure ON flash_sale_reservations");
        jdbc.execute("DROP FUNCTION IF EXISTS test_sweep_failure()");
    }

    /** Mọi lần ghi lên các lượt này đều lỗi với SQLState cho trước. */
    void failWritesOn(String sqlState, UUID... ids) {
        StringBuilder list = new StringBuilder();
        for (UUID id : ids) {
            list.append(list.isEmpty() ? "'" : ", '").append(id).append('\'');
        }
        jdbc.execute("""
                CREATE FUNCTION test_sweep_failure() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN
                    IF NEW.id IN (%s) THEN
                        RAISE EXCEPTION 'test: ghi lỗi' USING ERRCODE = '%s';
                    END IF;
                    RETURN NEW;
                END $$""".formatted(list, sqlState));
        jdbc.execute("""
                CREATE TRIGGER test_sweep_failure BEFORE UPDATE ON flash_sale_reservations
                FOR EACH ROW EXECUTE FUNCTION test_sweep_failure()""");
    }

    /** Lượt giữ cùng dấu vết của nó ở {@code sold_quantity} và Redis, như đường mua để lại. */
    UUID reservation(long customerId, int quantity, String status, Long orderId, Instant expiresAt) {
        UUID id = UUID.randomUUID();
        Instant created = expiresAt.minusSeconds(300);
        boolean released = "RELEASED".equals(status);
        jdbc.update("""
                INSERT INTO flash_sale_reservations (id, item_id, customer_id, unit_price, quantity, status, order_id,
                    release_reason, expires_at, created_at, ordered_at, completed_at, released_at)
                VALUES (?, ?, ?, 30000, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", id, itemId, customerId, quantity, status,
                orderId, released ? "ORDER_CANCELLED" : null, utc(expiresAt), utc(created),
                "ORDERED".equals(status) || "COMPLETED".equals(status) ? utc(created) : null,
                "COMPLETED".equals(status) ? utc(created) : null, released ? utc(created) : null);
        if (!released) {
            jdbc.update("UPDATE flash_sale_items SET sold_quantity = sold_quantity + ? WHERE id = ?", quantity,
                    itemId);
            redis.opsForValue().decrement(FlashSaleKeys.stock(itemId), quantity);
            redis.opsForSet().add(FlashSaleKeys.buyers(itemId), Long.toString(customerId));
        }
        return id;
    }

    /** Lượt {@code RESERVED} đã quá hạn một phút, tức quá cả ân hạn. */
    UUID due(long customerId, int quantity) {
        return reservation(customerId, quantity, "RESERVED", null, NOW.minusSeconds(60));
    }

    Row row(UUID id) {
        return jdbc.queryForObject("""
                SELECT status, order_id, release_reason, ordered_at, released_at
                FROM flash_sale_reservations WHERE id = ?""",
                (rs, i) -> new Row(rs.getString("status"), rs.getObject("order_id", Long.class),
                        rs.getString("release_reason"), instant(rs.getObject("ordered_at", OffsetDateTime.class)),
                        instant(rs.getObject("released_at", OffsetDateTime.class))),
                id);
    }

    String status(UUID id) {
        return row(id).status();
    }

    /**
     * Số liệu ngoài phần của khách đệm: {@code held} suất còn đang giữ thì {@code sold_quantity} và Redis phải khớp, và
     * {@code fs:buyers} đúng là các khách đó.
     */
    void assertHeld(int held, Long... customers) {
        org.assertj.core.api.Assertions.assertThat(fixtures.soldQuantity(itemId)).as("sold_quantity")
                .isEqualTo(FILLER + held);
        org.assertj.core.api.Assertions.assertThat(redis.opsForValue().get(FlashSaleKeys.stock(itemId)))
                .as("fs:stock").isEqualTo(Integer.toString(200 - FILLER - held));
        java.util.Set<String> expected = new java.util.HashSet<>(
                List.of(Long.toString(FILLER_CUSTOMER), Long.toString(FILLER_CUSTOMER + 1)));
        for (Long customer : customers) {
            expected.add(Long.toString(customer));
        }
        org.assertj.core.api.Assertions.assertThat(redis.opsForSet().members(FlashSaleKeys.buyers(itemId)))
                .as("fs:buyers").isEqualTo(expected);
    }

    void run() {
        sweep.runOnce(NOW);
    }

    void deliver(OrderEventFixtures event) {
        deliver(event, handler);
    }

    /** Cùng bộ chống trùng, bộ xử lý tùy chọn: để dựng bản service thứ hai. */
    void deliver(OrderEventFixtures event, EventHandler target) {
        processor.process(OrderEventFixtures.TOPIC, event.json(), target);
    }

    static List<String> warnings(Runnable action) {
        try (LogCapture logs = new LogCapture()) {
            action.run();
            return logs.text().lines().filter(line -> line.startsWith(Level.WARN + " vn.giaodoan.flashsale.")
                    || line.startsWith(Level.ERROR + " vn.giaodoan.flashsale.")).toList();
        }
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }
}
