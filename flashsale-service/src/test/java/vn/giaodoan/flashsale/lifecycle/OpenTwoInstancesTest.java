package vn.giaodoan.flashsale.lifecycle;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;

/**
 * Hai bản service cùng chạy bộ lập lịch (tasks.md T060; FR-305, FR-306, SC-005, SC-012; research.md D192): hai đối tượng
 * {@code LifecycleService} RIÊNG (cùng datasource, cùng Redis) gọi {@code runOnce} SONG SONG bằng {@code CountDownLatch}.
 * Mỗi phiên {@code ACTIVE} đúng một lần, đúng MỘT dòng outbox; bên thua nhận "0 dòng" và bỏ qua im lặng, không lỗi. Hai khung
 * giờ không chồng nhau nên 20 phiên là 20 vòng nối tiếp, mỗi vòng cả hai bản cùng đóng phiên trước và cùng mở phiên mới.
 * Là test đỏ của ĐỘT BIẾN M5 (biến thể (a): bỏ cả điều kiện {@code status} và {@code version} ở câu UPDATE mở).
 */
class OpenTwoInstancesTest extends LifecycleTestBase {

    private static final int SESSIONS = 20;

    @Test
    void twentySessionsAreEachOpenedAndClosedExactlyOnceByTwoServiceInstances() throws Exception {
        jdbc.update("DELETE FROM flash_sale_sessions WHERE id = ?", sessionId);
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < SESSIONS; i++) {
            Instant start = START.plus(Duration.ofHours(i));
            long id = fixtures.insertSession("Phiên " + i, start, start.plus(Duration.ofMinutes(30)), "SCHEDULED");
            RESTAURANT.putSellableDish(2000 + i, RESTAURANT_ID, "Món " + i, 50_000);
            fixtures.insertItem(id, 2000 + i, RESTAURANT_ID, MERCHANT, 10, "APPROVED");
            ids.add(id);
        }
        LifecycleService first = newLifecycleService();
        LifecycleService second = newLifecycleService();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int i = 0; i < SESSIONS; i++) {
                Instant now = START.plus(Duration.ofHours(i)).plusSeconds(1);
                CountDownLatch ready = new CountDownLatch(2);
                CountDownLatch go = new CountDownLatch(1);
                Future<LifecycleSummary> a = pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return first.runOnce(now);
                });
                Future<LifecycleSummary> b = pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return second.runOnce(now);
                });
                ready.await();
                go.countDown();
                LifecycleSummary resultA = a.get();
                LifecycleSummary resultB = b.get();

                long id = ids.get(i);
                assertThat(statusOf(id)).as("vòng %d: phiên mở", i).isEqualTo("ACTIVE");
                assertThat(resultA.opened() + resultB.opened()).as("vòng %d: đúng một bản mở", i).isEqualTo(1);
                assertThat(resultA.failedSessionIds()).as("vòng %d: bản một không lỗi", i).isEmpty();
                assertThat(resultB.failedSessionIds()).as("vòng %d: bản hai không lỗi", i).isEmpty();
                assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE aggregate_id = ?",
                        Integer.class, Long.toString(id))).as("vòng %d: đúng một dòng outbox", i).isEqualTo(1);
                assertThat(fixtures.sessionVersion(id)).as("vòng %d: version chỉ tăng một lần", i).isEqualTo(1);
                if (i > 0) {
                    assertThat(statusOf(ids.get(i - 1))).as("vòng %d: phiên trước đã đóng", i).isEqualTo("ENDED");
                    assertThat(resultA.closed() + resultB.closed()).as("vòng %d: đóng đúng một lần", i).isEqualTo(1);
                    assertThat(fixtures.sessionVersion(ids.get(i - 1))).as("vòng %d: phiên trước đóng một lần", i)
                            .isEqualTo(2);
                }
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(fixtures.outboxCount()).isEqualTo(SESSIONS);
    }

    @Test
    void twoInstancesRunningTheSameRunAreHarmlessWhenNothingIsDue() throws Exception {
        approvedItem(901, 10);
        LifecycleService first = newLifecycleService();
        LifecycleService second = newLifecycleService();
        Instant now = START.minus(Duration.ofMinutes(2));
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch go = new CountDownLatch(1);
            Future<LifecycleSummary> a = pool.submit(() -> {
                go.await();
                return first.runOnce(now);
            });
            Future<LifecycleSummary> b = pool.submit(() -> {
                go.await();
                return second.runOnce(now);
            });
            go.countDown();
            assertThat(a.get().failedSessionIds()).isEmpty();
            assertThat(b.get().failedSessionIds()).isEmpty();
        } finally {
            pool.shutdownNow();
        }

        assertThat(statusOf(sessionId)).isEqualTo("SCHEDULED");
        assertThat(redis.opsForValue().get("fs:stock:" + jdbc.queryForObject("SELECT id FROM flash_sale_items",
                Long.class))).as("hai bản cùng nạp trước mà tồn kho vẫn đúng").isEqualTo("10");
        assertThat(fixtures.outboxCount()).isZero();
    }
}
