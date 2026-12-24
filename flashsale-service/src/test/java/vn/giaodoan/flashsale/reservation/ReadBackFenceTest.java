package vn.giaodoan.flashsale.reservation;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import vn.giaodoan.flashsale.config.FlashSaleProperties;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;

/**
 * Hàng rào của phép đọc lại (tính năng 014, T044; research.md D211) trên HAI kết nối PostgreSQL thật: kết nối B đóng vai
 * giao dịch ghi còn đang chạy. Đây là test đỏ của đột biến S5. Lớp DUY NHẤT dùng {@code lock-timeout} ngắn (200 ms).
 */
class ReadBackFenceTest extends FlashSaleIntegrationTest {

    private static final long CUSTOMER = 501;
    private static final Instant CREATED = Instant.parse("2030-01-03T05:00:00.250Z");
    private static final Instant EXPIRES = CREATED.plusSeconds(300);

    @Autowired
    private DataSource dataSource;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private FlashSaleProperties properties;

    private final UUID reservationId = UUID.randomUUID();
    private long itemId;

    @BeforeEach
    void oneApprovedItem() {
        long sessionId = fixtures.insertSession("Trưa", CREATED.minusSeconds(3600), CREATED.plusSeconds(3600), "ACTIVE");
        itemId = fixtures.insertApprovedItem(sessionId, 901, 10, 3, null);
    }

    private ReservationReader reader(PlatformTransactionManager manager, Duration lockTimeout, int attempts) {
        FlashSaleProperties changed = new FlashSaleProperties(properties.lifecycle(), properties.publicView(),
                properties.paging(), new FlashSaleProperties.Purchase(properties.purchase().hold(),
                        properties.purchase().maxConcurrent(),
                        new FlashSaleProperties.Purchase.Readback(lockTimeout, attempts, Duration.ofMillis(10))));
        return new ReservationReader(jdbc, manager, changed);
    }

    private ReservationReader shortReader() {
        return reader(transactionManager, Duration.ofMillis(200), 1);
    }

    private ReservationReader.ReadBack presentResult() {
        return new ReservationReader.ReadBack(ReservationReader.Outcome.PRESENT,
                new ReservationWriter.Reservation(reservationId, itemId, 2, 30000, "RESERVED", EXPIRES, CREATED));
    }

    /** Kết nối B: đã trừ suất và chèn lượt giữ, CHƯA commit (đúng hai câu đầu của giao dịch ghi). */
    private Connection writingTransaction() throws SQLException {
        Connection connection = dataSource.getConnection();
        connection.setAutoCommit(false);
        try (PreparedStatement update = connection.prepareStatement(
                "UPDATE flash_sale_items SET sold_quantity = sold_quantity + 2 WHERE id = ?")) {
            update.setLong(1, itemId);
            update.executeUpdate();
        }
        try (PreparedStatement insert = connection.prepareStatement("""
                INSERT INTO flash_sale_reservations (id, item_id, customer_id, unit_price, quantity, status, expires_at,
                    created_at) VALUES (?, ?, ?, 30000, 2, 'RESERVED', ?, ?)""")) {
            insert.setObject(1, reservationId);
            insert.setLong(2, itemId);
            insert.setLong(3, CUSTOMER);
            insert.setObject(4, EXPIRES.atOffset(ZoneOffset.UTC));
            insert.setObject(5, CREATED.atOffset(ZoneOffset.UTC));
            insert.executeUpdate();
        }
        return connection;
    }

    @Test
    void whileTheWritingTransactionIsStillOpenTheAnswerIsUnknownNotAbsent() throws SQLException {
        try (Connection writing = writingTransaction()) {
            assertThat(shortReader().read(itemId, reservationId).outcome())
                    .isEqualTo(ReservationReader.Outcome.UNKNOWN);
            writing.rollback();
        }
    }

    @Test
    void afterTheWritingTransactionCommitsTheStoredReservationIsReturned() throws SQLException {
        try (Connection writing = writingTransaction()) {
            writing.commit();
        }

        assertThat(shortReader().read(itemId, reservationId)).isEqualTo(presentResult());
    }

    @Test
    void afterTheWritingTransactionRollsBackTheReservationIsAbsent() throws SQLException {
        try (Connection writing = writingTransaction()) {
            writing.rollback();
        }

        assertThat(shortReader().read(itemId, reservationId))
                .isEqualTo(new ReservationReader.ReadBack(ReservationReader.Outcome.ABSENT, null));
    }

    /** Chờ tới khi có kết nối đứng đợi khóa (phép đọc lại bị hàng rào chặn) hoặc phép đọc đã xong. */
    private void awaitBlockedOrDone(CompletableFuture<?> read) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!read.isDone() && System.nanoTime() < deadline
                && jdbc.queryForObject("SELECT count(*) FROM pg_locks WHERE NOT granted", Integer.class) == 0) {
            Thread.sleep(10);
        }
    }

    @Test
    void aReadThatStartsDuringTheCommitWaitsForItAndSeesTheReservation() throws Exception {
        try (Connection writing = writingTransaction()) {
            ReservationReader patient = reader(transactionManager, Duration.ofSeconds(20), 1);
            CompletableFuture<ReservationReader.ReadBack> read =
                    CompletableFuture.supplyAsync(() -> patient.read(itemId, reservationId));
            awaitBlockedOrDone(read);

            writing.commit();

            assertThat(read.get(10, TimeUnit.SECONDS)).isEqualTo(presentResult());
        }
    }

    @Test
    void anUnreachableDatabaseIsUnknown() {
        PlatformTransactionManager nowhere = new DataSourceTransactionManager(
                new DriverManagerDataSource("jdbc:postgresql://localhost:1/nowhere", "nobody", "nothing"));

        assertThat(reader(nowhere, Duration.ofMillis(200), 2).read(itemId, reservationId))
                .isEqualTo(new ReservationReader.ReadBack(ReservationReader.Outcome.UNKNOWN, null));
    }

    /** Trình quản lý giao dịch không mở được {@code failures} lần đầu, sau đó chuyển cho trình thật. */
    private final class Flaky implements PlatformTransactionManager {

        private final AtomicInteger calls = new AtomicInteger();
        private final int failures;

        private Flaky(int failures) {
            this.failures = failures;
        }

        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            if (calls.incrementAndGet() <= failures) {
                throw new CannotCreateTransactionException("test: chưa mở được");
            }
            return transactionManager.getTransaction(definition);
        }

        @Override
        public void commit(TransactionStatus status) {
            transactionManager.commit(status);
        }

        @Override
        public void rollback(TransactionStatus status) {
            transactionManager.rollback(status);
        }
    }

    @Test
    void theReadIsRetriedUpToTheConfiguredAttempts() throws SQLException {
        try (Connection writing = writingTransaction()) {
            writing.commit();
        }
        Flaky once = new Flaky(1);
        Flaky always = new Flaky(Integer.MAX_VALUE);

        assertThat(reader(once, Duration.ofMillis(200), 2).read(itemId, reservationId)).isEqualTo(presentResult());
        assertThat(reader(always, Duration.ofMillis(200), 3).read(itemId, reservationId).outcome())
                .isEqualTo(ReservationReader.Outcome.UNKNOWN);
        assertThat(once.calls).hasValue(2);
        assertThat(always.calls).hasValue(3);
    }

    @Test
    void theLockTimeoutDoesNotStayOnThePooledConnection() {
        shortReader().read(itemId, reservationId);

        assertThat(jdbc.queryForObject("SHOW lock_timeout", String.class)).isEqualTo("0");
    }
}
