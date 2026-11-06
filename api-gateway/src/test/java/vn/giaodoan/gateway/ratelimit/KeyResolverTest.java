package vn.giaodoan.gateway.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;
import vn.giaodoan.gateway.support.RedisTestSupport;
import vn.giaodoan.gateway.support.TestTokenFactory;

/** Khóa đếm lấy từ người dùng đã xác thực hoặc địa chỉ nguồn, không bao giờ từ header {@code X-User-Id}. */
class KeyResolverTest extends GatewayIntegrationTest {

    @BeforeEach
    @AfterEach
    void cleanRedis() {
        RedisTestSupport.start();
        RedisTestSupport.flushAll();
    }

    @Test
    void forgedUserIdHeadersShareTheAuthenticatedUsersBucket() {
        WebClient webClient = WebClient.builder().baseUrl("http://localhost:" + port())
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + TestTokenFactory.valid("kr-a", "CUSTOMER"))
                .build();

        List<Integer> statuses = Flux.range(0, 60)
                .flatMap(i -> webClient.get().uri("/api/order-service/ping")
                        .header("X-User-Id", "forged-" + i)
                        .exchangeToMono(r -> r.releaseBody().thenReturn(r.statusCode().value())), 20)
                .collectList()
                .block(Duration.ofSeconds(20));

        assertThat(statuses).as("giả X-User-Id khác nhau vẫn bị giới hạn chung").contains(429);
        assertThat(RedisTestSupport.keys("request_rate_limiter.*").lines().toList())
                .as("chỉ có bộ đếm của user:kr-a (kèm mã route), không có bộ đếm theo giá trị giả")
                .containsExactlyInAnyOrder(
                        "request_rate_limiter.{order-service.user:kr-a}.tokens",
                        "request_rate_limiter.{order-service.user:kr-a}.timestamp");
    }

    @Test
    void anonymousCallerIsKeyedByAddressEvenWithForgedUserId() {
        anonymous().get().uri("/api/public-limited/ping")
                .header("X-User-Id", "999")
                .exchange()
                .expectStatus().isOk();

        List<String> keys = RedisTestSupport.keys("request_rate_limiter.*").lines().toList();
        assertThat(keys).hasSize(2).allSatisfy(key -> assertThat(key).startsWith("request_rate_limiter.{test-public-limited.ip:"));
        assertThat(keys).noneMatch(key -> key.contains("999") || key.contains("user:"));
    }

    @Test
    void anonymousCallerOverBurstIs429() {
        WebClient webClient = WebClient.builder().baseUrl("http://localhost:" + port()).build();

        List<Integer> statuses = Flux.range(0, 60)
                .flatMap(i -> webClient.get().uri("/api/public-limited/ping")
                        .exchangeToMono(r -> r.releaseBody().thenReturn(r.statusCode().value())), 20)
                .collectList()
                .block(Duration.ofSeconds(20));

        assertThat(statuses).contains(429);
    }
}
