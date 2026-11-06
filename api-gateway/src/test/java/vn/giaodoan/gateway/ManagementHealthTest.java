package vn.giaodoan.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.web.reactive.server.WebTestClient;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;

/**
 * Cổng quản trị 8081 dùng làm healthcheck của Compose (T027); cổng 8080 không được phục vụ actuator.
 * Trong test cả hai cổng đều ngẫu nhiên.
 */
class ManagementHealthTest extends GatewayIntegrationTest {

    @Value("${local.management.port}")
    private int managementPort;

    @Test
    void managementPortReportsUp() {
        WebTestClient.bindToServer().baseUrl("http://localhost:" + managementPort).build()
                .get().uri("/actuator/health")
                .exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.status").isEqualTo("UP");
    }

    @Test
    void mainPortDoesNotServeHealthWithoutToken() {
        assertStandardError(anonymous().get().uri("/actuator/health").exchange(), 401, "UNAUTHENTICATED");
    }

    @Test
    void mainPortDoesNotServeHealthWithValidToken() {
        assertStandardError(client().get().uri("/actuator/health").exchange(), 404, "NOT_FOUND");
    }
}
