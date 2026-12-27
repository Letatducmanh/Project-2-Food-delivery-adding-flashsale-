package vn.giaodoan.flashsale.reconcile;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;

import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;

/**
 * Job đối soát đang đứng chờ khóa dòng món thì phiên khác vẫn mở và đóng đúng nhịp (tính năng 015, T097; research.md D240;
 * FR-406). Hai bộ lập lịch THẬT, đồng hồ thật.
 */
// DirtiesContext: đóng ngữ cảnh sau lớp này để hai bộ lập lịch không tiếp tục chạy trên database dùng chung
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
        "app.flashsale.lifecycle.enabled=true", "app.flashsale.lifecycle.interval=200ms",
        "app.flashsale.reconcile.enabled=true", "app.flashsale.reconcile.interval=200ms"})
@Timeout(120)
class ReconcileDoesNotDelayLifecycleTest extends FlashSaleIntegrationTest {

    private static final Duration BOUND = Duration.ofMillis(200).plusSeconds(10);

    @Autowired
    private DataSource dataSource;

    private Connection lock;

    @AfterEach
    void releaseTheLock() throws SQLException {
        if (lock != null) {
            lock.close();
        }
    }

    @Test
    void aSessionIsOpenedAndClosedWhileTheReconciliationIsBlocked() throws Exception {
        blockTheReconciliation();
        assertThat(waitingOnTheItemLock(Duration.ofSeconds(10))).as("job đối soát đang bị chặn").isTrue();

        Instant start = Instant.now().plusSeconds(2);
        Instant end = start.plusSeconds(3);
        long id = fixtures.insertSession("Phiên tự động", start, end, "SCHEDULED");
        RESTAURANT.putOpenRestaurant(144, "Bún Chả Hàng Mành", 77, 15_000).putSellableDish(901, 144, "Bún chả",
                50_000);
        fixtures.insertItem(id, 901, 144, 77, 10, "APPROVED");

        Instant openedAt = awaitStatus(id, "ACTIVE");
        Instant endedAt = awaitStatus(id, "ENDED");

        assertThat(Duration.between(start, openedAt)).isLessThan(BOUND);
        assertThat(Duration.between(end, endedAt)).isLessThan(BOUND);
        assertThat(waitingOnTheItemLock(Duration.ZERO)).as("job đối soát vẫn bị chặn suốt thời gian đó").isTrue();
    }

    /** Một phiên đủ điều kiện đối soát có dòng món đang bị giữ khóa. Đánh dấu trước để job không chạy kịp trước khóa. */
    private void blockTheReconciliation() throws SQLException {
        Instant past = Instant.now().minusSeconds(3600);
        long session = fixtures.insertSession("Phiên cũ", past.minusSeconds(3600), past, "ENDED");
        jdbc.update("UPDATE flash_sale_sessions SET reconciled_at = now() WHERE id = ?", session);
        long item = fixtures.insertApprovedItem(session, 902, 10, 5, null);
        lock = dataSource.getConnection();
        lock.setAutoCommit(false);
        try (PreparedStatement statement = lock
                .prepareStatement("SELECT id FROM flash_sale_items WHERE id = ? FOR NO KEY UPDATE")) {
            statement.setLong(1, item);
            statement.executeQuery();
        }
        jdbc.update("UPDATE flash_sale_sessions SET reconciled_at = NULL WHERE id = ?", session);
    }

    private boolean waitingOnTheItemLock(Duration limit) throws InterruptedException {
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

    private Instant awaitStatus(long sessionId, String expected) throws InterruptedException {
        Instant deadline = Instant.now().plusSeconds(20);
        while (Instant.now().isBefore(deadline)) {
            if (expected.equals(fixtures.sessionStatus(sessionId))) {
                return Instant.now();
            }
            Thread.sleep(25);
        }
        throw new AssertionError("phiên " + sessionId + " không thành " + expected + ", hiện là "
                + fixtures.sessionStatus(sessionId));
    }
}
