package vn.giaodoan.gateway.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;
import vn.giaodoan.gateway.support.RedisTestSupport;

/**
 * Route ảnh quán công khai không có {@code RequestRateLimiter} (specs/007-anh-mo-ta-quan/contracts/gateway-delta.md mục
 * 1.2; research.md D70; SC-007): một trang danh sách quán có nhiều logo, tải một lượt không được nhận {@code 429}. Giống
 * route ảnh món ({@link DishImageRouteRateLimitTest}). Phương thức khác tới cùng đường rơi xuống route chung và còn giới
 * hạn tần suất; các đường công khai khác (ví dụ {@code cuisine-types}) cũng còn.
 */
class RestaurantImageRouteRateLimitTest extends GatewayIntegrationTest {

    private static final String BASE = "/api/restaurant-service";

    @BeforeEach
    @AfterEach
    void cleanRedis() {
        RedisTestSupport.start();
        RedisTestSupport.flushAll();
    }

    @ParameterizedTest(name = "30 GET liên tiếp tới /restaurants/42/{0} không có 429")
    @ValueSource(strings = {"logo", "cover"})
    void thirtyConsecutiveCallsFromOneAddressNeverGet429(String kind) {
        WebClient webClient = WebClient.builder().baseUrl("http://localhost:" + port()).build();

        // Tuần tự từ một địa chỉ: 30 lượt lớn hơn burstCapacity 20 của route chung
        List<Integer> statuses = Flux.range(0, 30)
                .concatMap(i -> webClient.get().uri(BASE + "/restaurants/42/" + kind)
                        .exchangeToMono(r -> r.releaseBody().thenReturn(r.statusCode().value())))
                .collectList()
                .block(Duration.ofSeconds(30));

        assertThat(statuses).hasSize(30).containsOnly(200);
    }

    @ParameterizedTest(name = "GET /restaurants/42/{0} không có tiêu đề giới hạn tần suất")
    @ValueSource(strings = {"logo", "cover"})
    void noRateLimitHeadersOnTheImageRoute(String kind) {
        anonymous().get().uri(BASE + "/restaurants/42/" + kind)
                .exchange()
                .expectStatus().isOk()
                .expectHeader().doesNotExist("X-RateLimit-Remaining");
    }

    @ParameterizedTest(name = "{0} tới /restaurants/42/logo rơi route chung và còn giới hạn")
    @ValueSource(strings = {"POST", "DELETE"})
    void otherMethodsOnTheSamePathFallToTheCommonRouteAndKeepTheLimit(String method) {
        anonymous().method(org.springframework.http.HttpMethod.valueOf(method)).uri(BASE + "/restaurants/42/logo")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().exists("X-RateLimit-Remaining");
    }

    @Test
    void otherPublicPathsKeepTheRateLimit() {
        anonymous().get().uri(BASE + "/cuisine-types")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().exists("X-RateLimit-Remaining");
    }

    @Test
    void theDishImageRouteOf005StillHasNoRateLimit() {
        anonymous().get().uri(BASE + "/dishes/31/image")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().doesNotExist("X-RateLimit-Remaining");
    }
}
