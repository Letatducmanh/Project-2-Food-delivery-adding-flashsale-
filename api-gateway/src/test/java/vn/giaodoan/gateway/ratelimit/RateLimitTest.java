package vn.giaodoan.gateway.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.reactive.server.EntityExchangeResult;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.socket.WebSocketMessage;
import org.springframework.web.reactive.socket.client.ReactorNettyWebSocketClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;
import vn.giaodoan.gateway.support.RedisTestSupport;
import vn.giaodoan.gateway.support.TestTokenFactory;

class RateLimitTest extends GatewayIntegrationTest {

    private static final String PATH = "/api/order-service/ping";
    private static final String WS_PATH = "/api/notification-service/ws";

    @BeforeEach
    @AfterEach
    void cleanRedis() {
        RedisTestSupport.start();
        RedisTestSupport.flushAll();
    }

    @Test
    void userOverBurstGets429StandardErrorWhileAnotherUserIsUnaffected() {
        String userA = TestTokenFactory.valid("rl-a", "CUSTOMER");

        Burst burst = burst(userA, PATH, 60);

        assertThat(burst.count(429)).as("có yêu cầu bị 429").isGreaterThan(0);
        // Script Lua của Gateway tính theo GIÂY NGUYÊN (request_rate_limiter.lua nhận epoch giây): mỗi lần đợt gọi
        // đi qua một ranh giới giây, bộ đếm hồi nguyên 10 token một lần. Chặn trên = burstCapacity (20) cộng
        // 10 token cho mỗi ranh giới giây có thể gặp (tối đa floor(thời gian/1s) + 1).
        assertThat(burst.count(200)).as("số yêu cầu qua")
                .isLessThanOrEqualTo(20 + 10 * (burst.elapsed.toSeconds() + 1));

        EntityExchangeResult<byte[]> rejected = firstRejected(userA);
        assertStandardError(rejected, "TOO_MANY_REQUESTS");
        assertThat(rejected.getResponseHeaders().getFirst("X-RateLimit-Remaining")).isEqualTo("0");

        withToken(TestTokenFactory.valid("rl-b", "CUSTOMER")).get().uri(PATH).exchange().expectStatus().isOk();
    }

    @Test
    void userCanCallAgainAfterBucketRefills() throws InterruptedException {
        String userA = TestTokenFactory.valid("rl-refill", "CUSTOMER");
        burst(userA, PATH, 60);
        assertThat(firstRejected(userA).getStatus().value()).isEqualTo(429);

        Thread.sleep(1500);

        withToken(userA).get().uri(PATH).exchange().expectStatus().isOk();
    }

    @Test
    void successfulResponseCarriesRateLimitHeaders() {
        withToken(TestTokenFactory.valid("rl-headers", "CUSTOMER")).get().uri(PATH)
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals("X-RateLimit-Burst-Capacity", "20")
                .expectHeader().valueEquals("X-RateLimit-Replenish-Rate", "10")
                .expectHeader().valueEquals("X-RateLimit-Requested-Tokens", "1")
                .expectHeader().exists("X-RateLimit-Remaining");
    }

    @Test
    void counterLivesInRedisUnderRouteAndUserKey() {
        withToken(TestTokenFactory.valid("rl-redis", "CUSTOMER")).get().uri(PATH).exchange().expectStatus().isOk();

        assertThat(RedisTestSupport.keys("request_rate_limiter.*").lines().toList())
                .containsExactlyInAnyOrder(
                        "request_rate_limiter.{order-service.user:rl-redis}.tokens",
                        "request_rate_limiter.{order-service.user:rl-redis}.timestamp");
    }

    @Test
    void webSocketHandshakeOverLimitIs429BeforeUpgrade() {
        String token = TestTokenFactory.valid("rl-ws", "CUSTOMER");
        ReactorNettyWebSocketClient client = new ReactorNettyWebSocketClient();
        URI uri = URI.create("ws://localhost:" + port() + WS_PATH + "?access_token=" + token);

        List<String> outcomes = Flux.range(0, 40)
                .flatMap(i -> client.execute(uri, session -> session.close())
                        .thenReturn("ok")
                        .onErrorResume(error -> Mono.just(error.getMessage())), 40)
                .collectList()
                .block(Duration.ofSeconds(20));

        assertThat(outcomes.stream().filter(outcome -> outcome.contains("429")).count())
                .as("bắt tay bị 429 trước khi nâng cấp giao thức").isGreaterThan(0);
        assertThat(outcomes.stream().filter("ok"::equals).count()).as("bắt tay thành công")
                .isGreaterThan(0).isLessThanOrEqualTo(30); // 20 + 10 token hồi khi qua một ranh giới giây
    }

    @Test
    void stompFramesAfterHandshakeAreNotCounted() {
        String sub = "rl-stomp";
        String token = TestTokenFactory.valid(sub, "CUSTOMER");
        URI uri = URI.create("ws://localhost:" + port() + WS_PATH + "?access_token=" + token);
        AtomicReference<String> reply = new AtomicReference<>();

        new ReactorNettyWebSocketClient().execute(uri, new HttpHeaders(), session -> {
                    Flux<WebSocketMessage> frames = Flux.range(0, 50)
                            .map(i -> session.textMessage(i == 0
                                    ? "CONNECT\naccept-version:1.2\n\n\0"
                                    : "SEND\ndestination:/queue/x\n\nframe" + i + "\0"));
                    return session.send(frames)
                            .thenMany(session.receive().take(1).map(WebSocketMessage::getPayloadAsText))
                            .doOnNext(reply::set)
                            .then();
                })
                .block(Duration.ofSeconds(10));

        assertThat(reply.get()).startsWith("CONNECTED");
        // Bắt tay đã đếm 1 yêu cầu; 49 khung còn lại không đếm. Yêu cầu này đếm thêm 1: còn khoảng 18 token.
        String remaining = withToken(token).get().uri(PATH)
                .exchange()
                .expectStatus().isOk()
                .returnResult(String.class).getResponseHeaders().getFirst("X-RateLimit-Remaining");
        assertThat(Integer.parseInt(remaining)).isGreaterThanOrEqualTo(15);
    }

    // --- tiện ích -------------------------------------------------------------------------------------------

    private record Burst(List<Integer> statuses, Duration elapsed) {
        long count(int status) {
            return statuses.stream().filter(s -> s == status).count();
        }
    }

    /** Gửi {@code n} yêu cầu đồng thời bằng token cho trước và thu mã trạng thái. */
    private Burst burst(String token, String path, int n) {
        WebClient webClient = WebClient.builder()
                .baseUrl("http://localhost:" + port())
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .build();
        long start = System.nanoTime();
        List<Integer> statuses = Flux.range(0, n)
                .flatMap(i -> webClient.get().uri(path)
                        .exchangeToMono(response -> response.releaseBody().thenReturn(response.statusCode().value())), 20)
                .collectList()
                .block(Duration.ofSeconds(20));
        return new Burst(statuses, Duration.ofNanos(System.nanoTime() - start));
    }

    /**
     * Gọi liên tiếp ngay sau đợt dồn cho tới khi gặp 429. Token hồi theo bước 10 mỗi lần qua ranh giới giây
     * (script Lua tính theo giây nguyên), nên nếu đợt gọi này vừa qua ranh giới, 10 lần đầu có thể đều qua:
     * thử tới 30 lần (khoảng 0,3 giây, qua tối đa một ranh giới giây nữa) để chắc chắn gặp 429.
     */
    private EntityExchangeResult<byte[]> firstRejected(String token) {
        WebTestClient client = withToken(token);
        EntityExchangeResult<byte[]> result = null;
        for (int i = 0; i < 30; i++) {
            result = client.get().uri(PATH).exchange().expectBody().returnResult();
            if (result.getStatus().value() == 429) {
                break;
            }
        }
        assertThat(result.getStatus().value()).as("gặp 429 ngay sau khi hết token").isEqualTo(429);
        return result;
    }
}
