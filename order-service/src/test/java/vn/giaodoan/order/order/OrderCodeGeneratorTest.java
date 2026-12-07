package vn.giaodoan.order.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import vn.giaodoan.order.support.OrderIntegrationTest;
import vn.giaodoan.order.web.ErrorCode;

/** Mã đơn {@code DH} + {@code yyMMdd} (giờ Việt Nam) + 4 số theo ngày, bộ đếm Redis (research.md D86). */
class OrderCodeGeneratorTest extends OrderIntegrationTest {

    @Autowired
    OrderCodeGenerator generator;

    @Test
    void formatIsDhDateAndFourZeroPaddedDigits() {
        clock.setInstant(Instant.parse("2026-12-07T03:00:00Z"));

        assertThat(generator.next()).isEqualTo("DH2612070001");
        assertThat(generator.next()).isEqualTo("DH2612070002");
    }

    @Test
    void theDayFollowsVietnamTime() {
        clock.setInstant(Instant.parse("2026-12-06T23:30:00Z"));

        assertThat(generator.next()).isEqualTo("DH2612070001");

        clock.setInstant(Instant.parse("2026-12-06T16:59:59Z"));
        assertThat(generator.next()).isEqualTo("DH2612060001");
    }

    @Test
    void eachDayHasItsOwnCounterThatExpiresAfterAbout48Hours() {
        clock.setInstant(Instant.parse("2026-12-07T03:00:00Z"));
        generator.next();
        generator.next();
        clock.setInstant(Instant.parse("2026-12-08T03:00:00Z"));

        assertThat(generator.next()).isEqualTo("DH2612080001");
        assertThat(redis("GET", "order:code-seq:261207")).isEqualTo("2");
        long ttl = Long.parseLong(redis("TTL", "order:code-seq:261207"));
        assertThat(ttl).isGreaterThan(172_700).isLessThanOrEqualTo(172_800);
    }

    @Test
    void theExpiryIsSetOnceAndNotPushedBackByLaterCodes() {
        clock.setInstant(Instant.parse("2026-12-07T03:00:00Z"));
        generator.next();
        redis("EXPIRE", "order:code-seq:261207", "1000");

        generator.next();

        assertThat(Long.parseLong(redis("TTL", "order:code-seq:261207"))).isLessThanOrEqualTo(1000);
    }

    @Test
    void oneHundredConcurrentCallsGetOneHundredDistinctCodes() throws Exception {
        clock.setInstant(Instant.parse("2026-12-07T03:00:00Z"));
        ExecutorService pool = Executors.newFixedThreadPool(100);
        CountDownLatch start = new CountDownLatch(1);
        Set<String> codes = ConcurrentHashMap.newKeySet();
        List<Future<?>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < 100; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    codes.add(generator.next());
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get(30, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(codes).hasSize(100).allMatch(code -> code.matches("DH261207\\d{4}"));
        assertThat(codes).contains("DH2612070001", "DH2612070100");
    }

    @Test
    void beyond9999CodesADayTheGeneratorIsExhausted() {
        clock.setInstant(Instant.parse("2026-12-07T03:00:00Z"));
        redis("SET", "order:code-seq:261207", "9998");

        assertThat(generator.next()).isEqualTo("DH2612079999");
        assertThatThrownBy(generator::next).isInstanceOfSatisfying(OrderCodeExhaustedException.class, ex -> {
            assertThat(ex.status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
            assertThat(ex.code()).isEqualTo(ErrorCode.ORDER_CODE_EXHAUSTED);
            assertThat(ex.getMessage()).isEqualTo("Hệ thống tạm ngưng nhận đơn trong ngày");
        });
    }
}
