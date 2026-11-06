package vn.giaodoan.gateway.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.reactive.server.EntityExchangeResult;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;
import vn.giaodoan.gateway.support.RedisTestSupport;

/**
 * Hành vi THỰC TẾ của {@code RequestRateLimiter} (Spring Cloud Gateway 5.0.4) khi Redis không trả lời,
 * quan sát ngày 2026-10-31 và ghi ở research.md mục 3 việc 3: bộ giới hạn <b>cho qua</b> (fail-open), không trả
 * lỗi, chờ hết timeout Redis (500ms) rồi chuyển tiếp yêu cầu; header {@code X-RateLimit-Remaining} là {@code -1}.
 * Các test dưới đây khẳng định đúng hành vi đó để thất bại nếu bản Gateway sau này đổi.
 *
 * <p>Route {@code /api/public-limited/**} là route công khai nên không bị kiểm tra thu hồi (cần Redis) chặn
 * trước; nhờ đó quan sát được riêng bộ giới hạn.
 */
class RedisFailureRateLimitTest extends GatewayIntegrationTest {

    @BeforeEach
    @AfterEach
    void restoreRedis() {
        RedisTestSupport.start();
        RedisTestSupport.flushAll();
    }

    @Test
    void rateLimiterFailsOpenWhenRedisDoesNotAnswer() {
        RedisTestSupport.stop();

        long start = System.nanoTime();
        EntityExchangeResult<byte[]> result = anonymous().get().uri("/api/public-limited/ping")
                .exchange().expectBody().returnResult();
        Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

        assertThat(result.getStatus().value()).as("cho qua, không chặn").isEqualTo(200);
        assertThat(result.getResponseHeaders().getFirst("X-RateLimit-Remaining"))
                .as("-1 là dấu hiệu bộ giới hạn không đọc được bộ đếm").isEqualTo("-1");
        assertThat(new String(result.getResponseBody())).as("yêu cầu tới được service giả").contains("pong");
        assertThat(elapsed).as("chờ timeout Redis rồi cho qua").isBetween(Duration.ofMillis(300), Duration.ofSeconds(3));
    }

    @Test
    void routeThatNeedsLoginIs503NotFailOpenBecauseRevocationCheckNeedsRedis() {
        RedisTestSupport.stop();

        long start = System.nanoTime();
        assertStandardError(client().get().uri("/api/order-service/ping").exchange(), 503, "SERVICE_UNAVAILABLE");

        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(2));
    }

    @Test
    void limiterCountsAgainOnceRedisIsBack() {
        RedisTestSupport.stop();
        anonymous().get().uri("/api/public-limited/ping").exchange().expectStatus().isOk();
        RedisTestSupport.start();

        String remaining = anonymous().get().uri("/api/public-limited/ping")
                .exchange().expectStatus().isOk()
                .returnResult(String.class).getResponseHeaders().getFirst("X-RateLimit-Remaining");

        assertThat(Integer.parseInt(remaining)).as("đã đếm lại bình thường").isGreaterThanOrEqualTo(0);
    }
}
