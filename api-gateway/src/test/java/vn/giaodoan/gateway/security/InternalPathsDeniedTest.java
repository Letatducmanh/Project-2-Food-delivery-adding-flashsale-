package vn.giaodoan.gateway.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.reactive.server.WebTestClient;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;
import vn.giaodoan.gateway.support.RedisTestSupport;
import vn.giaodoan.gateway.support.TestTokenFactory;

/**
 * Đường nội bộ bị chặn ở Gateway (tính năng 008, research.md D84, specs/008-order-service/contracts/gateway-delta.md mục 2,
 * G1–G4): {@code /api/*}{@code /internal} và {@code /api/*}{@code /internal/**} nằm trong {@code denied-paths}, luôn
 * {@code 403 FORBIDDEN}, kiểm trước xác thực, mọi phương thức, mọi vai trò; route bắt-tất-cả
 * {@code /api/restaurant-service/**} không chuyển tiếp được (service giả không nhận yêu cầu nào). Đường công khai và đường
 * MERCHANT của restaurant-service không hồi quy.
 */
class InternalPathsDeniedTest extends GatewayIntegrationTest {

    private static final String LOOKUP = "/api/restaurant-service/internal/order-lookup?dishIds=1";

    @BeforeEach
    @AfterEach
    void cleanRedis() {
        RedisTestSupport.start();
        RedisTestSupport.flushAll();
    }

    @BeforeEach
    void clearRecorder() {
        mock().requests().clear();
    }

    private void assertNothingInternalReachedTheMock() {
        assertThat(mock().requests().rawPaths())
                .as("đường service giả đã nhận")
                .noneMatch(path -> path.toLowerCase(Locale.ROOT).contains("internal"));
    }

    private WebTestClient as(String role) {
        return withToken(TestTokenFactory.valid("7", role));
    }

    // ----- G1, G2: order-lookup với mọi phương thức, có và không có token -----

    static Stream<Arguments> methodsAndCallers() {
        return Stream.of(HttpMethod.GET, HttpMethod.POST)
                .flatMap(method -> Stream.of("ANONYMOUS", "CUSTOMER", "MERCHANT", "ADMIN")
                        .map(caller -> Arguments.of(method, caller)));
    }

    @ParameterizedTest(name = "{0} order-lookup, {1} → 403 FORBIDDEN")
    @MethodSource("methodsAndCallers")
    void orderLookupIsAlways403AndNeverForwarded(HttpMethod method, String caller) {
        WebTestClient client = caller.equals("ANONYMOUS") ? anonymous() : as(caller);
        WebTestClient.RequestBodySpec request = client.method(method).uri(LOOKUP);
        WebTestClient.ResponseSpec response = method == HttpMethod.POST
                ? request.bodyValue("{}").exchange()
                : request.exchange();

        assertStandardError(response, 403, "FORBIDDEN");
        assertNothingInternalReachedTheMock();
    }

    @ParameterizedTest(name = "HEAD order-lookup, {0} → 403")
    @ValueSource(strings = {"ANONYMOUS", "CUSTOMER", "MERCHANT", "ADMIN"})
    void headIsAlso403(String caller) {
        WebTestClient client = caller.equals("ANONYMOUS") ? anonymous() : as(caller);

        client.head().uri(LOOKUP).exchange().expectStatus().isForbidden();
        assertNothingInternalReachedTheMock();
    }

    @Test
    void anExpiredTokenStillGets403NotA401BecauseDeniedPathsAreCheckedFirst() {
        assertStandardError(withToken(TestTokenFactory.token().expired().build()).get().uri(LOOKUP).exchange(), 403,
                "FORBIDDEN");
        assertNothingInternalReachedTheMock();
    }

    // ----- G3: các đường nội bộ khác -----

    @ParameterizedTest(name = "{0} → 403 FORBIDDEN")
    @ValueSource(strings = {"/api/restaurant-service/internal", "/api/restaurant-service/internal/",
            "/api/order-service/internal/x/y", "/api/identity-service/internal/users/1"})
    void otherInternalPathsAre403(String path) {
        assertStandardError(anonymous().get().uri(path).exchange(), 403, "FORBIDDEN");
        assertStandardError(as("CUSTOMER").get().uri(path).exchange(), 403, "FORBIDDEN");
        assertNothingInternalReachedTheMock();
    }

    // ----- 015 (T045): đường đọc nội bộ theo mã giữ chỗ của order-service -----

    @ParameterizedTest(name = "flash-sale-orders, {0} → 403 FORBIDDEN")
    @ValueSource(strings = {"ANONYMOUS", "CUSTOMER", "ADMIN"})
    void theFlashSaleOrderLookupIsNeverForwarded(String caller) {
        WebTestClient client = caller.equals("ANONYMOUS") ? anonymous() : as(caller);

        assertStandardError(client.get()
                .uri("/api/order-service/internal/flash-sale-orders?reservationIds=3f2b8c1e-5d9a-4c71-b0a4-2f6d8e9a1c33")
                .exchange(), 403, "FORBIDDEN");
        assertNothingInternalReachedTheMock();
    }

    // ----- G4: không hồi quy -----

    @Test
    void thePublicRestaurantListIsStillPublic() {
        anonymous().get().uri("/api/restaurant-service/restaurants")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.path").isEqualTo("/restaurants")
                .jsonPath("$.headers['x-user-id']").doesNotExist();
    }

    @Test
    void theMerchantPathsAreStillMerchantOnly() {
        as("MERCHANT").get().uri("/api/restaurant-service/restaurants/me")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.path").isEqualTo("/restaurants/me")
                .jsonPath("$.headers['x-user-roles'][0]").isEqualTo("MERCHANT");
        assertStandardError(as("CUSTOMER").get().uri("/api/restaurant-service/restaurants/me").exchange(), 403,
                "FORBIDDEN");
        assertStandardError(anonymous().get().uri("/api/restaurant-service/restaurants/me").exchange(), 401,
                "UNAUTHENTICATED");
    }

    @Test
    void aPathThatOnlyContainsInternalInsideASegmentIsNotDenied() {
        // "/internal" là một đoạn đường đầy đủ; "/internalx" hay "/x-internal" không bị luật chặn (chỉ cần đăng nhập)
        as("CUSTOMER").get().uri("/api/restaurant-service/restaurants/internal-kitchen")
                .exchange()
                .expectStatus().isOk();
    }
}
