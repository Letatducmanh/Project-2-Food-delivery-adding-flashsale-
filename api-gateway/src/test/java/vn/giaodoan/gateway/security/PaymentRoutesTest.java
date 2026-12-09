package vn.giaodoan.gateway.security;

import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.reactive.server.WebTestClient;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;
import vn.giaodoan.gateway.support.RedisTestSupport;
import vn.giaodoan.gateway.support.TestTokenFactory;

/**
 * Luật truy cập của payment-service ở Gateway (tính năng 011, research.md D158, contracts/contract-deltas.md mục 5):
 * {@code /payments} và {@code /payments/**} chỉ {@code CUSTOMER}; {@code /vnpay/ipn} công khai (không token, không giới
 * hạn tần suất); {@code /vnpay/return} không còn công khai nên cần token; mọi đường khác của payment-service cần token;
 * {@code /actuator/**} luôn {@code 403}. payment-service tự kiểm lại vai trò.
 */
class PaymentRoutesTest extends GatewayIntegrationTest {

    private static final String BASE = "/api/payment-service";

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
                Arguments.of(HttpMethod.POST, "/payments/orders/1/payment-link"),
                Arguments.of(HttpMethod.GET, "/payments/orders/1"),
                Arguments.of(HttpMethod.GET, "/payments"),
                Arguments.of(HttpMethod.GET, "/payments/anything/else"));
    }

    // ----- khách qua được, danh tính lấy từ token -----

    @ParameterizedTest(name = "CUSTOMER {0} {1} → chuyển tiếp")
    @MethodSource("customerCalls")
    void aCustomerReachesThePaymentPaths(HttpMethod method, String path) {
        call(as("42", "CUSTOMER"), method, BASE + path)
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.method").isEqualTo(method.name())
                .jsonPath("$.path").isEqualTo(path)
                .jsonPath("$.headers['x-user-id'][0]").isEqualTo("42")
                .jsonPath("$.headers['x-user-roles'][0]").isEqualTo("CUSTOMER");
    }

    // ----- vai trò khác → 403 -----

    static Stream<Arguments> otherRolesOnPaymentPaths() {
        return customerCalls().flatMap(call -> Stream.of("MERCHANT", "ADMIN")
                .map(role -> Arguments.of(role, call.get()[0], call.get()[1])));
    }

    @ParameterizedTest(name = "{0} {1} {2} → 403 FORBIDDEN")
    @MethodSource("otherRolesOnPaymentPaths")
    void aMerchantOrAnAdminOnThePaymentPathsIs403(String role, HttpMethod method, String path) {
        assertStandardError(call(as("7", role), method, BASE + path), 403, "FORBIDDEN");
    }

    // ----- không token → 401 -----

    @ParameterizedTest(name = "không token {0} {1} → 401 UNAUTHENTICATED")
    @MethodSource("customerCalls")
    void withoutATokenEveryPaymentPathIs401(HttpMethod method, String path) {
        assertStandardError(call(anonymous(), method, BASE + path), 401, "UNAUTHENTICATED");
    }

    // ----- IPN công khai -----

    @Test
    void theIpnPathIsPublicAndIdentityHeadersAreNotInvented() {
        anonymous().get().uri(BASE + "/vnpay/ipn?vnp_ResponseCode=00")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.path").isEqualTo("/vnpay/ipn")
                .jsonPath("$.headers['x-user-id']").doesNotExist()
                .jsonPath("$.headers['x-user-roles']").doesNotExist();
    }

    // ----- mọi đường khác của payment-service cần token -----

    static Stream<String> otherPaymentServicePaths() {
        return Stream.of("/vnpay/return", "/vnpay/return?vnp_ResponseCode=00", "/vnpay", "/vnpay/ipn/extra",
                "/refunds", "/something-else", "/payments-admin");
    }

    @ParameterizedTest(name = "không token GET {0} → 401")
    @MethodSource("otherPaymentServicePaths")
    void everyOtherPaymentServicePathNeedsAToken(String path) {
        assertStandardError(anonymous().get().uri(BASE + path).exchange(), 401, "UNAUTHENTICATED");
    }

    @Test
    void theReturnPathIsNotPublicAnyMore() {
        assertStandardError(anonymous().get().uri(BASE + "/vnpay/return").exchange(), 401, "UNAUTHENTICATED");
    }

    // ----- actuator luôn 403 -----

    @ParameterizedTest(name = "{0} /actuator/health → 403")
    @MethodSource("everyKindOfCaller")
    void theActuatorPathIsAlways403(String caller) {
        WebTestClient client = caller.equals("anonymous") ? anonymous() : as("42", caller);
        assertStandardError(client.get().uri(BASE + "/actuator/health").exchange(), 403, "FORBIDDEN");
    }

    static Stream<String> everyKindOfCaller() {
        return Stream.of("anonymous", "CUSTOMER", "MERCHANT", "ADMIN");
    }
}
