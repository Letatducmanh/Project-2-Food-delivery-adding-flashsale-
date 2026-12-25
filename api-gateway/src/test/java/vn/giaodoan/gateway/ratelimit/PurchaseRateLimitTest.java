package vn.giaodoan.gateway.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.EntityExchangeResult;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;
import vn.giaodoan.gateway.support.RedisTestSupport;
import vn.giaodoan.gateway.support.TestTokenFactory;

/**
 * Giới hạn tần suất riêng của đường mua (tính năng 014, T024; US2-1 đến US2-3, FR-201, SC-006; research.md D217): 2 yêu
 * cầu/giây, dồn 5, theo khách. Script của Gateway tính theo GIÂY NGUYÊN nên chặn trên luôn tính theo số ranh giới giây có
 * thể đã vượt qua, không khẳng định một con số cố định.
 */
class PurchaseRateLimitTest extends GatewayIntegrationTest {

    private static final String PURCHASE = "/api/flashsale-service/reservations";
    private static final String SESSIONS = "/api/flashsale-service/sessions";
    private static final int BURST = 5;
    private static final int RATE = 2;

    @BeforeEach
    @AfterEach
    void cleanRedis() {
        RedisTestSupport.start();
        RedisTestSupport.flushAll();
    }

    @BeforeEach
    void clearRecorder() {
        mock().requests().clear();
    }

    private record Burst(List<Integer> statuses, Duration elapsed) {
        long count(int status) {
            return statuses.stream().filter(s -> s == status).count();
        }
    }

    private Burst buyAtOnce(String token, int n) {
        WebClient webClient = WebClient.builder()
                .baseUrl("http://localhost:" + port())
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .build();
        long start = System.nanoTime();
        List<Integer> statuses = Flux.range(0, n)
                .flatMap(i -> webClient.method(HttpMethod.POST).uri(PURCHASE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .bodyValue("{}")
                        .exchangeToMono(response -> response.releaseBody().thenReturn(response.statusCode().value())), 20)
                .collectList()
                .block(Duration.ofSeconds(20));
        return new Burst(statuses, Duration.ofNanos(System.nanoTime() - start));
    }

    private long purchasesReceived() {
        return mock().requests().rawPaths().stream().filter(path -> path.startsWith("/reservations")).count();
    }

    private EntityExchangeResult<byte[]> buyOnce(String token) {
        return withToken(token).post().uri(PURCHASE).contentType(MediaType.APPLICATION_JSON).bodyValue("{}")
                .exchange().expectBody().returnResult();
    }

    @Test
    void aCustomerOverTheThresholdGets429AndTheRejectedRequestsNeverArrive() {
        String customer = TestTokenFactory.valid("buy-a", "CUSTOMER");

        Burst burst = buyAtOnce(customer, 30);

        assertThat(burst.count(429)).as("có yêu cầu bị 429").isGreaterThan(0);
        assertThat(burst.count(200)).as("số yêu cầu qua")
                .isBetween((long) BURST, BURST + RATE * (burst.elapsed.toSeconds() + 1));
        assertThat(purchasesReceived()).isEqualTo(burst.count(200));

        // đợt gọi nối tiếp ngay sau: trong tối đa vài lần phải gặp 429 với đúng phong bì của Gateway
        EntityExchangeResult<byte[]> rejected = buyOnce(customer);
        for (int i = 0; i < 10 && rejected.getStatus().value() != 429; i++) {
            rejected = buyOnce(customer);
        }
        assertThat(rejected.getStatus().value()).isEqualTo(429);
        assertStandardError(rejected, "TOO_MANY_REQUESTS");

        assertThat(buyOnce(TestTokenFactory.valid("buy-b", "CUSTOMER")).getStatus().value()).isEqualTo(200);
    }

    @Test
    void afterAWaitTheCustomerCanBuyAgain() throws InterruptedException {
        String customer = TestTokenFactory.valid("buy-refill", "CUSTOMER");
        assertThat(buyAtOnce(customer, 30).count(429)).isGreaterThan(0);

        Thread.sleep(1500);

        assertThat(buyOnce(customer).getStatus().value()).isEqualTo(200);
    }

    @Test
    void otherPathsOfTheServiceKeepTheGeneralThresholdAndTheirOwnBucket() {
        String customer = TestTokenFactory.valid("buy-other", "CUSTOMER");
        buyAtOnce(customer, 30);

        withToken(customer).get().uri(SESSIONS).exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals("X-RateLimit-Burst-Capacity", "20")
                .expectHeader().valueEquals("X-RateLimit-Replenish-Rate", "10")
                .expectHeader().valueEquals("X-RateLimit-Remaining", "19");
        // phương thức khác POST trên đường mua đi route chung
        withToken(customer).get().uri(PURCHASE).exchange()
                .expectHeader().valueEquals("X-RateLimit-Burst-Capacity", "20");
    }

    @Test
    void thePurchaseBucketIsNamedAfterItsRouteAndTheUser() {
        assertThat(buyOnce(TestTokenFactory.valid("buy-key", "CUSTOMER")).getStatus().value()).isEqualTo(200);

        assertThat(RedisTestSupport.keys("request_rate_limiter.*").lines().toList())
                .containsExactlyInAnyOrder(
                        "request_rate_limiter.{flashsale-service-purchase.user:buy-key}.tokens",
                        "request_rate_limiter.{flashsale-service-purchase.user:buy-key}.timestamp");
    }

    @Test
    void aBodyOverSixteenKilobytesIs413AndNeverArrives() {
        String customer = TestTokenFactory.valid("buy-size", "CUSTOMER");

        assertStandardError(
                withToken(customer).post().uri(PURCHASE).contentType(MediaType.APPLICATION_OCTET_STREAM)
                        .bodyValue(new byte[17 * 1024]).exchange(),
                413, "PAYLOAD_TOO_LARGE");
        assertThat(purchasesReceived()).isZero();

        withToken(customer).post().uri(PURCHASE).contentType(MediaType.APPLICATION_OCTET_STREAM)
                .bodyValue(new byte[15 * 1024]).exchange().expectStatus().isOk();
    }
}
