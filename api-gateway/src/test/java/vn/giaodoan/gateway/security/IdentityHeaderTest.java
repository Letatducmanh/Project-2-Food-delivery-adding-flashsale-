package vn.giaodoan.gateway.security;

import org.junit.jupiter.api.Test;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;
import vn.giaodoan.gateway.support.TestTokenFactory;

class IdentityHeaderTest extends GatewayIntegrationTest {

    private static final String ECHO = "/api/order-service/echo";
    /** Đường công khai mặc định (tạm) của VNPay; service giả trả lời giống /echo. */
    private static final String PUBLIC_ECHO = "/api/payment-service/vnpay/ipn";

    @Test
    void serviceReceivesSubAndRolesInContractFormat() {
        withToken(TestTokenFactory.valid("42", "CUSTOMER", "MERCHANT")).get().uri(ECHO)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.headers['x-user-id'].length()").isEqualTo(1)
                .jsonPath("$.headers['x-user-id'][0]").isEqualTo("42")
                .jsonPath("$.headers['x-user-roles'].length()").isEqualTo(1)
                .jsonPath("$.headers['x-user-roles'][0]").isEqualTo("CUSTOMER,MERCHANT");
    }

    @Test
    void emptyRolesGiveEmptyHeaderValue() {
        withToken(TestTokenFactory.valid("7")).get().uri(ECHO)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.headers['x-user-id'][0]").isEqualTo("7")
                .jsonPath("$.headers['x-user-roles'][0]").isEqualTo("");
    }

    @Test
    void spoofedIdentityHeadersAreRemovedOnAuthenticatedRoute() {
        withToken(TestTokenFactory.valid("1", "CUSTOMER")).get().uri(ECHO)
                .header("X-User-Id", "999")
                .header("X-User-Roles", "ADMIN")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.headers['x-user-id'].length()").isEqualTo(1)
                .jsonPath("$.headers['x-user-id'][0]").isEqualTo("1")
                .jsonPath("$.headers['x-user-roles'].length()").isEqualTo(1)
                .jsonPath("$.headers['x-user-roles'][0]").isEqualTo("CUSTOMER");
    }

    @Test
    void spoofedIdentityHeadersAreRemovedOnPublicRoute() {
        anonymous().get().uri(PUBLIC_ECHO)
                .header("X-User-Id", "999")
                .header("X-User-Roles", "ADMIN")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.headers['x-user-id']").doesNotExist()
                .jsonPath("$.headers['x-user-roles']").doesNotExist();
    }

    @Test
    void publicRouteGivesNoIdentityEvenWhenValidTokenIsSent() {
        client().get().uri(PUBLIC_ECHO)
                .header("X-User-Id", "999")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.headers['x-user-id']").doesNotExist()
                .jsonPath("$.headers['x-user-roles']").doesNotExist();
    }
}
