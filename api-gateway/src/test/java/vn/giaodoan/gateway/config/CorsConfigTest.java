package vn.giaodoan.gateway.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;

/**
 * Header CORS cho phép (specs/009-giao-dien-dat-hang-cod/research.md D127): trình duyệt đặt hàng gửi
 * {@code Idempotency-Key}, preflight phải qua; header lạ vẫn bị từ chối.
 */
class CorsConfigTest extends GatewayIntegrationTest {

    private static final String ORIGIN = "http://localhost:5173";

    @Test
    void preflightWithIdempotencyKeyFromAllowedOriginIsAccepted() {
        String allowed = anonymous().options().uri("/api/order-service/orders")
                .header(HttpHeaders.ORIGIN, ORIGIN)
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "authorization,content-type,idempotency-key")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, ORIGIN)
                .returnResult(String.class).getResponseHeaders()
                .getFirst(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS);

        assertThat(allowed).isNotNull();
        assertThat(allowed.toLowerCase()).contains("idempotency-key");
    }

    @Test
    void preflightWithUnknownHeaderIsRejected() {
        anonymous().options().uri("/api/order-service/orders")
                .header(HttpHeaders.ORIGIN, ORIGIN)
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "x-header-la")
                .exchange()
                .expectStatus().isForbidden()
                .expectHeader().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN)
                .expectHeader().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS);
    }
}
