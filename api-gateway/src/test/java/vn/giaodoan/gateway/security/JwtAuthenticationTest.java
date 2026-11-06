package vn.giaodoan.gateway.security;

import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;

import com.nimbusds.jose.JWSAlgorithm;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.test.web.reactive.server.WebTestClient;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;
import vn.giaodoan.gateway.support.TestTokenFactory;

class JwtAuthenticationTest extends GatewayIntegrationTest {

    private static final String PATH = "/api/order-service/ping";

    static Stream<Arguments> invalidTokens() {
        return Stream.of(
                token("hết hạn", () -> TestTokenFactory.token().expired().build()),
                token("sai chữ ký", () -> TestTokenFactory.token().signedWithOtherKey().build()),
                token("sai định dạng", TestTokenFactory::malformed),
                token("thiếu sub", () -> TestTokenFactory.token().withoutSubject().build()),
                token("thiếu jti", () -> TestTokenFactory.token().withoutJti().build()),
                token("thiếu iat", () -> TestTokenFactory.token().withoutIssuedAt().build()),
                token("thuật toán RS512", () -> TestTokenFactory.token().algorithm(JWSAlgorithm.RS512).build()));
    }

    private static Arguments token(String label, Supplier<String> token) {
        return Arguments.of(label, token);
    }

    @Test
    void validTokenPasses() {
        client().get().uri(PATH).exchange().expectStatus().isOk();
    }

    @ParameterizedTest(name = "token {0} → 401")
    @MethodSource("invalidTokens")
    void invalidTokenIs401WithoutCallerCorrelationId(String label, Supplier<String> token) {
        assertStandardError(withToken(token.get()).get().uri(PATH).exchange(), 401, "UNAUTHENTICATED");
    }

    @ParameterizedTest(name = "token {0} → 401, giữ X-Correlation-Id do người gọi gửi")
    @MethodSource("invalidTokens")
    void invalidTokenIs401WithCallerCorrelationId(String label, Supplier<String> token) {
        String sent = UUID.randomUUID().toString();

        WebTestClient.ResponseSpec response = withToken(token.get()).get().uri(PATH)
                .header("X-Correlation-Id", sent)
                .exchange();

        assertStandardError(response, 401, "UNAUTHENTICATED");
        response.expectHeader().valueEquals("X-Correlation-Id", sent);
    }

    @Test
    void noTokenIs401() {
        assertStandardError(anonymous().get().uri(PATH).exchange(), 401, "UNAUTHENTICATED");
    }

    @Test
    void noTokenWithCallerCorrelationIdKeepsItAsTraceId() {
        String sent = UUID.randomUUID().toString();

        WebTestClient.ResponseSpec response = anonymous().get().uri(PATH)
                .header("X-Correlation-Id", sent)
                .exchange();

        assertStandardError(response, 401, "UNAUTHENTICATED");
        response.expectHeader().valueEquals("X-Correlation-Id", sent);
    }

    @Test
    void noTokenOnNonexistentPathIs401NotNotFound() {
        assertStandardError(anonymous().get().uri("/khong-co-route").exchange(), 401, "UNAUTHENTICATED");
    }

    @Test
    void validTokenOnNonexistentPathIs404() {
        // 404 chỉ dành cho yêu cầu đã xác thực (contracts/gateway-http.md mục 4)
        assertStandardError(client().get().uri("/khong-co-route").exchange(), 404, "NOT_FOUND");
    }
}
