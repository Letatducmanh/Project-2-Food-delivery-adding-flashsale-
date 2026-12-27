package vn.giaodoan.flashsale.reconcile;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;

import vn.giaodoan.event.consumer.IdempotentEventProcessor;
import vn.giaodoan.flashsale.orderevent.OrderEventHandler;
import vn.giaodoan.flashsale.redis.FlashSaleKeys;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;
import vn.giaodoan.flashsale.support.LogCapture;
import vn.giaodoan.flashsale.support.OrderEventFixtures;
import vn.giaodoan.flashsale.support.ScriptSpyConfig;
import vn.giaodoan.flashsale.support.ScriptSpyRedisTemplate;

/**
 * Nền của test đối soát (tính năng 015, T089). Giờ ghim ở năm 2030 vì khóa Redis hết hạn theo giờ tuyệt đối. Phiên đã kết
 * thúc được xếp theo ô cách nhau một giờ, mỗi phiên dài 30 phút, nên không hai phiên nào chồng khung giờ. Số càng lớn thì
 * phiên càng cũ, tức được đối soát càng trước.
 */
@Import(ScriptSpyConfig.class)
abstract class ReconciliationTestBase extends FlashSaleIntegrationTest {

    static final Instant NOW = Instant.parse("2030-01-03T05:00:00Z");
    /** Giờ kết thúc muộn nhất được đối soát tại {@link #NOW}: trừ thời hạn giữ chỗ 5 phút và khoảng đệm 2 phút. */
    static final Instant CUTOFF = NOW.minus(Duration.ofMinutes(7));
    private static final Duration KEY_TTL_AFTER_END = Duration.ofDays(1);

    @Autowired
    ReconciliationService reconciliation;
    @Autowired
    ScriptSpyRedisTemplate spy;
    @Autowired
    private IdempotentEventProcessor processor;
    @Autowired
    private OrderEventHandler handler;
    @Autowired
    private ApplicationContext context;
    @Autowired
    DataSource dataSource;

    private long nextDish = 901;
    private long nextCustomer = 500;
    private long nextOrder = 7_000;

    /** Một dòng đối soát. */
    record Line(int total, int remaining, int active, int difference) {
    }

    static Line line(int total, int remaining, int active, int difference) {
        return new Line(total, remaining, active, difference);
    }

    @BeforeEach
    void pinTheClock() {
        clock.setInstant(NOW);
        spy.clearHooks();
    }

    @AfterEach
    void removeTheHooks() {
        spy.clearHooks();
        jdbc.execute("DROP TRIGGER IF EXISTS test_reconcile_failure ON flash_sale_reconciliations");
        jdbc.execute("DROP FUNCTION IF EXISTS test_reconcile_failure()");
    }

    void run() {
        reconciliation.runOnce(NOW);
    }

    /** Bản service thứ hai: đối tượng riêng, cùng cơ sở dữ liệu và Redis. */
    ReconciliationService secondInstance() {
        return context.getAutowireCapableBeanFactory().createBean(ReconciliationService.class);
    }

    // ---------------------------------------------------------------- dựng dữ liệu

    /** Phiên {@code ENDED} đủ điều kiện đối soát, ở ô {@code slot}; khóa phiên được nạp bằng bộ nạp thật. */
    ActiveSession ended(int slot) {
        Instant end = CUTOFF.minus(Duration.ofMinutes(1)).minus(Duration.ofHours(slot));
        return session(end.minus(Duration.ofMinutes(30)), end, "ENDED");
    }

    ActiveSession session(Instant start, Instant end, String status) {
        long id = fixtures.insertSession("Phiên đối soát", start, end, status);
        redisLoader.loadSession(id, Map.of("name", "Phiên đối soát", "startAt", Long.toString(start.toEpochMilli()),
                "endAt", Long.toString(end.toEpochMilli())), FlashSaleKeys.expireAtMillis(end, KEY_TTL_AFTER_END));
        return sessionRef(id, start, end);
    }

    /** Món {@code APPROVED} đã nạp Redis. */
    long item(ActiveSession session, int total) {
        return loadedItem(session, nextDish++, total, Math.min(total, 99), null);
    }

    /** Lượt giữ cùng dấu vết của nó ở {@code sold_quantity} và Redis, hết hạn đúng giờ kết thúc phiên. */
    UUID reservation(ActiveSession session, long itemId, int quantity, String status) {
        return reservation(session, itemId, quantity, status, session.endAt());
    }

    UUID reservation(ActiveSession session, long itemId, int quantity, String status, Instant expiresAt) {
        UUID id = UUID.randomUUID();
        long customer = nextCustomer++;
        Long orderId = "RESERVED".equals(status) ? null : nextOrder++;
        Instant created = expiresAt.minusSeconds(300);
        boolean released = "RELEASED".equals(status);
        jdbc.update("""
                INSERT INTO flash_sale_reservations (id, item_id, customer_id, unit_price, quantity, status, order_id,
                    release_reason, expires_at, created_at, ordered_at, completed_at, released_at)
                VALUES (?, ?, ?, 30000, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", id, itemId, customer, quantity, status,
                orderId, released ? "ORDER_CANCELLED" : null, utc(expiresAt), utc(created),
                "ORDERED".equals(status) || "COMPLETED".equals(status) ? utc(created) : null,
                "COMPLETED".equals(status) ? utc(created) : null, released ? utc(created) : null);
        if (!released) {
            jdbc.update("UPDATE flash_sale_items SET sold_quantity = sold_quantity + ? WHERE id = ?", quantity,
                    itemId);
            redis.opsForValue().decrement(FlashSaleKeys.stock(itemId), quantity);
            redis.opsForSet().add(FlashSaleKeys.buyers(itemId), Long.toString(customer));
            redis.expireAt(FlashSaleKeys.buyers(itemId), session.endAt().plus(KEY_TTL_AFTER_END));
        }
        return id;
    }

    /** Sự kiện {@code OrderCancelled} thật của đơn gắn với lượt giữ, qua bộ chống trùng và bộ xử lý của service. */
    void cancelOrderOf(UUID reservationId) {
        long orderId = jdbc.queryForObject("SELECT order_id FROM flash_sale_reservations WHERE id = ?", Long.class,
                reservationId);
        processor.process(OrderEventFixtures.TOPIC,
                OrderEventFixtures.flashSale("OrderCancelled", orderId, reservationId).json(), handler);
    }

    /** Đổi số suất còn trên Redis mà không đổi cơ sở dữ liệu, giữ nguyên hạn của khóa. */
    void skewStock(long itemId, long delta) {
        redis.opsForValue().increment(FlashSaleKeys.stock(itemId), delta);
    }

    /** Mọi lần chèn dòng đối soát của các món này đều lỗi với SQLState cho trước. */
    void failInsertsFor(String sqlState, long... itemIds) {
        StringBuilder list = new StringBuilder();
        for (long id : itemIds) {
            list.append(list.isEmpty() ? "" : ", ").append(id);
        }
        jdbc.execute("""
                CREATE FUNCTION test_reconcile_failure() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN
                    IF NEW.item_id IN (%s) THEN
                        RAISE EXCEPTION 'test: ghi lỗi' USING ERRCODE = '%s';
                    END IF;
                    RETURN NEW;
                END $$""".formatted(list, sqlState));
        jdbc.execute("""
                CREATE TRIGGER test_reconcile_failure BEFORE INSERT ON flash_sale_reconciliations
                FOR EACH ROW EXECUTE FUNCTION test_reconcile_failure()""");
    }

    void dropInsertFailure() {
        jdbc.execute("DROP TRIGGER IF EXISTS test_reconcile_failure ON flash_sale_reconciliations");
        jdbc.execute("DROP FUNCTION IF EXISTS test_reconcile_failure()");
    }

    /** Khóa một dòng món bằng kết nối riêng; đóng kết nối trả về là nhả khóa. */
    Connection lockItem(long itemId) throws SQLException {
        Connection connection = dataSource.getConnection();
        connection.setAutoCommit(false);
        try (PreparedStatement statement = connection
                .prepareStatement("SELECT id FROM flash_sale_items WHERE id = ? FOR NO KEY UPDATE")) {
            statement.setLong(1, itemId);
            statement.executeQuery();
        }
        return connection;
    }

    /** Chờ có giới hạn tới khi một câu lệnh trên {@code flash_sale_items} đang đứng chờ khóa. */
    boolean awaitBlockedOnItemLock(Duration limit) throws InterruptedException {
        long deadline = System.nanoTime() + limit.toNanos();
        do {
            int waiting = jdbc.queryForObject("""
                    SELECT count(*) FROM pg_stat_activity
                    WHERE datname = current_database() AND wait_event_type = 'Lock' AND query LIKE '%flash_sale_items%'
                    """, Integer.class);
            if (waiting > 0) {
                return true;
            }
            Thread.sleep(50);
        } while (System.nanoTime() < deadline);
        return false;
    }

    // ---------------------------------------------------------------- đọc kết quả

    List<Line> rows(long itemId) {
        return jdbc.query("""
                SELECT total_quantity, redis_remaining, db_active_count, difference FROM flash_sale_reconciliations
                WHERE item_id = ? ORDER BY id""",
                (rs, i) -> new Line(rs.getInt(1), rs.getInt(2), rs.getInt(3), rs.getInt(4)), itemId);
    }

    int rowCount() {
        return jdbc.queryForObject("SELECT count(*) FROM flash_sale_reconciliations", Integer.class);
    }

    Instant reconciledAt(ActiveSession session) {
        OffsetDateTime value = jdbc.queryForObject("SELECT reconciled_at FROM flash_sale_sessions WHERE id = ?",
                OffsetDateTime.class, session.id());
        return value == null ? null : value.toInstant();
    }

    void markReconciled(ActiveSession session, Instant at) {
        jdbc.update("UPDATE flash_sale_sessions SET reconciled_at = ? WHERE id = ?", utc(at), session.id());
    }

    String statusOf(UUID reservationId) {
        return jdbc.queryForObject("SELECT status FROM flash_sale_reservations WHERE id = ?", String.class,
                reservationId);
    }

    /** Khóa Redis đang có của một phiên và các món của nó. */
    List<String> keysOf(ActiveSession session, long... itemIds) {
        List<String> names = new ArrayList<>();
        names.add(FlashSaleKeys.session(session.id()));
        for (long id : itemIds) {
            names.add(FlashSaleKeys.item(id));
            names.add(FlashSaleKeys.stock(id));
            names.add(FlashSaleKeys.buyers(id));
        }
        return names.stream().filter(name -> Boolean.TRUE.equals(redis.hasKey(name))).sorted().toList();
    }

    /** Giá trị và hạn tuyệt đối của các khóa cho trước, để so trước và sau. */
    Map<String, String> snapshot(List<String> keys) {
        Map<String, String> all = new TreeMap<>();
        for (String key : keys) {
            String value = switch (redis.type(key)) {
                case STRING -> redis.opsForValue().get(key);
                case SET -> new TreeSet<>(redis.opsForSet().members(key)).toString();
                case HASH -> new TreeMap<>(redis.<String, String>opsForHash().entries(key)).toString();
                default -> null;
            };
            all.put(key, value + " @" + expireTimeMillis(key));
        }
        return all;
    }

    /** Ảnh chụp mọi khóa {@code fs:*}. */
    Map<String, String> snapshot() {
        return snapshot(fsKeys());
    }

    /** Các dòng nhật ký (kèm vết ngoại lệ) do mã của flashsale-service ghi trong lúc chạy {@code action}. */
    static List<String> logged(Runnable action) {
        try (LogCapture logs = new LogCapture()) {
            action.run();
            List<String> events = new ArrayList<>();
            boolean ours = false;
            for (String text : logs.text().lines().toList()) {
                if (text.matches("^(TRACE|DEBUG|INFO|WARN|ERROR) .*")) {
                    ours = text.split(" ", 3)[1].startsWith("vn.giaodoan.flashsale");
                    if (ours) {
                        events.add(text);
                    }
                } else if (ours) {
                    events.set(events.size() - 1, events.getLast() + "\n" + text);
                }
            }
            return events;
        }
    }

    static List<String> warnings(List<String> events) {
        return events.stream().filter(event -> event.startsWith("WARN ") || event.startsWith("ERROR ")).toList();
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
