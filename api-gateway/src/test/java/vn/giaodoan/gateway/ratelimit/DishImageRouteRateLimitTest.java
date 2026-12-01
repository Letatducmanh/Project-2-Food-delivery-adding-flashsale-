package vn.giaodoan.gateway.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;
import vn.giaodoan.gateway.support.RedisTestSupport;

/**
 * Route ảnh món công khai không có {@code RequestRateLimiter} (specs/005-thuc-don/contracts/gateway-delta.md mục 3.2;
 * research.md D22 điểm 4, phương án A đã duyệt): một trang thực đơn có hơn 20 ảnh công khai không được nhận {@code 429}
 * ngay lần tải đầu. Giống hai route VNPay ({@link PublicVnpayRouteTest}). Các đường công khai khác (ví dụ
 * {@code cuisine-types}) vẫn qua route chung và còn giới hạn tần suất.
 */
class DishImageRouteRateLimitTest extends GatewayIntegrationTest {

    private static final String IMAGE = "/api/restaurant-service/dishes/31/image";

    @BeforeEach
    @AfterEach
    void cleanRedis() {
        RedisTestSupport.start();
        RedisTestSupport.flushAll();
    }

    @Test
    void thirtyConsecutiveCallsFromOneAddressNeverGet429() {
        WebClient webClient = WebClient.builder().baseUrl("http://localhost:" + port()).build();

        // Tuần tự từ một địa chỉ: 30 lượt lớn hơn burstCapacity 20 của route chung
        List<Integer> statuses = Flux.range(0, 30)
                .concatMap(i -> webClient.get().uri(IMAGE)
                        .exchangeToMono(r -> r.releaseBody().thenReturn(r.statusCode().value())))
                .collectList()
                .block(Duration.ofSeconds(30));

        assertThat(statuses).hasSize(30).containsOnly(200);
    }

    @Test
    void noRateLimitHeadersOnTheImageRoute() {
        anonymous().get().uri(IMAGE)
                .exchange()
                .expectStatus().isOk()
                .expectHeader().doesNotExist("X-RateLimit-Remaining");
    }

    @Test
    void otherPublicPathsKeepTheRateLimit() {
        anonymous().get().uri("/api/restaurant-service/cuisine-types")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().exists("X-RateLimit-Remaining");
    }
}
