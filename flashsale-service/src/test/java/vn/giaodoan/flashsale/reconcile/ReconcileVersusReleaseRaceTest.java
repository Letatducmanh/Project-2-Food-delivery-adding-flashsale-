package vn.giaodoan.flashsale.reconcile;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import vn.giaodoan.flashsale.support.LogCapture;

/**
 * Hoàn kho và đối soát cùng một món (tính năng 015, T095; US3 kịch bản 9; FR-306). Hoàn kho bằng sự kiện
 * {@code OrderCancelled} trên một lượt {@code ORDERED} đã quá hạn: lượt {@code RESERVED} sẽ bị điều kiện chờ chặn trước,
 * làm test rỗng. Hai ca đầu dừng hoàn kho ở hai điểm ngay quanh script Redis nên kết quả không phụ thuộc may rủi.
 */
@Tag("concurrency")
@Timeout(180)
class ReconcileVersusReleaseRaceTest extends ReconciliationTestBase {

    private final CountDownLatch paused = new CountDownLatch(1);
    private final CountDownLatch resume = new CountDownLatch(1);

    private Runnable pause() {
        return () -> {
            paused.countDown();
            try {
                resume.await(30, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        };
    }

    /** Redis đã cộng lại suất nhưng giao dịch hoàn kho chưa commit. */
    @Test
    void aReleasePausedAfterTheRedisStepIsNotSeenHalfway() throws Exception {
        ActiveSession session = ended(0);
        long itemId = item(session, 10);
        UUID held = reservation(session, itemId, 2, "ORDERED");
        spy.afterRollback(pause());

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<?> release = pool.submit(() -> cancelOrderOf(held));
            Future<?> reconcile;
            try {
                assertThat(paused.await(10, TimeUnit.SECONDS)).as("hoàn kho đã chạy script").isTrue();
                reconcile = pool.submit(this::run);
                waitUpToThreeSeconds(reconcile);
            } finally {
                resume.countDown();
            }
            release.get(20, TimeUnit.SECONDS);
            reconcile.get(20, TimeUnit.SECONDS);
        }

        assertThat(rows(itemId)).containsExactly(line(10, 10, 0, 0));
        assertThat(statusOf(held)).isEqualTo("RELEASED");
    }

    /** Cơ sở dữ liệu đã đổi trong giao dịch, Redis chưa được cộng lại. */
    @Test
    void aReleasePausedBeforeTheRedisStepHoldsTheReconciliationBack() throws Exception {
        ActiveSession session = ended(0);
        long itemId = item(session, 10);
        UUID held = reservation(session, itemId, 2, "ORDERED");
        spy.beforeRollback(pause());

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<?> release = pool.submit(() -> cancelOrderOf(held));
            Future<?> reconcile;
            try {
                assertThat(paused.await(10, TimeUnit.SECONDS)).as("hoàn kho đã tới script").isTrue();
                reconcile = pool.submit(this::run);
                waitUpToThreeSeconds(reconcile);

                assertThat(rows(itemId)).as("đối soát chưa được ghi gì khi hoàn kho còn dở").isEmpty();
                assertThat(reconciledAt(session)).isNull();
            } finally {
                resume.countDown();
            }
            release.get(20, TimeUnit.SECONDS);
            reconcile.get(20, TimeUnit.SECONDS);
        }

        assertThat(rows(itemId)).containsExactly(line(10, 10, 0, 0));
        assertThat(statusOf(held)).isEqualTo("RELEASED");
    }

    @Test
    void twentyConcurrentRoundsNeverShowAFalseDifference() throws Exception {
        long deadlocks = deadlocks();
        try (ExecutorService pool = Executors.newFixedThreadPool(2); LogCapture logs = new LogCapture()) {
            for (int round = 0; round < 20; round++) {
                ActiveSession session = ended(round);
                long itemId = item(session, 10);
                UUID held = reservation(session, itemId, 2, "ORDERED");
                CountDownLatch start = new CountDownLatch(1);
                List<Future<Void>> both = List.<Runnable>of(() -> cancelOrderOf(held), this::run).stream()
                        .map(action -> pool.submit(() -> {
                            start.await(10, TimeUnit.SECONDS);
                            action.run();
                            return (Void) null;
                        })).toList();
                start.countDown();
                for (Future<Void> running : both) {
                    running.get(30, TimeUnit.SECONDS);
                }

                // Đối soát đi trước thì ghi (10, 8, 2), hoàn kho đi trước thì ghi (10, 10, 0); cả hai đều lệch 0
                assertThat(rows(itemId)).as("lượt %d", round).singleElement()
                        .satisfies(row -> assertThat(row.difference()).isZero());
                assertThat(statusOf(held)).isEqualTo("RELEASED");
                assertThat(fixtures.soldQuantity(itemId)).isZero();
            }
            assertThat(logs.text()).doesNotContain("Đối soát lệch").doesNotContainIgnoringCase("deadlock")
                    .doesNotContain("40P01").doesNotContain("CannotAcquireLock");
        }
        assertThat(deadlocks()).as("số khóa chết PostgreSQL ghi nhận").isEqualTo(deadlocks);
    }

    private static void waitUpToThreeSeconds(Future<?> future) throws InterruptedException, ExecutionException {
        try {
            future.get(3, TimeUnit.SECONDS);
        } catch (TimeoutException ignored) {
            // Đối soát đang đứng chờ khóa dòng món: đúng như mong đợi
        }
    }

    private long deadlocks() {
        return jdbc.queryForObject("SELECT deadlocks FROM pg_stat_database WHERE datname = current_database()",
                Long.class);
    }
}
