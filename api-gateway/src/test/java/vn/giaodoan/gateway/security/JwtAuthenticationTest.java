package vn.giaodoan.gateway.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;

import com.nimbusds.jose.JWSAlgorithm;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.test.web.reactive.server.WebTestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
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

    /**
     * Tự sửa vai trò ở client (specs/004-nha-hang/research.md D13, cách kiểm số 2): token MERCHANT có payload bị đổi
     * {@code roles} thành {@code ["ADMIN"]}, giữ nguyên header và chữ ký cũ, gọi đường Admin của restaurant-service →
     * 401 chứ không phải 200 hay 403, vì chữ ký không còn khớp payload. Ca này kiểm bước xác thực chữ ký, không phụ
     * thuộc luật vai trò của T085.
     */
    @Test
    void aTokenWithTamperedRolesButTheOriginalSignatureIs401() throws Exception {
        String original = TestTokenFactory.valid("42", "MERCHANT");
        String[] parts = original.split("\\.");
        JsonMapper json = JsonMapper.builder().build();
        ObjectNode payload = (ObjectNode) json.readTree(Base64.getUrlDecoder().decode(parts[1]));
        payload.putArray("roles").add("ADMIN");
        String tamperedPayload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(json.writeValueAsString(payload).getBytes(StandardCharsets.UTF_8));
        String tampered = parts[0] + "." + tamperedPayload + "." + parts[2];

        // Điều kiện của ca: payload thật sự đã đổi sang ADMIN, header và chữ ký giữ nguyên, token vẫn đủ ba đoạn
        String[] sentParts = tampered.split("\\.");
        JsonNode sent = json.readTree(Base64.getUrlDecoder().decode(sentParts[1]));
        assertThat(sentParts).hasSize(3);
        assertThat(sent.get("roles")).hasSize(1);
        assertThat(sent.get("roles").get(0).asString()).isEqualTo("ADMIN");
        assertThat(sent.get("sub").asString()).isEqualTo("42");
        assertThat(sentParts[0]).isEqualTo(parts[0]);
        assertThat(sentParts[2]).isEqualTo(parts[2]);
        assertThat(tampered).isNotEqualTo(original);

        assertStandardError(withToken(tampered).get().uri("/api/restaurant-service/admin/restaurants/pending")
                .exchange(), 401, "UNAUTHENTICATED");
    }
}
