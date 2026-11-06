package vn.giaodoan.gateway.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.reactive.socket.WebSocketMessage;
import org.springframework.web.reactive.socket.client.ReactorNettyWebSocketClient;
import reactor.core.publisher.Mono;
import vn.giaodoan.gateway.mockservice.MockWebSocketHandler;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;
import vn.giaodoan.gateway.support.RedisTestSupport;
import vn.giaodoan.gateway.support.TestTokenFactory;

class WebSocketHandshakeTest extends GatewayIntegrationTest {

    private static final String WS_PATH = "/api/notification-service/ws";

    @BeforeEach
    @AfterEach
    void reset() {
        RedisTestSupport.start();
        mock().webSocketHandler().reset();
        RedisTestSupport.flushAll();
    }

    @Test
    void redisNotAnsweringMakesHandshake503FastAndPublicRouteStillWorks() {
        String token = TestTokenFactory.valid("1", "CUSTOMER");
        RedisTestSupport.stop();

        long start = System.nanoTime();
        assertStandardError(handshakeRequest(token), 503, "SERVICE_UNAVAILABLE");
        Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

        assertThat(elapsed).as("503 khi Redis không trả lời").isLessThan(Duration.ofSeconds(2));
        assertThat(mock().webSocketHandler().lastHandshake()).as("không chuyển tiếp bắt tay").isNull();
        anonymous().get().uri("/api/payment-service/vnpay/ipn").exchange().expectStatus().isOk();
    }

    @Test
    void validTokenInQueryConnectsAndForwardsIdentity() {
        String token = TestTokenFactory.valid("42", "CUSTOMER", "MERCHANT");

        String reply = stompConnect(token);

        assertThat(reply).startsWith("CONNECTED");
        MockWebSocketHandler.Handshake handshake = mock().webSocketHandler().lastHandshake();
        assertThat(handshake).isNotNull();
        assertThat(handshake.path()).isEqualTo("/ws");
        assertThat(handshake.headers().get("x-user-id")).containsExactly("42");
        assertThat(handshake.headers().get("x-user-roles")).containsExactly("CUSTOMER,MERCHANT");
    }

    @Test
    void missingTokenIsRejected() {
        assertStandardError(handshakeRequest(null), 401, "UNAUTHENTICATED");
    }

    @Test
    void invalidTokenIsRejected() {
        assertStandardError(handshakeRequest(TestTokenFactory.malformed()), 401, "UNAUTHENTICATED");
        assertStandardError(handshakeRequest(TestTokenFactory.token().expired().build()), 401, "UNAUTHENTICATED");
    }

    @Test
    void revokedTokenIsRejected() {
        String jti = UUID.randomUUID().toString();
        RedisTestSupport.set("auth:blacklist:" + jti, "1", 60);

        assertStandardError(handshakeRequest(TestTokenFactory.token().jti(jti).build()), 401, "UNAUTHENTICATED");
    }

    @Test
    void accessTokenQueryOnNonWebSocketRouteIsIgnoredSoRequestIs401() {
        String token = TestTokenFactory.valid("1", "CUSTOMER");

        assertStandardError(
                anonymous().get().uri("/api/order-service/ping?access_token=" + token).exchange(),
                401, "UNAUTHENTICATED");
    }

    /** Hành vi thật đã quan sát, ghi ở research.md mục 3 việc 5: hai token cùng lúc là yêu cầu không hợp lệ. */
    @Test
    void headerAndQueryTokenTogetherAreRejected() {
        String token = TestTokenFactory.valid("1", "CUSTOMER");

        WebTestClient.ResponseSpec response = withToken(token).get().uri(WS_PATH + "?access_token=" + token)
                .headers(h -> h.addAll(upgradeHeaders())).exchange();

        assertStandardError(response, 401, "UNAUTHENTICATED");
    }

    /** Tham số chỉ được đọc ở GET (bắt tay luôn là GET); phương thức khác bị coi là chưa có token. */
    @Test
    void queryTokenOnNonGetMethodIsIgnored() {
        String token = TestTokenFactory.valid("1", "CUSTOMER");

        assertStandardError(
                anonymous().post().uri(WS_PATH + "?access_token=" + token).exchange(),
                401, "UNAUTHENTICATED");
    }

    @Test
    void authorizationHeaderStillWorksOnWebSocketPath() {
        WebTestClient.ResponseSpec response = withToken(TestTokenFactory.valid("1", "CUSTOMER")).get()
                .uri(WS_PATH).headers(h -> h.addAll(upgradeHeaders())).exchange();

        // Không có tham số access_token nhưng Authorization hợp lệ: qua bảo mật; service giả không phải
        // WebSocket thật nên không kỳ vọng 101 từ client thường, chỉ cần khác 401/403.
        response.expectStatus().value(status -> assertThat(status).isNotIn(401, 403));
    }

    /** Gửi yêu cầu bắt tay (HTTP Upgrade) thô để xem mã từ chối và thân lỗi. */
    private WebTestClient.ResponseSpec handshakeRequest(String tokenOrNull) {
        String uri = tokenOrNull == null ? WS_PATH : WS_PATH + "?access_token=" + tokenOrNull;
        return anonymous().get().uri(uri).headers(h -> h.addAll(upgradeHeaders())).exchange();
    }

    private static org.springframework.http.HttpHeaders upgradeHeaders() {
        org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        headers.put("Connection", List.of("Upgrade"));
        headers.put("Upgrade", List.of("websocket"));
        headers.put("Sec-WebSocket-Version", List.of("13"));
        headers.put("Sec-WebSocket-Key", List.of("dGhlIHNhbXBsZSBub25jZQ=="));
        return headers;
    }

    /** Bắt tay thật bằng client WebSocket, gửi khung CONNECT và trả khung nhận được. */
    private String stompConnect(String token) {
        AtomicReference<String> reply = new AtomicReference<>();
        URI uri = URI.create("ws://localhost:" + port() + WS_PATH + "?access_token=" + token);
        new ReactorNettyWebSocketClient().execute(uri, session -> session
                        .send(Mono.just(session.textMessage("CONNECT\naccept-version:1.2\n\n\0")))
                        .thenMany(session.receive().take(1).map(WebSocketMessage::getPayloadAsText))
                        .doOnNext(reply::set)
                        .then())
                .block(Duration.ofSeconds(10));
        return reply.get();
    }
}
