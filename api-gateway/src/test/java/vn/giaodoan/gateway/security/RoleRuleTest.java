package vn.giaodoan.gateway.security;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.TestPropertySource;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;
import vn.giaodoan.gateway.support.TestTokenFactory;

/**
 * Hai luật vai trò chỉ có trong test: {@code /echo} cần ADMIN (mọi phương thức) và {@code /status/**}
 * chỉ cần MERCHANT cho phương thức DELETE (phương thức khác chỉ cần đăng nhập).
 */
@TestPropertySource(properties = {
        "app.gateway.role-rules[0].pattern=/api/order-service/echo",
        "app.gateway.role-rules[0].roles[0]=ADMIN",
        "app.gateway.role-rules[1].pattern=/api/order-service/status/**",
        "app.gateway.role-rules[1].methods[0]=DELETE",
        "app.gateway.role-rules[1].roles[0]=MERCHANT"})
class RoleRuleTest extends GatewayIntegrationTest {

    @Test
    void customerOnAdminRouteIs403StandardError() {
        assertStandardError(
                withToken(TestTokenFactory.valid("1", "CUSTOMER")).get().uri("/api/order-service/echo").exchange(),
                403, "FORBIDDEN");
    }

    @Test
    void adminOnAdminRoutePasses() {
        withToken(TestTokenFactory.valid("2", "ADMIN")).get().uri("/api/order-service/echo")
                .exchange().expectStatus().isOk();
    }

    @Test
    void userWithSeveralRolesPassesWhenOneMatches() {
        withToken(TestTokenFactory.valid("3", "CUSTOMER", "ADMIN")).get().uri("/api/order-service/echo")
                .exchange().expectStatus().isOk();
    }

    @Test
    void ruleWithMethodAppliesOnlyToThatMethod() {
        var customer = withToken(TestTokenFactory.valid("1", "CUSTOMER"));

        customer.get().uri("/api/order-service/status/200").exchange().expectStatus().isOk();
        assertStandardError(
                customer.method(HttpMethod.DELETE).uri("/api/order-service/status/200").exchange(),
                403, "FORBIDDEN");
        withToken(TestTokenFactory.valid("4", "MERCHANT")).method(HttpMethod.DELETE)
                .uri("/api/order-service/status/200").exchange().expectStatus().isOk();
    }

    @Test
    void routeWithoutRuleOnlyNeedsLogin() {
        withToken(TestTokenFactory.valid("1", "CUSTOMER")).get().uri("/api/order-service/ping")
                .exchange().expectStatus().isOk();
    }
}
