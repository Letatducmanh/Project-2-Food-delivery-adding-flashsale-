package vn.giaodoan.flashsale.release;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import ch.qos.logback.classic.Level;
import vn.giaodoan.flashsale.redis.FlashSaleKeys;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;
import vn.giaodoan.flashsale.support.LogCapture;
import vn.giaodoan.flashsale.support.ScriptSpyConfig;
import vn.giaodoan.flashsale.support.ScriptSpyRedisTemplate;

/**
 * Hoàn kho của một lượt giữ (tính năng 015, T048; US2-1, US2-3, US2-4, US2-10; FR-201 đến FR-205, SC-005; research.md
 * D234). Món luôn có thêm lượt giữ của khách khác, để {@code sold_quantity} không chạm ràng buộc khi hoàn sai.
 */
@Import(ScriptSpyConfig.class)
class ReservationReleaseTest extends FlashSaleIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-26T10:00:00Z");
    private static final long ORDER = 412;

    @Autowired
    private ReservationReleaser releaser;
    @Autowired
    private PlatformTransactionManager transactions;
    @Autowired
    private DataSource dataSource;
    @Autowired
    private ScriptSpyRedisTemplate spy;

    private ActiveSession session;
    private long itemId;

    @BeforeEach
    void anItemWithAnotherCustomersReservation() {
        clock.setInstant(NOW);
        session = activeSession();
        itemId = loadedItem(session, 901, 10, 5, null);
        insert(502, 2, "RESERVED", null);
        // 2 suất của khách 502 và 3 suất của khách 501, như đường mua để lại
        jdbc.update("UPDATE flash_sale_items SET sold_quantity = 5 WHERE id = ?", itemId);
        redis.opsForValue().set(FlashSaleKeys.stock(itemId), "5");
        redis.opsForSet().add(FlashSaleKeys.buyers(itemId), "501", "502");
        spy.failRollbackWith(null);
        spy.resetCounts();
    }

    private record Row(String status, Long orderId, Instant orderedAt, Instant completedAt, Instant releasedAt,
            String releaseReason, int version) {
    }

    private UUID insert(long customerId, int quantity, String status, Long orderId) {
        UUID id = UUID.randomUUID();
        Instant before = NOW.minusSeconds(60);
        jdbc.update("""
                INSERT INTO flash_sale_reservations (id, item_id, customer_id, unit_price, quantity, status, order_id,
                    expires_at, created_at, ordered_at)
                VALUES (?, ?, ?, 30000, ?, ?, ?, ?, ?, ?)""", id, itemId, customerId, quantity, status, orderId,
                utc(NOW.plusSeconds(240)), utc(before), orderId == null ? null : utc(before));
        return id;
    }

    private Row row(UUID id) {
        return jdbc.queryForObject("""
                SELECT status, order_id, ordered_at, completed_at, released_at, release_reason, version
                FROM flash_sale_reservations WHERE id = ?""",
                (rs, i) -> new Row(rs.getString("status"), rs.getObject("order_id", Long.class),
                        instant(rs.getObject("ordered_at", OffsetDateTime.class)),
                        instant(rs.getObject("completed_at", OffsetDateTime.class)),
                        instant(rs.getObject("released_at", OffsetDateTime.class)), rs.getString("release_reason"),
                        rs.getInt("version")),
                id);
    }

    private boolean release(UUID reservationId, long orderId, String cancelReason) {
        return Boolean.TRUE.equals(new TransactionTemplate(transactions).execute(
                status -> releaser.releaseForCancelledOrder(reservationId, orderId, cancelReason, NOW)));
    }

    private static List<String> warnings(LogCapture logs) {
        return logs.text().lines().filter(line -> line.startsWith(Level.WARN + " vn.giaodoan.flashsale.release."))
                .toList();
    }

    private String stock() {
        return redis.opsForValue().get(FlashSaleKeys.stock(itemId));
    }

    private Set<String> buyers() {
        return redis.opsForSet().members(FlashSaleKeys.buyers(itemId));
    }

    @Test
    void releasingAThreePortionReservationGivesBackExactlyThree() {
        UUID id = insert(501, 3, "ORDERED", ORDER);

        try (LogCapture logs = new LogCapture()) {
            assertThat(release(id, ORDER, "PAYMENT_TIMEOUT")).isTrue();
            assertThat(warnings(logs)).isEmpty();
        }

        assertThat(row(id)).isEqualTo(
                new Row("RELEASED", ORDER, NOW.minusSeconds(60), null, NOW, "PAYMENT_TIMEOUT", 1));
        assertThat(fixtures.soldQuantity(itemId)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT updated_at FROM flash_sale_items WHERE id = ?", OffsetDateTime.class,
                itemId).toInstant()).isEqualTo(NOW);
        assertThat(stock()).isEqualTo("8");
        assertThat(buyers()).containsExactly("502");
    }

    @Test
    void aSecondReleaseChangesNothing() {
        UUID id = insert(501, 3, "ORDERED", ORDER);
        // Thêm 3 suất của khách 503: hoàn kho hai lần không chạm ck_flash_sale_items_no_oversell, để đỏ vì khẳng định
        insert(503, 3, "RESERVED", null);
        jdbc.update("UPDATE flash_sale_items SET sold_quantity = 8 WHERE id = ?", itemId);
        redis.opsForValue().set(FlashSaleKeys.stock(itemId), "2");
        redis.opsForSet().add(FlashSaleKeys.buyers(itemId), "503");
        assertThat(release(id, ORDER, "CUSTOMER_CANCELLED")).isTrue();
        SaleState state = saleState(itemId);
        Row released = row(id);
        spy.resetCounts();

        boolean second;
        List<String> warned;
        try (LogCapture logs = new LogCapture()) {
            second = release(id, ORDER, "CUSTOMER_CANCELLED");
            warned = warnings(logs);
        }

        assertThat(fixtures.soldQuantity(itemId)).isEqualTo(5);
        assertThat(saleState(itemId)).isEqualTo(state);
        assertThat(second).isFalse();
        assertThat(warned).isEmpty();
        assertThat(row(id)).isEqualTo(released);
        assertThat(released.releaseReason()).isEqualTo("ORDER_CANCELLED");
        assertThat(spy.rollbacks()).isZero();
    }

    @Test
    void aStillReservedReservationIsReleasedAndRecordsTheOrder() {
        UUID id = insert(501, 3, "RESERVED", null);

        assertThat(release(id, ORDER, "PAYMENT_FAILED")).isTrue();

        assertThat(row(id)).isEqualTo(new Row("RELEASED", ORDER, null, null, NOW, "ORDER_CANCELLED", 1));
        assertThat(fixtures.soldQuantity(itemId)).isEqualTo(2);
        assertThat(stock()).isEqualTo("8");
    }

    @Test
    void aLostStockKeyIsNotRecreatedAndTheDatabaseIsStillReleased() {
        UUID id = insert(501, 3, "ORDERED", ORDER);
        redis.delete(FlashSaleKeys.stock(itemId));

        try (LogCapture logs = new LogCapture()) {
            assertThat(release(id, ORDER, "PAYMENT_TIMEOUT")).isTrue();
            assertThat(warnings(logs)).singleElement().asString().contains(id.toString());
        }

        assertThat(row(id).status()).isEqualTo("RELEASED");
        assertThat(fixtures.soldQuantity(itemId)).isEqualTo(2);
        assertThat(redis.hasKey(FlashSaleKeys.stock(itemId))).isFalse();
    }

    @Test
    void aCustomerNoLongerAmongTheBuyersIsCommittedWithoutGivingStockBack() {
        UUID id = insert(501, 3, "ORDERED", ORDER);
        redis.opsForSet().remove(FlashSaleKeys.buyers(itemId), "501");

        try (LogCapture logs = new LogCapture()) {
            assertThat(release(id, ORDER, "PAYMENT_TIMEOUT")).isTrue();
            assertThat(warnings(logs)).singleElement().asString().contains(id.toString());
        }

        assertThat(row(id).status()).isEqualTo("RELEASED");
        assertThat(fixtures.soldQuantity(itemId)).isEqualTo(2);
        assertThat(stock()).isEqualTo("5");
    }

    @Test
    void anEndedButUnreconciledSessionStillGetsItsStockBack() {
        UUID id = insert(501, 3, "ORDERED", ORDER);
        jdbc.update("UPDATE flash_sale_sessions SET status = 'ENDED', end_at = ? WHERE id = ?",
                NOW.minusSeconds(1).atOffset(ZoneOffset.UTC), session.id());

        assertThat(release(id, ORDER, "CONFIRMATION_TIMEOUT")).isTrue();

        assertThat(fixtures.soldQuantity(itemId)).isEqualTo(2);
        assertThat(stock()).isEqualTo("8");
        assertThat(buyers()).containsExactly("502");
    }

    @Test
    void aReservationBoundToAnotherOrderIsLeftAlone() {
        UUID id = insert(501, 3, "ORDERED", ORDER);
        SaleState state = saleState(itemId);
        Row before = row(id);

        try (LogCapture logs = new LogCapture()) {
            assertThat(release(id, 999, "PAYMENT_TIMEOUT")).isFalse();
            assertThat(warnings(logs)).singleElement().asString().contains(id.toString(), "412", "999");
        }

        assertThat(row(id)).isEqualTo(before);
        assertThat(saleState(itemId)).isEqualTo(state);
        assertThat(spy.rollbacks()).isZero();
    }

    @Test
    void anUnknownReservationOnlyWarns() {
        UUID unknown = UUID.randomUUID();
        SaleState state = saleState(itemId);

        try (LogCapture logs = new LogCapture()) {
            assertThat(release(unknown, ORDER, "PAYMENT_TIMEOUT")).isFalse();
            assertThat(warnings(logs)).singleElement().asString().contains(unknown.toString());
        }

        assertThat(saleState(itemId)).isEqualTo(state);
    }

    @Test
    void anUnreachableRedisRollsTheWholeReleaseBack() {
        UUID id = insert(501, 3, "ORDERED", ORDER);
        SaleState state = saleState(itemId);
        Row before = row(id);
        spy.failRollbackWith(new RedisConnectionFailureException("test"));

        assertThatThrownBy(() -> release(id, ORDER, "PAYMENT_TIMEOUT"))
                .isInstanceOf(DependencyUnavailableException.class)
                .hasMessageContaining(id.toString())
                .hasNoCause();

        assertThat(row(id)).isEqualTo(before);
        assertThat(saleState(itemId)).isEqualTo(state);
    }

    @Test
    void anotherRedisErrorIsNotTreatedAsUnavailableAndAlsoRollsBack() {
        UUID id = insert(501, 3, "ORDERED", ORDER);
        Row before = row(id);
        RedisSystemException failure = new RedisSystemException("test", null);
        spy.failRollbackWith(failure);

        assertThatThrownBy(() -> release(id, ORDER, "PAYMENT_TIMEOUT")).isSameAs(failure);

        assertThat(row(id)).isEqualTo(before);
        assertThat(fixtures.soldQuantity(itemId)).isEqualTo(5);
    }

    @Test
    void theItemRowIsLockedBeforeTheReservation() throws Exception {
        UUID id = insert(501, 3, "ORDERED", ORDER);

        try (Connection other = dataSource.getConnection()) {
            other.setAutoCommit(false);
            try {
                lock(other, "SELECT id FROM flash_sale_items WHERE id = ? FOR NO KEY UPDATE", itemId);
                CompletableFuture<Boolean> releasing = CompletableFuture
                        .supplyAsync(() -> release(id, ORDER, "PAYMENT_TIMEOUT"));
                awaitSomeoneWaitingForALock();

                assertThatCode(() -> lock(other,
                        "SELECT id FROM flash_sale_reservations WHERE id = ? FOR UPDATE NOWAIT", id))
                        .doesNotThrowAnyException();

                other.commit();
                assertThat(releasing.get(10, TimeUnit.SECONDS)).isTrue();
            } finally {
                other.rollback();
                other.setAutoCommit(true);
            }
        }
    }

    private static void lock(Connection connection, String sql, Object id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, id);
            statement.executeQuery().close();
        }
    }

    private void awaitSomeoneWaitingForALock() throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (jdbc.queryForObject("""
                SELECT count(*) FROM pg_stat_activity
                WHERE datname = current_database() AND wait_event_type = 'Lock' AND query LIKE '%flash_sale_%'""",
                Long.class) == 0) {
            assertThat(System.nanoTime()).as("hoàn kho đang chờ khóa").isLessThan(deadline);
            Thread.sleep(20);
        }
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }
}
