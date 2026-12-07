package vn.giaodoan.gateway.security;

import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.reactive.server.WebTestClient;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;
import vn.giaodoan.gateway.support.RedisTestSupport;
import vn.giaodoan.gateway.support.TestTokenFactory;

/**
 * Luật vai trò của order-service ở Gateway (tính năng 008, research.md D90, specs/008-order-service/contracts/gateway-delta.md
 * mục 3, G5–G8): {@code /cart}, {@code /cart/**}, {@code /orders}, {@code /orders/**} chỉ {@code CUSTOMER};
 * {@code /merchant/orders}, {@code /merchant/orders/**} chỉ {@code MERCHANT}; không token thì {@code 401}. Luật áp cho
 * mọi phương thức. order-service tự kiểm lại vai trò.
 */
class OrderRoutesTest extends GatewayIntegrationTest {

    private static final String BASE = "/api/order-service";

    @BeforeEach
    @AfterEach
    void cleanRedis() {
        RedisTestSupport.start();
        RedisTestSupport.flushAll();
    }

    private WebTestClient as(String userId, String role) {
        return withToken(TestTokenFactory.valid(userId, role));
    }

    private static WebTestClient.ResponseSpec call(WebTestClient client, HttpMethod method, String path) {
        WebTestClient.RequestBodySpec request = client.method(method).uri(path);
        if (method == HttpMethod.POST || method == HttpMethod.PATCH || method == HttpMethod.PUT) {
            return request.bodyValue("{}").exchange();
        }
        return request.exchange();
    }

    static Stream<Arguments> customerCalls() {
        return Stream.of(
                Arguments.of(HttpMethod.GET, "/cart"),
                Arguments.of(HttpMethod.DELETE, "/cart"),
                Arguments.of(HttpMethod.POST, "/cart/items"),
                Arguments.of(HttpMethod.PATCH, "/cart/items/x"),
                Arguments.of(HttpMethod.DELETE, "/cart/items/x"),
                Arguments.of(HttpMethod.GET, "/orders"),
                Arguments.of(HttpMethod.POST, "/orders"),
                Arguments.of(HttpMethod.GET, "/orders/1"),
                Arguments.of(HttpMethod.POST, "/orders/1/cancel"));
    }

    static Stream<Arguments> merchantCalls() {
        return Stream.of(
                Arguments.of(HttpMethod.GET, "/merchant/orders"),
                Arguments.of(HttpMethod.GET, "/merchant/orders/pending"),
                Arguments.of(HttpMethod.GET, "/merchant/orders/in-progress"),
                Arguments.of(HttpMethod.GET, "/merchant/orders/1"),
                Arguments.of(HttpMethod.POST, "/merchant/orders/1/confirm"),
                Arguments.of(HttpMethod.POST, "/merchant/orders/1/reject"));
    }

    // ----- G5: CUSTOMER qua được, danh tính từ token -----

    @ParameterizedTest(name = "CUSTOMER {0} {1} → chuyển tiếp")
    @MethodSource("customerCalls")
    void aCustomerReachesTheCustomerPaths(HttpMethod method, String path) {
        call(as("42", "CUSTOMER"), method, BASE + path)
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.method").isEqualTo(method.name())
                .jsonPath("$.path").isEqualTo(path)
                .jsonPath("$.headers['x-user-id'][0]").isEqualTo("42")
                .jsonPath("$.headers['x-user-roles'][0]").isEqualTo("CUSTOMER");
    }

    // ----- G6: vai trò khác ở đường của khách → 403 -----

    static Stream<Arguments> otherRolesOnCustomerPaths() {
        return customerCalls().flatMap(call -> Stream.of("MERCHANT", "ADMIN")
                .map(role -> Arguments.of(role, call.get()[0], call.get()[1])));
    }

    @ParameterizedTest(name = "{0} {1} {2} → 403 FORBIDDEN")
    @MethodSource("otherRolesOnCustomerPaths")
    void aMerchantOrAnAdminOnTheCustomerPathsIs403(String role, HttpMethod method, String path) {
        assertStandardError(call(as("7", role), method, BASE + path), 403, "FORBIDDEN");
    }

    // ----- G7: MERCHANT qua được đường của quán; CUSTOMER, ADMIN → 403 -----

    @ParameterizedTest(name = "MERCHANT {0} {1} → chuyển tiếp")
    @MethodSource("merchantCalls")
    void aMerchantReachesTheMerchantPaths(HttpMethod method, String path) {
        call(as("77", "MERCHANT"), method, BASE + path)
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.path").isEqualTo(path)
                .jsonPath("$.headers['x-user-id'][0]").isEqualTo("77")
                .jsonPath("$.headers['x-user-roles'][0]").isEqualTo("MERCHANT");
    }

    static Stream<Arguments> otherRolesOnMerchantPaths() {
        return merchantCalls().flatMap(call -> Stream.of("CUSTOMER", "ADMIN")
                .map(role -> Arguments.of(role, call.get()[0], call.get()[1])));
    }

    @ParameterizedTest(name = "{0} {1} {2} → 403 FORBIDDEN")
    @MethodSource("otherRolesOnMerchantPaths")
    void aCustomerOrAnAdminOnTheMerchantPathsIs403(String role, HttpMethod method, String path) {
        assertStandardError(call(as("7", role), method, BASE + path), 403, "FORBIDDEN");
    }

    // ----- G8: không token → 401 -----

    static Stream<Arguments> everyOrderCall() {
        return Stream.concat(customerCalls(), merchantCalls());
    }

    @ParameterizedTest(name = "không token {0} {1} → 401 UNAUTHENTICATED")
    @MethodSource("everyOrderCall")
    void withoutATokenEveryOrderPathIs401(HttpMethod method, String path) {
        assertStandardError(call(anonymous(), method, BASE + path), 401, "UNAUTHENTICATED");
    }
}
