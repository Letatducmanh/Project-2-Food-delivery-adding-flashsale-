package vn.giaodoan.flashsale.reservation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import vn.giaodoan.flashsale.web.ErrorCode;

/**
 * C7 (tính năng 014, T059; A10): Redis ngừng trả lời giữa lúc 20 luồng đang mua, 3 lần. Lệnh đang nằm trên đường truyền có
 * thể chạy sau khi Redis trở lại nên tổng suất chỉ đòi {@code <=}; lượt giữ chỉ được có khi Redis đã xác nhận. Test đỏ của
 * đột biến B2.
 */
@TestPropertySource(properties = {"spring.data.redis.timeout=500ms", "spring.data.redis.connect-timeout=500ms"})
class PurchaseRedisOutageRaceTest extends PurchaseConcurrencyTestBase {

    private static final int THREADS = 20;
    private static final int TOTAL = 100_000;

    private static void await(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        assertThat(condition.getAsBoolean()).as("chờ quá lâu").isTrue();
    }

    /** Kết nối đầu tiên của JVM có thể lâu hơn 500 ms: làm ấm trước khi đo. */
    private void warmUp() throws InterruptedException {
        await(() -> {
            try {
                return "PONG".equals(redis.getConnectionFactory().getConnection().ping());
            } catch (RuntimeException ex) {
                return false;
            }
        });
    }

    @Test
    void anOutageInTheMiddleOfTheRaceNeverCreatesAReservationRedisDidNotConfirm() throws Exception {
        warmUp();
        for (int iteration = 0; iteration < 3; iteration++) {
            long itemId = newItem(TOTAL, 1);
            ConcurrentLinkedQueue<Answer> answers = new ConcurrentLinkedQueue<>();
            AtomicInteger sent = new AtomicInteger();
            AtomicInteger successes = new AtomicInteger();
            AtomicInteger unavailable = new AtomicInteger();
            AtomicBoolean stop = new AtomicBoolean();

            try (ExecutorService pool = Executors.newFixedThreadPool(THREADS)) {
                for (int thread = 0; thread < THREADS; thread++) {
                    pool.execute(() -> {
                        while (!stop.get()) {
                            // mỗi khách hai yêu cầu để "mỗi khách tối đa một lượt" có cái mà bắt
                            Answer answer = buy(service, itemId, new Buy(1000 + sent.getAndIncrement() / 2, 1));
                            answers.add(answer);
                            if (answer.succeeded()) {
                                successes.incrementAndGet();
                            } else if (answer.refusal() == ErrorCode.RESERVATION_UNAVAILABLE) {
                                unavailable.incrementAndGet();
                            }
                        }
                    });
                }
                try {
                    await(() -> successes.get() >= 40);
                    pauseRedis();
                    Thread.sleep(1500);
                    unpauseRedis();
                    int afterOutage = successes.get();
                    await(() -> successes.get() >= afterOutage + 40);
                } finally {
                    stop.set(true);
                    unpauseRedis();
                }
            }
            // lệnh còn trên đường truyền lúc Redis dừng chạy xong rồi mới đếm
            Thread.sleep(1000);

            List<Answer> all = new ArrayList<>(answers);
            assertThat(all).extracting(Answer::unexpected).containsOnlyNulls();
            assertThat(unavailable.get()).as("lần %d: sự cố phải rơi vào giữa cuộc đua", iteration).isPositive();
            assertDatabaseInvariants(itemId, TOTAL, all);
            assertThat(stock(itemId) + reservedQuantity(itemId)).as("fs:stock + số đã giữ <= tổng suất")
                    .isLessThanOrEqualTo(TOTAL);
            assertThat(fixtures.reservationCount(itemId)).as("lượt giữ chỉ có khi Redis đã xác nhận")
                    .isLessThanOrEqualTo(spy.reserved());
        }
    }
}
