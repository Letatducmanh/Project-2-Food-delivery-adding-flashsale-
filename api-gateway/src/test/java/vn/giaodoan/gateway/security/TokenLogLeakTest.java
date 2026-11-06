package vn.giaodoan.gateway.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.reactive.socket.client.ReactorNettyWebSocketClient;
import reactor.core.publisher.Mono;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;
import vn.giaodoan.gateway.support.TestTokenFactory;

/**
 * Không rò token (research.md mục 3 việc 10): log DEBUG của mọi thành phần liên quan và thân phản hồi lỗi
 * không chứa token, cả khi yêu cầu thành công lẫn bị từ chối, qua {@code Authorization} lẫn {@code ?access_token=}.
 */
@ExtendWith(OutputCaptureExtension.class)
@TestPropertySource(properties = {
        "logging.level.org.springframework.cloud.gateway=DEBUG",
        "logging.level.reactor.netty=DEBUG",
        "logging.level.org.springframework.security=DEBUG",
        "logging.level.vn.giaodoan.gateway=DEBUG"})
class TokenLogLeakTest extends GatewayIntegrationTest {

    @Test
    void noTokenAppearsInLogsOrErrorBodies(CapturedOutput output) {
        String good = TestTokenFactory.valid("9", "CUSTOMER");
        String expired = TestTokenFactory.token().expired().build();
        String wrongSignature = TestTokenFactory.token().signedWithOtherKey().build();
        List<String> tokens = List.of(good, expired, wrongSignature);
        List<String> responseBodies = new ArrayList<>();

        // Authorization: thành công, hết hạn, sai chữ ký
        withToken(good).get().uri("/api/order-service/ping").exchange().expectStatus().isOk();
        responseBodies.add(body(withToken(expired).get().uri("/api/order-service/ping").exchange()
                .expectStatus().isUnauthorized()));
        responseBodies.add(body(withToken(wrongSignature).get().uri("/api/order-service/ping").exchange()
                .expectStatus().isUnauthorized()));

        // access_token trên URL: route thường (bị bỏ qua → 401), bắt tay WebSocket thành công và bị từ chối
        responseBodies.add(body(anonymous().get().uri("/api/order-service/ping?access_token=" + good).exchange()
                .expectStatus().isUnauthorized()));
        responseBodies.add(body(anonymous().get().uri("/api/notification-service/ws?access_token=" + expired)
                .header("Connection", "Upgrade").header("Upgrade", "websocket")
                .header("Sec-WebSocket-Version", "13").header("Sec-WebSocket-Key", "dGhlIHNhbXBsZSBub25jZQ==")
                .exchange().expectStatus().isUnauthorized()));
        new ReactorNettyWebSocketClient().execute(
                        URI.create("ws://localhost:" + port() + "/api/notification-service/ws?access_token=" + good),
                        new HttpHeaders(),
                        session -> session.close())
                .block(Duration.ofSeconds(10));

        // Bỏ log của chính client HTTP/WebSocket trong JVM test (nó phải ghi URL mà test gọi); giữ mọi log của gateway
        Pattern clientLogger = Pattern.compile("\\] r\\.(netty|n)\\.http\\.client\\.");
        String logs = output.getAll().lines()
                .filter(line -> !(clientLogger.matcher(line).find() && line.contains(":" + port())))
                .collect(Collectors.joining("\n"));
        assertThat(logs).as("log phải có nội dung DEBUG để phép kiểm có ý nghĩa").contains("DEBUG");
        for (String token : tokens) {
            String[] parts = token.split("\\.");
            for (String piece : new String[] {token, parts[1], parts[2]}) {
                assertThat(logs).as("log không chứa token hay mảnh của nó").doesNotContain(piece);
                responseBodies.forEach(body -> assertThat(body).doesNotContain(piece));
            }
        }
    }

    private static String body(org.springframework.test.web.reactive.server.WebTestClient.ResponseSpec response) {
        byte[] bytes = response.expectBody().returnResult().getResponseBody();
        return bytes == null ? "" : new String(bytes, StandardCharsets.UTF_8);
    }

    @SuppressWarnings("unused")
    private static Mono<Void> unused() {
        return Mono.empty();
    }
}
