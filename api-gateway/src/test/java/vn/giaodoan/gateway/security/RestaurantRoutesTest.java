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
 * Đường công khai và luật vai trò của restaurant-service ở Gateway (specs/004-nha-hang/contracts/gateway-delta.md mục 1,
 * 3 và 4; FR-016, FR-040, FR-041; research.md D13). Dùng cấu hình thật của {@code application.yml} và
 * {@code application-test.yml}, không ghi đè: đường {@code cuisine-types} công khai do T085 (và T086 cho profile test),
 * ba luật vai trò do T085.
 *
 * <p>Kiểm: (1) {@code GET /api/restaurant-service/cuisine-types} không cần token, bỏ qua token hết hạn hoặc rác, không đẩy
 * {@code X-User-Id}/{@code X-User-Roles} xuống service, vẫn chịu giới hạn tần suất, và là đường CHÍNH XÁC (không phải ký tự
 * đại diện); (2) {@code /restaurants/me} và {@code /restaurants/me/**} chỉ {@code MERCHANT}, {@code /admin/**} chỉ
 * {@code ADMIN}, vai trò khác nhận {@code 403 FORBIDDEN}, không token nhận {@code 401 UNAUTHENTICATED}, luật áp cho mọi
 * phương thức (kể cả hai đường tải tệp {@code POST}); (3) đường không có luật chỉ cần đăng nhập; (4) header danh tính giả
 * của người gọi bị ghi đè bằng giá trị từ token và không giúp vào đường Admin.
 *
 * <p>Viết trước mã (test-first): ở lần chạy đầu các ca về đường công khai và về từ chối vai trò đỏ vì cấu hình chưa có
 * đường công khai và chưa có luật nào ({@code role-rules} trống); các ca vào được đường đúng vai trò, không token và header
 * giả xanh ngay vì chưa có luật nào chặn và mọi đường đã đòi đăng nhập. Chúng vẫn phải xanh sau T085 và T086.
 *
 * <p>Kỳ vọng lấy từ gateway-delta.md, không từ cấu hình hiện có. Chỗ suy ra mà gateway-delta.md không viết trực tiếp:
 * {@code POST} tới {@code cuisine-types} cũng đi qua (mẫu công khai khớp mọi phương thức, mục 1); đường con
 * {@code cuisine-types/1} không công khai ("đường chính xác, không ký tự đại diện"); luật vai trò áp cho {@code POST} và
 * {@code PUT} (mục 3: {@code methods} bỏ trống là mọi phương thức); {@code /restaurants/42/orders} (từ 006
 * {@code /restaurants/42} là đường công khai) và {@code /restaurants/mexico} không có luật (chỉ hai mẫu {@code me} và
 * {@code me/**}).
 */
class RestaurantRoutesTest extends GatewayIntegrationTest {

    private static final String BASE = "/api/restaurant-service";
    private static final String CUISINE_TYPES = BASE + "/cuisine-types";

    @BeforeEach
    @AfterEach
    void cleanRedis() {
        // Bộ đếm giới hạn tần suất khóa theo người dùng hoặc địa chỉ; dọn để các ca không ảnh hưởng nhau
        RedisTestSupport.start();
        RedisTestSupport.flushAll();
    }

    /** Gọi với một thân nhỏ cho {@code POST} và {@code PUT}: hai đường tải tệp của service giả đòi có thân. */
    private static WebTestClient.ResponseSpec call(WebTestClient client, HttpMethod method, String path) {
        WebTestClient.RequestBodySpec request = client.method(method).uri(path);
        if (method == HttpMethod.POST || method == HttpMethod.PUT) {
            return request.bodyValue(new byte[16]).exchange();
        }
        return request.exchange();
    }

    private WebTestClient as(String userId, String role) {
        return withToken(TestTokenFactory.valid(userId, role));
    }

    /**
     * Phản hồi 200 của {@code GET /cuisine-types} đã tới đúng đường đó ở service giả (phương thức và đường dẫn sau khi cắt
     * tiền tố) và không mang danh tính. Thân phản hồi chỉ đọc MỘT lần: mọi khẳng định {@code jsonPath} nằm trên cùng một
     * {@code expectBody()}.
     */
    private static void assertNoIdentityReachedTheService(WebTestClient.ResponseSpec response) {
        response.expectStatus().isOk()
                .expectBody()
                .jsonPath("$.method").isEqualTo("GET")
                .jsonPath("$.path").isEqualTo("/cuisine-types")
                .jsonPath("$.headers['x-user-id']").doesNotExist()
                .jsonPath("$.headers['x-user-roles']").doesNotExist()
                .jsonPath("$.headers['x-token-id']").doesNotExist()
                .jsonPath("$.headers['x-token-expires-at']").doesNotExist()
                .jsonPath("$.headers['authorization']").doesNotExist();
    }

    // ===== đường công khai cuisine-types =====

    @Test
    void cuisineTypesWithoutATokenReachesTheServiceWithoutIdentity() {
        assertNoIdentityReachedTheService(anonymous().get().uri(CUISINE_TYPES).exchange());
    }

    @ParameterizedTest(name = "token {0} vẫn 200 và không có danh tính")
    @ValueSource(strings = {"hết hạn", "rác"})
    void cuisineTypesIgnoresAnExpiredOrGarbageToken(String kind) {
        String token = kind.equals("hết hạn") ? TestTokenFactory.token().expired().build()
                : TestTokenFactory.malformed();

        assertNoIdentityReachedTheService(withToken(token).get().uri(CUISINE_TYPES).exchange());
    }

    @Test
    void cuisineTypesStillCarriesTheRateLimitHeaders() {
        anonymous().get().uri(CUISINE_TYPES)
                .exchange()
                .expectStatus().isOk()
                .expectHeader().exists("X-RateLimit-Remaining")
                .expectHeader().exists("X-Correlation-Id");
    }

    @Test
    void cuisineTypesRemovesSpoofedIdentityHeadersEvenWithAValidToken() {
        assertNoIdentityReachedTheService(as("42", "MERCHANT").get().uri(CUISINE_TYPES)
                .header("X-User-Id", "999")
                .header("X-User-Roles", "ADMIN")
                .exchange());
    }

    @Test
    void aPostToCuisineTypesIsAlsoPublicSoTheServiceItselfAnswersWith405() {
        // Mẫu công khai khớp mọi phương thức (gateway-delta.md mục 1): Gateway cho qua, service mới trả 405
        anonymous().post().uri(CUISINE_TYPES)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.method").isEqualTo("POST")
                .jsonPath("$.headers['x-user-id']").doesNotExist();
    }

    @Test
    void thePublicPathIsExactSoASubPathStillNeedsLogin() {
        assertStandardError(anonymous().get().uri(CUISINE_TYPES + "/1").exchange(), 401, "UNAUTHENTICATED");
    }

    // ===== luật vai trò =====

    static Stream<String> merchantPaths() {
        return Stream.of("/restaurants/me", "/restaurants/me/resubmit", "/restaurants/me/operating-status",
                "/restaurants/me/documents/7/file");
    }

    static Stream<String> adminPaths() {
        return Stream.of("/admin/restaurants/pending", "/admin/restaurants/7", "/admin/restaurants/7/documents/3/file");
    }

    @ParameterizedTest(name = "MERCHANT vào {0} → 200 với danh tính từ token")
    @MethodSource("merchantPaths")
    void aMerchantReachesTheMerchantPaths(String path) {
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
    void aCustomerOrAnAdminOnTheMerchantPathsIs403(String role, String path) {
        assertStandardError(as("7", role).get().uri(BASE + path).exchange(), 403, "FORBIDDEN");
    }

    static Stream<Arguments> merchantWritesByOtherRoles() {
        return Stream.of(
                Arguments.of("CUSTOMER", HttpMethod.POST, "/restaurants/me"),
                Arguments.of("CUSTOMER", HttpMethod.POST, "/restaurants/me/documents/BUSINESS_LICENSE"),
                Arguments.of("ADMIN", HttpMethod.POST, "/restaurants/me/documents/FOOD_SAFETY_CERTIFICATE"),
                Arguments.of("CUSTOMER", HttpMethod.PUT, "/restaurants/me"),
                Arguments.of("ADMIN", HttpMethod.POST, "/restaurants/me/resubmit"));
    }

    @ParameterizedTest(name = "{0} {1} {2} → 403 FORBIDDEN")
    @MethodSource("merchantWritesByOtherRoles")
    void theMerchantRuleAppliesToEveryMethodIncludingTheTwoUploadPaths(String role, HttpMethod method, String path) {
        assertStandardError(call(as("7", role), method, BASE + path), 403, "FORBIDDEN");
    }

    @ParameterizedTest(name = "ADMIN vào {0} → 200 với danh tính từ token")
    @MethodSource("adminPaths")
    void anAdminReachesTheAdminPaths(String path) {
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
    void aMerchantOrACustomerOnTheAdminPathsIs403(String role, String path) {
        assertStandardError(as("42", role).get().uri(BASE + path).exchange(), 403, "FORBIDDEN");
    }

    @Test
    void theAdminRuleAppliesToPostToo() {
        assertStandardError(call(as("42", "MERCHANT"), HttpMethod.POST, BASE + "/admin/restaurants/7/approve"), 403,
                "FORBIDDEN");
    }

    static Stream<Arguments> protectedRequestsWithoutToken() {
        return Stream.of(
                Arguments.of(HttpMethod.GET, "/restaurants/me"),
                Arguments.of(HttpMethod.POST, "/restaurants/me"),
                Arguments.of(HttpMethod.POST, "/restaurants/me/documents/BUSINESS_LICENSE"),
                Arguments.of(HttpMethod.GET, "/restaurants/me/resubmit"),
                Arguments.of(HttpMethod.GET, "/admin/restaurants/pending"),
                Arguments.of(HttpMethod.POST, "/admin/restaurants/7/approve"));
    }

    @ParameterizedTest(name = "không token {0} {1} → 401 UNAUTHENTICATED")
    @MethodSource("protectedRequestsWithoutToken")
    void withoutATokenTheProtectedPathsAre401(HttpMethod method, String path) {
        assertStandardError(call(anonymous(), method, BASE + path), 401, "UNAUTHENTICATED");
    }

    @ParameterizedTest(name = "CUSTOMER vào {0} (không có luật) → 200")
    @ValueSource(strings = {"/restaurants/42/orders", "/restaurants/mexico"})
    void aPathWithoutARuleOnlyNeedsLogin(String path) {
        as("5", "CUSTOMER").get().uri(BASE + path)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.headers['x-user-roles'][0]").isEqualTo("CUSTOMER");
    }

    // ===== header giả =====

    @Test
    void spoofedIdentityHeadersAreReplacedByTheTokenIdentity() {
        as("42", "MERCHANT").get().uri(BASE + "/restaurants/me")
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

    @ParameterizedTest(name = "token MERCHANT kèm X-User-Roles giả vào {0} → vẫn 403")
    @MethodSource("adminPaths")
    void spoofedAdminRoleDoesNotOpenTheAdminPaths(String path) {
        assertStandardError(as("42", "MERCHANT").get().uri(BASE + path)
                .header("X-User-Roles", "ADMIN")
                .header("X-User-Id", "999")
                .exchange(), 403, "FORBIDDEN");
    }
}
