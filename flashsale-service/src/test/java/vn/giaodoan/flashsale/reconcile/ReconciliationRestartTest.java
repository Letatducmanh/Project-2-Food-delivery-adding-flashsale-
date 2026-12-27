package vn.giaodoan.flashsale.reconcile;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.data.redis.RedisConnectionFailureException;

import vn.giaodoan.flashsale.redis.FlashSaleKeys;

/** Dừng giữa chừng và hai bản cùng chạy (tính năng 015, T093; US3 kịch bản 6, 7; FR-305). */
@Tag("concurrency")
@Timeout(120)
class ReconciliationRestartTest extends ReconciliationTestBase {

    @Test
    void aFailedCleanUpIsFinishedLaterWithoutReconcilingAgain() {
        ActiveSession session = ended(0);
        long itemId = item(session, 10);
        reservation(session, itemId, 2, "ORDERED");
        Map<String, String> keys = snapshot();
        spy.failDeleteWith(new RedisConnectionFailureException("test: xóa lỗi"));

        run();

        assertThat(rows(itemId)).containsExactly(line(10, 8, 2, 0));
        assertThat(reconciledAt(session)).as("chưa dọn thì chưa đánh dấu").isNull();
        assertThat(snapshot()).isEqualTo(keys);

        spy.failDeleteWith(null);
        redis.opsForValue().set(FlashSaleKeys.stock(itemId), "1");
        run();

        assertThat(fsKeys()).isEmpty();
        assertThat(reconciledAt(session)).isNotNull();
        assertThat(rows(itemId)).containsExactly(line(10, 8, 2, 0));
    }

    @Test
    void theSecondInstanceSkipsASessionTheFirstOneIsWorkingOn() throws Exception {
        ActiveSession session = ended(0);
        long first = item(session, 5);
        long second = item(session, 5);
        Map<String, String> keys = snapshot();
        ReconciliationService other = secondInstance();
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Connection lock = lockItem(first);
            Future<?> one;
            try {
                one = pool.submit(this::run);
                assertThat(awaitBlockedOnItemLock(Duration.ofSeconds(10))).as("bản thứ nhất đứng ở khóa dòng món")
                        .isTrue();

                pool.submit(() -> other.runOnce(NOW)).get(5, TimeUnit.SECONDS);

                assertThat(rowCount()).isZero();
                assertThat(snapshot()).isEqualTo(keys);
                assertThat(reconciledAt(session)).isNull();
            } finally {
                lock.close();
            }
            one.get(20, TimeUnit.SECONDS);
        }

        assertThat(rows(first)).containsExactly(line(5, 5, 0, 0));
        assertThat(rows(second)).containsExactly(line(5, 5, 0, 0));
    }

    @Test
    void twoInstancesRunningTogetherWriteOneLinePerItem() throws Exception {
        ReconciliationService other = secondInstance();
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            for (int round = 0; round < 20; round++) {
                ActiveSession matching = ended(2 * round);
                long matchingItem = item(matching, 5);
                ActiveSession mismatched = ended(2 * round + 1);
                long mismatchedItem = item(mismatched, 5);
                skewStock(mismatchedItem, -1);
                CountDownLatch start = new CountDownLatch(1);
                List<Future<Void>> runs = List.of(reconciliation, other).stream()
                        .map(service -> pool.submit(() -> {
                            start.await(10, TimeUnit.SECONDS);
                            service.runOnce(NOW);
                            return (Void) null;
                        })).toList();
                start.countDown();
                for (Future<Void> running : runs) {
                    running.get(30, TimeUnit.SECONDS);
                }

                assertThat(rows(matchingItem)).containsExactly(line(5, 5, 0, 0));
                assertThat(rows(mismatchedItem)).containsExactly(line(5, 4, 0, 1));
                assertThat(keysOf(matching, matchingItem)).isEmpty();
                assertThat(keysOf(mismatched, mismatchedItem)).hasSize(3);
                assertThat(reconciledAt(matching)).isNotNull();
                assertThat(reconciledAt(mismatched)).isNotNull();
            }
        }
        assertThat(rowCount()).isEqualTo(40);
    }
}
