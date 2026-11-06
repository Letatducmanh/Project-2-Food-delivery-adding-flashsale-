package vn.giaodoan.gateway.routing;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;

/**
 * Hai route chỉ được thêm bằng thuộc tính cấu hình (không sửa mã), đúng như cách thêm service mới (SC-006):
 * {@code moi-service} có instance tĩnh, {@code vang-service} không có instance nào.
 * Danh sách route ở đây thay thế danh sách của application.yml; sáu route thật đã được RoutingIntegrationTest kiểm.
 */
@TestPropertySource(properties = {
        "spring.cloud.gateway.server.webflux.routes[0].id=moi-service",
        "spring.cloud.gateway.server.webflux.routes[0].uri=lb://moi-service",
        "spring.cloud.gateway.server.webflux.routes[0].predicates[0]=Path=/api/moi-service/**",
        "spring.cloud.gateway.server.webflux.routes[0].filters[0]=StripPrefix=2",
        "spring.cloud.gateway.server.webflux.routes[1].id=vang-service",
        "spring.cloud.gateway.server.webflux.routes[1].uri=lb://vang-service",
        "spring.cloud.gateway.server.webflux.routes[1].predicates[0]=Path=/api/vang-service/**",
        "spring.cloud.gateway.server.webflux.routes[1].filters[0]=StripPrefix=2"})
class LoadBalancedRoutingTest extends GatewayIntegrationTest {

    @DynamicPropertySource
    static void newServiceInstance(DynamicPropertyRegistry registry) {
        registry.add("spring.cloud.discovery.client.simple.instances.moi-service[0].uri", () -> mock().baseUrl());
    }

    @Test
    void newRouteAddedByConfigurationOnlyIsReachable() {
        client().get().uri("/api/moi-service/ping")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.path").isEqualTo("/ping");
    }

    @Test
    void serviceWithoutInstanceIs503StandardError() {
        assertStandardError(client().get().uri("/api/vang-service/ping").exchange(), 503, "SERVICE_UNAVAILABLE");
    }
}
