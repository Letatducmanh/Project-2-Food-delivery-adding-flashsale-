package vn.giaodoan.gateway.routing;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;

class RoutingIntegrationTest extends GatewayIntegrationTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "identity-service", "restaurant-service", "order-service",
            "payment-service", "flashsale-service", "notification-service"})
    void forwardsToServiceAndStripsTwoSegments(String service) {
        client().get().uri("/api/" + service + "/ping")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("pong")
                // Dịch vụ nhận /ping, không phải /api/<tên>/ping
                .jsonPath("$.path").isEqualTo("/ping");
    }

    @Test
    void keepsNestedPathAfterStripPrefix() {
        // Service giả có /status/{mã}: nhận được đường dẫn nhiều đoạn (/status/201) thì mới trả 201
        client().get().uri("/api/order-service/status/201")
                .exchange()
                .expectStatus().isEqualTo(201);
    }

    @Test
    void unknownPathWithTokenIs404StandardError() {
        assertStandardError(client().get().uri("/khong-co-route").exchange(), 404, "NOT_FOUND");
    }
}
