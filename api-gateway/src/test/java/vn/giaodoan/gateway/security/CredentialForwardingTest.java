package vn.giaodoan.gateway.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.web.reactive.socket.WebSocketMessage;
import org.springframework.web.reactive.socket.client.ReactorNettyWebSocketClient;
import reactor.core.publisher.Mono;
import vn.giaodoan.gateway.mockservice.MockWebSocketHandler;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;
import vn.giaodoan.gateway.support.TestTokenFactory;

/** Service phía sau không bao giờ nhận thông tin đăng nhập gốc: không {@code Authorization}, không {@code access_token}. */
class CredentialForwardingTest extends GatewayIntegrationTest {

    @BeforeEach
    void reset() {
        mock().webSocketHandler().reset();
    }

    @Test
    void authenticatedRouteDoesNotForwardAuthorization() {
        client().get().uri("/api/order-service/echo")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.headers.authorization").doesNotExist();
    }

    @Test
    void publicRouteDoesNotForwardAuthorization() {
        client().get().uri("/api/payment-service/vnpay/ipn")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.headers.authorization").doesNotExist();
    }

    @Test
    void authenticatedRouteStripsAccessTokenParameterAndKeepsOthers() {
        String leaked = TestTokenFactory.valid("8", "CUSTOMER");

        client().get().uri("/api/order-service/echo?keep=1&access_token=" + leaked + "&also=2")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.query.access_token").doesNotExist()
                .jsonPath("$.query.keep[0]").isEqualTo("1")
                .jsonPath("$.query.also[0]").isEqualTo("2");
    }

    @Test
    void publicRouteStripsAccessTokenParameter() {
        String leaked = TestTokenFactory.valid("8", "CUSTOMER");

        anonymous().get().uri("/api/payment-service/vnpay/ipn?vnp_Amount=100&access_token=" + leaked)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.query.access_token").doesNotExist()
                .jsonPath("$.query.vnp_Amount[0]").isEqualTo("100");
    }

    @Test
    void onlyAccessTokenParameterLeavesEmptyQuery() {
        client().get().uri("/api/order-service/echo?access_token=" + TestTokenFactory.valid("8", "CUSTOMER"))
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.query.access_token").doesNotExist()
                .jsonPath("$.query.length()").isEqualTo(0);
    }

    @Test
    void webSocketQueryTokenIsNotForwarded() {
        String token = TestTokenFactory.valid("5", "CUSTOMER");

        connect("/api/notification-service/ws?access_token=" + token, new HttpHeaders());

        MockWebSocketHandler.Handshake handshake = mock().webSocketHandler().lastHandshake();
        assertThat(handshake.headers()).doesNotContainKey("authorization");
        assertThat(handshake.query()).as("chuỗi truy vấn nhận được").satisfiesAnyOf(
                query -> assertThat(query).isNull(),
                query -> assertThat(query).doesNotContain("access_token"));
        assertThat(handshake.headers().get("x-user-id")).containsExactly("5");
    }

    @Test
    void webSocketAuthorizationHeaderIsNotForwarded() {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(TestTokenFactory.valid("6", "CUSTOMER"));

        connect("/api/notification-service/ws", headers);

        MockWebSocketHandler.Handshake handshake = mock().webSocketHandler().lastHandshake();
        assertThat(handshake.headers()).doesNotContainKey("authorization");
        assertThat(handshake.headers().get("x-user-id")).containsExactly("6");
    }

    private void connect(String pathAndQuery, HttpHeaders headers) {
        AtomicReference<String> reply = new AtomicReference<>();
        new ReactorNettyWebSocketClient().execute(URI.create("ws://localhost:" + port() + pathAndQuery), headers,
                        session -> session
                                .send(Mono.just(session.textMessage("CONNECT\naccept-version:1.2\n\n\0")))
                                .thenMany(session.receive().take(1).map(WebSocketMessage::getPayloadAsText))
                                .doOnNext(reply::set)
                                .then())
                .block(Duration.ofSeconds(10));
        assertThat(reply.get()).startsWith("CONNECTED");
    }
}
