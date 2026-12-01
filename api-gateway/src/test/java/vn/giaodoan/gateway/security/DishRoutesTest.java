package vn.giaodoan.gateway.security;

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
 * Đường ảnh món công khai và luật vai trò của thực đơn ở Gateway (specs/005-thuc-don/contracts/gateway-delta.md mục 1,
 * 3 và 5; FR-039; research.md D22). Dùng cấu hình thật của {@code application.yml} và {@code application-test.yml},
 * không ghi đè: đường công khai {@code /api/restaurant-service/dishes/{dishId:[0-9]+}/image} do T030; luật vai trò của
 * 004 ({@code /restaurants/me/**} chỉ {@code MERCHANT}, {@code /admin/**} chỉ {@code ADMIN}) được giữ nguyên và phải
 * phủ các đường mới.
 *
 * <p>Ca đầu tiên của nhóm công khai cũng là bằng chứng rằng {@code PathPattern} hiểu biểu thức chính quy
 * {@code {dishId:[0-9]+}} trong {@code pathMatchers} (gateway-delta.md mục 3.1): nếu mẫu không khớp {@code /dishes/31/image}
 * thì ca đó đỏ.
 */
class DishRoutesTest extends GatewayIntegrationTest {

    private static final String BASE = "/api/restaurant-service";
    private static final String PUBLIC_IMAGE = BASE + "/dishes/31/image";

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
        if (method == HttpMethod.POST || method == HttpMethod.PUT) {
            return request.bodyValue(new byte[16]).exchange();
        }
        return request.exchange();
    }

    /** Phản hồi 200 đã tới đúng đường ảnh ở service giả và không mang danh tính. */
    private static void assertPublicImageReachedWithoutIdentity(WebTestClient.ResponseSpec response) {
        response.expectStatus().isOk()
                .expectBody()
                .jsonPath("$.method").isEqualTo("GET")
                .jsonPath("$.path").isEqualTo("/dishes/31/image")
                .jsonPath("$.headers['x-user-id']").doesNotExist()
                .jsonPath("$.headers['x-user-roles']").doesNotExist()
                .jsonPath("$.headers['x-token-id']").doesNotExist()
                .jsonPath("$.headers['x-token-expires-at']").doesNotExist()
                .jsonPath("$.headers['authorization']").doesNotExist();
    }

    // ===== đường ảnh công khai =====

    @Test
    void thePublicImagePathMatchesTheDigitsPatternAndNeedsNoToken() {
        assertPublicImageReachedWithoutIdentity(anonymous().get().uri(PUBLIC_IMAGE).exchange());
    }

    @ParameterizedTest(name = "token {0} vẫn 200 và không có danh tính")
    @ValueSource(strings = {"hết hạn", "rác"})
    void anExpiredOrGarbageTokenIsIgnoredOnThePublicImage(String kind) {
        String token = kind.equals("hết hạn") ? TestTokenFactory.token().expired().build()
                : TestTokenFactory.malformed();

        assertPublicImageReachedWithoutIdentity(withToken(token).get().uri(PUBLIC_IMAGE).exchange());
    }

    @Test
    void spoofedIdentityHeadersNeverReachTheServiceOnThePublicImage() {
        assertPublicImageReachedWithoutIdentity(as("42", "MERCHANT").get().uri(PUBLIC_IMAGE)
                .header("X-User-Id", "999")
                .header("X-User-Roles", "ADMIN")
                .exchange());
    }

    @ParameterizedTest(name = "đường {0} không công khai → 401 UNAUTHENTICATED")
    @ValueSource(strings = {"/dishes/31/image/x", "/dishes/abc/image", "/dishes/31", "/dishes/31/images",
            "/dishes//image", "/dishes/-1/image", "/dishes/31a/image"})
    void everyOtherShapeIsNotPublic(String path) {
        assertStandardError(anonymous().get().uri(BASE + path).exchange(), 401, "UNAUTHENTICATED");
    }

    @Test
    void aPostToThePublicImagePathIsAlsoPublicSoTheServiceAnswersWith405() {
        // Mẫu công khai khớp mọi phương thức (gateway-delta.md mục 3.1): Gateway cho qua, service mới trả 405
        anonymous().post().uri(PUBLIC_IMAGE)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.method").isEqualTo("POST")
                .jsonPath("$.path").isEqualTo("/dishes/31/image")
                .jsonPath("$.headers['x-user-id']").doesNotExist();
    }

    // ===== luật vai trò của thực đơn (không đổi so với 004) =====

    static Stream<String> merchantPaths() {
        return Stream.of("/restaurants/me/menu-categories", "/restaurants/me/menu-categories/order",
                "/restaurants/me/menu-categories/3", "/restaurants/me/dishes", "/restaurants/me/dishes/31",
                "/restaurants/me/dishes/31/price", "/restaurants/me/dishes/31/category",
                "/restaurants/me/dishes/31/availability", "/restaurants/me/dishes/31/image");
    }

    static Stream<String> adminPaths() {
        return Stream.of("/admin/dishes/pending", "/admin/dishes/31", "/admin/dishes/31/image",
                "/admin/dishes/31/approve", "/admin/dishes/31/reject", "/admin/dishes/31/remove",
                "/admin/restaurants/7/dishes");
    }

    @ParameterizedTest(name = "MERCHANT vào {0} → 200 với danh tính từ token")
    @MethodSource("merchantPaths")
    void aMerchantReachesTheMenuPaths(String path) {
        as("42", "MERCHANT").get().uri(BASE + path)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.path").isEqualTo(path)
                .jsonPath("$.headers['x-user-id'][0]").isEqualTo("42")
                .jsonPath("$.headers['x-user-roles'][0]").isEqualTo("MERCHANT");
    }

    static Stream<Arguments> otherRolesOnMerchantPaths() {
        return merchantPaths().flatMap(path -> Stream.of("CUSTOMER", "ADMIN").map(role -> Arguments.of(role, path)));
    }

    @ParameterizedTest(name = "{0} vào {1} → 403 FORBIDDEN")
    @MethodSource("otherRolesOnMerchantPaths")
    void aCustomerOrAnAdminOnTheMenuPathsIs403(String role, String path) {
        assertStandardError(as("7", role).get().uri(BASE + path).exchange(), 403, "FORBIDDEN");
    }

    @ParameterizedTest(name = "ADMIN vào {0} → 200 với danh tính từ token")
    @MethodSource("adminPaths")
    void anAdminReachesTheDishAdminPaths(String path) {
        as("1", "ADMIN").get().uri(BASE + path)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.path").isEqualTo(path)
                .jsonPath("$.headers['x-user-id'][0]").isEqualTo("1")
                .jsonPath("$.headers['x-user-roles'][0]").isEqualTo("ADMIN");
    }

    static Stream<Arguments> nonAdminRolesOnAdminPaths() {
        return adminPaths().flatMap(path -> Stream.of("MERCHANT", "CUSTOMER").map(role -> Arguments.of(role, path)));
    }

    @ParameterizedTest(name = "{0} vào {1} → 403 FORBIDDEN")
    @MethodSource("nonAdminRolesOnAdminPaths")
    void aMerchantOrACustomerOnTheDishAdminPathsIs403(String role, String path) {
        assertStandardError(as("42", role).get().uri(BASE + path).exchange(), 403, "FORBIDDEN");
    }

    static Stream<Arguments> protectedRequestsWithoutToken() {
        return Stream.of(
                Arguments.of(HttpMethod.GET, "/restaurants/me/menu-categories"),
                Arguments.of(HttpMethod.POST, "/restaurants/me/menu-categories"),
                Arguments.of(HttpMethod.GET, "/restaurants/me/dishes"),
                Arguments.of(HttpMethod.POST, "/restaurants/me/dishes"),
                Arguments.of(HttpMethod.PUT, "/restaurants/me/dishes/31"),
                Arguments.of(HttpMethod.GET, "/restaurants/me/dishes/31/image"),
                Arguments.of(HttpMethod.GET, "/admin/dishes/pending"),
                Arguments.of(HttpMethod.GET, "/admin/dishes/31/image"),
                Arguments.of(HttpMethod.POST, "/admin/dishes/31/approve"),
                Arguments.of(HttpMethod.GET, "/admin/restaurants/7/dishes"));
    }

    @ParameterizedTest(name = "không token {0} {1} → 401 UNAUTHENTICATED")
    @MethodSource("protectedRequestsWithoutToken")
    void withoutATokenTheProtectedPathsAre401(HttpMethod method, String path) {
        assertStandardError(call(anonymous(), method, BASE + path), 401, "UNAUTHENTICATED");
    }

    static Stream<Arguments> writesByTheWrongRole() {
        return Stream.of(
                Arguments.of("CUSTOMER", HttpMethod.POST, "/restaurants/me/dishes"),
                Arguments.of("ADMIN", HttpMethod.PUT, "/restaurants/me/dishes/31"),
                Arguments.of("CUSTOMER", HttpMethod.DELETE, "/restaurants/me/dishes/31"),
                Arguments.of("MERCHANT", HttpMethod.POST, "/admin/dishes/31/approve"),
                Arguments.of("CUSTOMER", HttpMethod.POST, "/admin/dishes/31/remove"));
    }

    @ParameterizedTest(name = "{0} {1} {2} → 403 FORBIDDEN")
    @MethodSource("writesByTheWrongRole")
    void theRoleRulesApplyToEveryMethod(String role, HttpMethod method, String path) {
        assertStandardError(call(as("7", role), method, BASE + path), 403, "FORBIDDEN");
    }

    // ===== header giả =====

    @ParameterizedTest(name = "token MERCHANT kèm X-User-Roles giả vào {0} → vẫn 403")
    @MethodSource("adminPaths")
    void spoofedAdminRoleDoesNotOpenTheDishAdminPaths(String path) {
        assertStandardError(as("42", "MERCHANT").get().uri(BASE + path)
                .header("X-User-Roles", "ADMIN")
                .header("X-User-Id", "999")
                .exchange(), 403, "FORBIDDEN");
    }

    @Test
    void spoofedHeadersOnTheMenuPathAreReplacedByTheTokenIdentity() {
        as("42", "MERCHANT").get().uri(BASE + "/restaurants/me/dishes")
                .header("X-User-Roles", "ADMIN")
                .header("X-User-Id", "999")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.headers['x-user-id'].length()").isEqualTo(1)
                .jsonPath("$.headers['x-user-id'][0]").isEqualTo("42")
                .jsonPath("$.headers['x-user-roles'].length()").isEqualTo(1)
                .jsonPath("$.headers['x-user-roles'][0]").isEqualTo("MERCHANT");
    }
}
