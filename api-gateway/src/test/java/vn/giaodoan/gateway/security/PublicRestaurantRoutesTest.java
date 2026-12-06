package vn.giaodoan.gateway.security;

import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.reactive.server.WebTestClient;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;
import vn.giaodoan.gateway.support.RedisTestSupport;
import vn.giaodoan.gateway.support.TestTokenFactory;

/**
 * Bốn đường đọc công khai của restaurant-service ở Gateway (tính năng 006,
 * specs/006-khach-xem-quan/contracts/gateway-delta.md mục 1 và 4): danh sách quán, tìm món, chi tiết quán, thực đơn.
 * Dùng cấu hình thật của {@code application.yml} và {@code application-test.yml}, không ghi đè. Mẫu có mã quán chỉ nhận
 * chữ số nên {@code /restaurants/me} và {@code /restaurants/me/**} vẫn theo luật vai trò {@code MERCHANT} của 004.
 */
class PublicRestaurantRoutesTest extends GatewayIntegrationTest {

    private static final String BASE = "/api/restaurant-service";

    @BeforeEach
    @AfterEach
    void cleanRedis() {
        RedisTestSupport.start();
        RedisTestSupport.flushAll();
    }

    private WebTestClient as(String userId, String role) {
        return withToken(TestTokenFactory.valid(userId, role));
    }

    /** Đường gọi (kèm tham số truy vấn) và đường mà service giả phải nhận được. */
    static Stream<Arguments> publicPaths() {
        return Stream.of(
                Arguments.of("/restaurants", "/restaurants"),
                Arguments.of("/restaurants?q=com&page=1", "/restaurants"),
                Arguments.of("/dishes?q=bun", "/dishes"),
                Arguments.of("/restaurants/145", "/restaurants/145"),
                Arguments.of("/restaurants/007", "/restaurants/007"),
                Arguments.of("/restaurants/145/menu", "/restaurants/145/menu"));
    }

    /** Phản hồi 200 đã tới đúng đường ở service giả và không mang danh tính. */
    private static void assertReachedWithoutIdentity(WebTestClient.ResponseSpec response, String servicePath) {
        response.expectStatus().isOk()
                .expectBody()
                .jsonPath("$.method").isEqualTo("GET")
                .jsonPath("$.path").isEqualTo(servicePath)
                .jsonPath("$.headers['x-user-id']").doesNotExist()
                .jsonPath("$.headers['x-user-roles']").doesNotExist()
                .jsonPath("$.headers['x-token-id']").doesNotExist()
                .jsonPath("$.headers['x-token-expires-at']").doesNotExist()
                .jsonPath("$.headers['authorization']").doesNotExist();
    }

    // ===== bốn đường công khai =====

    @ParameterizedTest(name = "không token {0} → 200 không danh tính")
    @MethodSource("publicPaths")
    void aGuestReachesThePublicPaths(String path, String servicePath) {
        assertReachedWithoutIdentity(anonymous().get().uri(BASE + path).exchange(), servicePath);
    }

    @ParameterizedTest(name = "token rác hoặc hết hạn {0} vẫn 200 không danh tính")
    @MethodSource("publicPaths")
    void aGarbageOrExpiredTokenIsIgnored(String path, String servicePath) {
        assertReachedWithoutIdentity(
                withToken(TestTokenFactory.malformed()).get().uri(BASE + path).exchange(), servicePath);
        assertReachedWithoutIdentity(
                withToken(TestTokenFactory.token().expired().build()).get().uri(BASE + path).exchange(), servicePath);
    }

    @ParameterizedTest(name = "token hợp lệ vào {0} cũng không gắn danh tính")
    @MethodSource("publicPaths")
    void aValidTokenAddsNoIdentity(String path, String servicePath) {
        assertReachedWithoutIdentity(as("42", "MERCHANT").get().uri(BASE + path).exchange(), servicePath);
    }

    @ParameterizedTest(name = "header danh tính giả vào {0} không tới service")
    @MethodSource("publicPaths")
    void spoofedIdentityHeadersNeverReachTheService(String path, String servicePath) {
        assertReachedWithoutIdentity(anonymous().get().uri(BASE + path)
                .header("X-User-Id", "999")
                .header("X-User-Roles", "ADMIN")
                .exchange(), servicePath);
    }

    @Test
    void aPostToThePublicListIsAlsoPublicSoTheServiceDecides() {
        // Mẫu công khai khớp mọi phương thức (gateway-delta.md mục 1): Gateway cho qua, service thật trả 405
        anonymous().post().uri(BASE + "/restaurants")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.method").isEqualTo("POST")
                .jsonPath("$.path").isEqualTo("/restaurants")
                .jsonPath("$.headers['x-user-id']").doesNotExist();
    }

    // ===== đường không khớp mẫu công khai =====

    @ParameterizedTest(name = "đường {0} không công khai → 401 UNAUTHENTICATED")
    @ValueSource(strings = {"/restaurants/abc", "/restaurants/1a", "/restaurants/-1", "/restaurants/abc/menu",
            "/restaurants/145/x", "/restaurants/145/menu/x", "/restaurants/145/", "/restaurants/", "/dishes/31",
            "/restaurants/me/dishes"})
    void everyOtherShapeIsNotPublic(String path) {
        assertStandardError(anonymous().get().uri(BASE + path).exchange(), 401, "UNAUTHENTICATED");
    }

    @ParameterizedTest(name = "token hợp lệ vào {0} → tới service kèm danh tính từ token")
    @ValueSource(strings = {"/restaurants/abc", "/restaurants/abc/menu"})
    void aNonNumericIdWithATokenReachesTheServiceWithTheTokenIdentity(String path) {
        // Service thật trả 404 cho mã không phải số (kiểm ở restaurant-service)
        as("42", "CUSTOMER").get().uri(BASE + path)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.path").isEqualTo(path)
                .jsonPath("$.headers['x-user-id'][0]").isEqualTo("42")
                .jsonPath("$.headers['x-user-roles'][0]").isEqualTo("CUSTOMER");
    }

    // ===== luật vai trò không đổi =====

    @ParameterizedTest(name = "không token {0} → 401 UNAUTHENTICATED")
    @ValueSource(strings = {"/restaurants/me", "/restaurants/me/menu"})
    void theOwnRestaurantPathsNeedAToken(String path) {
        assertStandardError(anonymous().get().uri(BASE + path).exchange(), 401, "UNAUTHENTICATED");
    }

    static Stream<Arguments> otherRolesOnOwnPaths() {
        return Stream.of("/restaurants/me", "/restaurants/me/menu")
                .flatMap(path -> Stream.of("CUSTOMER", "ADMIN").map(role -> Arguments.of(role, path)));
    }

    @ParameterizedTest(name = "{0} vào {1} → 403 FORBIDDEN")
    @MethodSource("otherRolesOnOwnPaths")
    void aCustomerOrAnAdminOnTheOwnRestaurantPathsIs403(String role, String path) {
        assertStandardError(as("7", role).get().uri(BASE + path).exchange(), 403, "FORBIDDEN");
    }

    @ParameterizedTest(name = "MERCHANT vào {0} → 200 với danh tính từ token")
    @ValueSource(strings = {"/restaurants/me", "/restaurants/me/menu"})
    void aMerchantReachesTheOwnRestaurantPaths(String path) {
        as("42", "MERCHANT").get().uri(BASE + path)
                .header("X-User-Id", "999")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.path").isEqualTo(path)
                .jsonPath("$.headers['x-user-id'].length()").isEqualTo(1)
                .jsonPath("$.headers['x-user-id'][0]").isEqualTo("42")
                .jsonPath("$.headers['x-user-roles'][0]").isEqualTo("MERCHANT");
    }

    @Test
    void theAdminPathsAreUnchanged() {
        String path = BASE + "/admin/restaurants/7";

        assertStandardError(anonymous().get().uri(path).exchange(), 401, "UNAUTHENTICATED");
        assertStandardError(as("42", "MERCHANT").get().uri(path).exchange(), 403, "FORBIDDEN");
        as("1", "ADMIN").get().uri(path)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.headers['x-user-id'][0]").isEqualTo("1")
                .jsonPath("$.headers['x-user-roles'][0]").isEqualTo("ADMIN");
    }
}
