package vn.giaodoan.gateway.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.reactive.server.EntityExchangeResult;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;
import vn.giaodoan.gateway.support.RedisTestSupport;
import vn.giaodoan.gateway.support.TestTokenFactory;

/**
 * Bốn đường đọc công khai của restaurant-service vẫn chịu giới hạn tần suất chung theo địa chỉ (FR-023a;
 * specs/006-khach-xem-quan/contracts/gateway-delta.md mục 2), khác route ảnh món
 * ({@link DishImageRouteRateLimitTest}). Đường công khai không có danh tính nên người gọi có token vẫn bị đếm theo địa
 * chỉ.
 */
class PublicRestaurantRateLimitTest extends GatewayIntegrationTest {

    private static final String BASE = "/api/restaurant-service";

    @BeforeEach
    @AfterEach
    void cleanRedis() {
        RedisTestSupport.start();
        RedisTestSupport.flushAll();
    }

    @ParameterizedTest(name = "{0} có header giới hạn tần suất")
    @ValueSource(strings = {"/restaurants", "/dishes?q=bun", "/restaurants/145", "/restaurants/145/menu"})
    void thePublicPathsCarryTheRateLimitHeaders(String path) {
        anonymous().get().uri(BASE + path)
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals("X-RateLimit-Burst-Capacity", "20")
                .expectHeader().valueEquals("X-RateLimit-Replenish-Rate", "10")
                .expectHeader().exists("X-RateLimit-Remaining");
    }

    @ParameterizedTest(name = "{0} vượt mức dồn thì nhận 429")
    @ValueSource(strings = {"/restaurants", "/dishes?q=bun", "/restaurants/145", "/restaurants/145/menu"})
    void aBurstOverTheCapacityIsRejected(String path) {
        WebClient webClient = WebClient.builder().baseUrl("http://localhost:" + port()).build();
        long start = System.nanoTime();

        List<Integer> statuses = Flux.range(0, 60)
                .flatMap(i -> webClient.get().uri(BASE + path)
                        .exchangeToMono(r -> r.releaseBody().thenReturn(r.statusCode().value())), 20)
                .collectList()
                .block(Duration.ofSeconds(20));
        long seconds = Duration.ofNanos(System.nanoTime() - start).toSeconds();

        assertThat(statuses).hasSize(60).contains(429).containsOnly(200, 429);
        // Bộ đếm tính theo giây nguyên: mỗi ranh giới giây hồi 10 token (xem RateLimitTest)
        assertThat(statuses.stream().filter(status -> status == 200).count())
                .isLessThanOrEqualTo(20 + 10 * (seconds + 1));
        assertStandardError(firstRejected(path), "TOO_MANY_REQUESTS");
    }

    @ParameterizedTest(name = "{0} có token vẫn đếm theo địa chỉ")
    @ValueSource(strings = {"/restaurants", "/dishes?q=bun", "/restaurants/145", "/restaurants/145/menu"})
    void aCallerWithATokenIsStillCountedByAddress(String path) {
        withToken(TestTokenFactory.valid("rl-public", "CUSTOMER")).get().uri(BASE + path)
                .exchange()
                .expectStatus().isOk()
                .expectHeader().exists("X-RateLimit-Remaining");

        assertThat(RedisTestSupport.keys("request_rate_limiter.*").lines().toList())
                .hasSize(2)
                .allSatisfy(key -> assertThat(key)
                        .startsWith("request_rate_limiter.{restaurant-service.ip:")
                        .doesNotContain("user:"));
    }

    /** Gọi tiếp ngay sau đợt dồn cho tới khi gặp 429 (token có thể vừa hồi khi qua ranh giới giây). */
    private EntityExchangeResult<byte[]> firstRejected(String path) {
        WebTestClient client = anonymous();
        EntityExchangeResult<byte[]> result = null;
        for (int i = 0; i < 30; i++) {
            result = client.get().uri(BASE + path).exchange().expectBody().returnResult();
            if (result.getStatus().value() == 429) {
                break;
            }
        }
        assertThat(result.getStatus().value()).as("gặp 429 ngay sau khi hết token").isEqualTo(429);
        return result;
    }
}
