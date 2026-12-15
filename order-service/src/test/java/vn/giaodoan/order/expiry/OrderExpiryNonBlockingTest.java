package vn.giaodoan.order.expiry;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import vn.giaodoan.order.support.PaymentOrderFixtures;

/**
 * Bộ hủy đơn quá hạn KHÔNG chờ dòng đang bị khóa (spec FR-304; research.md D157; bổ sung ngoài tasks.md T100–T103, khối
 * 4B bước 0). {@code OrderExpiryParallelTest} vẫn xanh nếu bỏ {@code SKIP LOCKED}: luồng kia chỉ chờ, PostgreSQL kiểm lại
 * điều kiện sau khi có khóa, cập nhật có điều kiện giữ mỗi đơn hủy đúng một lần. Test này giữ khóa một giao dịch riêng
 * (kết nối riêng, {@code autocommit = false}) trên đơn quá hạn SỚM NHẤT của MỖI loại rồi gọi {@code runOnce} ở luồng khác:
 * có {@code SKIP LOCKED} thì lượt bỏ qua hai dòng đó, hủy các đơn còn lại và kết thúc ngay; không có thì chờ khóa và quá
 * hạn chờ của test.
 */
class OrderExpiryNonBlockingTest extends OrderExpiryIntegrationTest {

    private static final Instant T0 = Instant.parse("2026-12-09T03:00:00Z");
    private static final Instant NOW = T0.plus(Duration.ofHours(2));
    private static final Duration WAIT = Duration.ofSeconds(10);

    @Autowired
    OrderExpiryService service;

    @Autowired
    DataSource dataSource;

    private PaymentOrderFixtures fixtures;

    private long unpaid(long deadlineOffsetSeconds) {
        return fixtures.insert(PaymentOrderFixtures.order().createdAt(T0)
                .paymentDeadline(T0.plusSeconds(600 + deadlineOffsetSeconds)));
    }

    private long awaiting(long deadlineOffsetSeconds) {
        return fixtures.insert(PaymentOrderFixtures.order().cod().status("PENDING_CONFIRMATION").createdAt(T0)
                .confirmDeadline(T0.plusSeconds(600 + deadlineOffsetSeconds)));
    }

    private Map<String, Object> row(long id) {
        return jdbc.queryForMap("SELECT * FROM orders WHERE id = ?", id);
    }

    private String status(long id) {
        return jdbc.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, id);
    }

    private int history(long id) {
        return jdbc.queryForObject("SELECT count(*) FROM order_status_history WHERE order_id = ?", Integer.class, id);
    }

    private int cancelledEvents(long id) {
        return jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE aggregate_id = ?"
                + " AND event_type = 'OrderCancelled'", Integer.class, Long.toString(id));
    }

    @Test
    void aSweepSkipsRowsLockedByAnotherTransactionInsteadOfWaitingAndCancelsThemOnTheNextRun() throws Exception {
        fixtures = new PaymentOrderFixtures(jdbc);
        // đơn đầu của mỗi loại là đơn hạn sớm nhất, nên là dòng mà câu chọn "một dòng sớm nhất" gặp đầu tiên
        long lockedUnpaid = unpaid(0);
        long otherUnpaidA = unpaid(10);
        long otherUnpaidB = unpaid(20);
        long lockedAwaiting = awaiting(0);
        long otherAwaitingA = awaiting(10);
        long otherAwaitingB = awaiting(20);
        List<Long> others = List.of(otherUnpaidA, otherUnpaidB, otherAwaitingA, otherAwaitingB);
        List<Long> locked = List.of(lockedUnpaid, lockedAwaiting);
        Map<Long, Map<String, Object>> lockedBefore = Map.of(lockedUnpaid, row(lockedUnpaid), lockedAwaiting,
                row(lockedAwaiting));
        clock.setInstant(NOW);

        ExecutorService pool = Executors.newSingleThreadExecutor();
        Future<?> sweep = null;
        Connection holder = dataSource.getConnection();
        try {
            holder.setAutoCommit(false);
            try (Statement lock = holder.createStatement()) {
                lock.execute("SELECT id FROM orders WHERE id IN (" + lockedUnpaid + ", " + lockedAwaiting
                        + ") FOR UPDATE");
            }

            sweep = pool.submit(() -> service.runOnce(NOW));
            try {
                sweep.get(WAIT.toSeconds(), TimeUnit.SECONDS);
            } catch (TimeoutException e) {
                throw new AssertionError("runOnce phải bỏ qua dòng đang bị khóa và kết thúc trong " + WAIT
                        + ", nhưng vẫn chờ khóa (thiếu SKIP LOCKED?)", e);
            }

            // đơn khác đã hủy, hai đơn đang bị khóa còn nguyên
            for (long id : others) {
                assertThat(status(id)).as("đơn %s", id).isEqualTo("CANCELLED");
                assertThat(cancelledEvents(id)).as("OrderCancelled của đơn %s", id).isEqualTo(1);
            }
            for (long id : locked) {
                assertThat(row(id)).as("dòng đơn bị khóa %s", id).isEqualTo(lockedBefore.get(id));
                assertThat(history(id)).as("lịch sử của đơn bị khóa %s", id).isEqualTo(1);
                assertThat(cancelledEvents(id)).as("OrderCancelled của đơn bị khóa %s", id).isZero();
            }
        } finally {
            // luôn nhả khóa trước, để luồng quét (nếu còn chờ khóa) thoát và không làm treo Spring context
            try {
                holder.rollback();
            } catch (SQLException ignored) {
                // đóng kết nối bên dưới cũng nhả khóa
            }
            try {
                holder.close();
            } catch (SQLException ignored) {
                // không còn gì để dọn
            }
            if (sweep != null) {
                sweep.cancel(true);
            }
            pool.shutdownNow();
            pool.awaitTermination(15, TimeUnit.SECONDS);
        }

        // sau khi nhả khóa, lượt kế tiếp hủy hai đơn đó, mỗi đơn đúng một lần
        service.runOnce(NOW);
        service.runOnce(NOW);
        for (long id : locked) {
            assertThat(status(id)).as("đơn đã nhả khóa %s", id).isEqualTo("CANCELLED");
            assertThat(cancelledEvents(id)).as("OrderCancelled của đơn đã nhả khóa %s", id).isEqualTo(1);
            assertThat(history(id)).isEqualTo(2);
        }
        for (long id : others) {
            assertThat(cancelledEvents(id)).as("OrderCancelled của đơn %s sau hai lượt nữa", id).isEqualTo(1);
        }
    }
}
