package vn.giaodoan.gateway.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.reactive.server.WebTestClient;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;
import vn.giaodoan.gateway.support.TestTokenFactory;

/** Thứ tự chuỗi bảo mật (research.md mục 3 việc 13): mã truy vết → CORS → bị chặn → công khai → WebSocket → mặc định. */
class SecurityChainOrderTest extends GatewayIntegrationTest {

    private static final String ORIGIN = "http://localhost:5173";

    @Test
    void expiredTokenOnPublicRouteIsNotRejected() {
        withToken(TestTokenFactory.token().expired().build()).get().uri("/api/payment-service/vnpay/ipn")
                .exchange()
                .expectStatus().isOk();
    }

    @Test
    void deniedPathWithoutTokenIs403NotUnauthenticated() {
        assertStandardError(anonymous().get().uri("/api/identity-service/actuator/health").exchange(),
                403, "FORBIDDEN");
    }

    @Test
    void deniedPathWithTokenIs403() {
        assertStandardError(client().get().uri("/api/identity-service/actuator/health").exchange(),
                403, "FORBIDDEN");
    }

    @Test
    void deniedPathCoversBaseAndSubPaths() {
        assertStandardError(anonymous().get().uri("/api/order-service/actuator").exchange(), 403, "FORBIDDEN");
        assertStandardError(anonymous().get().uri("/api/order-service/actuator/env").exchange(), 403, "FORBIDDEN");
    }

    @Test
    void preflightToProtectedRouteIsNeither401Nor403AndHasCorsAndCorrelationId() {
        anonymous().options().uri("/api/order-service/ping")
                .header(HttpHeaders.ORIGIN, ORIGIN)
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "authorization,x-correlation-id")
                .exchange()
                .expectStatus().value(status -> assertThat(status).isNotIn(401, 403))
                .expectHeader().valueEquals(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, ORIGIN)
                .expectHeader().exists("X-Correlation-Id");
    }

    @Test
    void preflightFromUnknownOriginIsRejectedWithoutAllowOrigin() {
        anonymous().options().uri("/api/order-service/ping")
                .header(HttpHeaders.ORIGIN, "http://evil.example")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET")
                .exchange()
                .expectHeader().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN);
    }

    @Test
    void actualResponseExposesCorrelationAndRateLimitHeaders() {
        WebTestClient.ResponseSpec response = client().get().uri("/api/order-service/ping")
                .header(HttpHeaders.ORIGIN, ORIGIN)
                .exchange()
                .expectStatus().isOk();

        String exposed = response.returnResult(String.class).getResponseHeaders()
                .getFirst(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS);
        assertThat(exposed).isNotNull().contains(
                "X-Correlation-Id",
                "X-RateLimit-Remaining",
                "X-RateLimit-Replenish-Rate",
                "X-RateLimit-Burst-Capacity",
                "X-RateLimit-Requested-Tokens");
    }

    @Test
    void errorResponseAlsoCarriesCorsHeaders() {
        anonymous().method(HttpMethod.GET).uri("/api/order-service/ping")
                .header(HttpHeaders.ORIGIN, ORIGIN)
                .exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().valueEquals(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, ORIGIN);
    }
}
