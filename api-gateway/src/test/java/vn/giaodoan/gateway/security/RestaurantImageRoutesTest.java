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
 * Đường ảnh quán công khai và đường ảnh của chủ quán ở Gateway (specs/007-anh-mo-ta-quan/contracts/gateway-delta.md
 * mục 1 và 2; FR-016; research.md D70). Dùng cấu hình thật của {@code application.yml} và {@code application-test.yml},
 * không ghi đè: hai mẫu công khai {@code /api/restaurant-service/restaurants/{id:[0-9]+}/logo} và {@code .../cover}.
 *
 * <p>Ca "mọi hình dạng khác không công khai" là bằng chứng rằng chữ số là điều kiện bắt buộc của {@code {id:[0-9]+}}:
 * nếu mẫu bị nới thành {@code {id}} thì {@code abc} và đặc biệt {@code me} thành công khai, và đường ảnh của chủ quán
 * mất lớp bảo vệ.
 */
class RestaurantImageRoutesTest extends GatewayIntegrationTest {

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

    private static WebTestClient.ResponseSpec call(WebTestClient client, HttpMethod method, String path) {
        WebTestClient.RequestBodySpec request = client.method(method).uri(path);
        if (method == HttpMethod.POST || method == HttpMethod.PUT) {
            return request.bodyValue(new byte[16]).exchange();
        }
        return request.exchange();
    }

    /** Phản hồi 200 đã tới đúng đường ảnh quán ở service giả và không mang danh tính. */
    private static void assertPublicReachedWithoutIdentity(WebTestClient.ResponseSpec response, String servicePath) {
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

    // ===== đường ảnh công khai =====

    @ParameterizedTest(name = "GET /restaurants/42/{0} không token → 200")
    @ValueSource(strings = {"logo", "cover"})
    void thePublicImagePathsNeedNoToken(String kind) {
        assertPublicReachedWithoutIdentity(anonymous().get().uri(BASE + "/restaurants/42/" + kind).exchange(),
                "/restaurants/42/" + kind);
    }

    @ParameterizedTest(name = "token {0} vẫn 200 và không có danh tính")
    @ValueSource(strings = {"hết hạn", "rác"})
    void anExpiredOrGarbageTokenIsIgnoredOnThePublicImages(String kind) {
        String token = kind.equals("hết hạn") ? TestTokenFactory.token().expired().build()
                : TestTokenFactory.malformed();

        assertPublicReachedWithoutIdentity(withToken(token).get().uri(BASE + "/restaurants/42/logo").exchange(),
                "/restaurants/42/logo");
        assertPublicReachedWithoutIdentity(withToken(token).get().uri(BASE + "/restaurants/42/cover").exchange(),
                "/restaurants/42/cover");
    }

    @ParameterizedTest(name = "đường {0}: tiêu đề danh tính giả không tới service")
    @ValueSource(strings = {"logo", "cover"})
    void spoofedIdentityHeadersNeverReachTheServiceOnThePublicImages(String kind) {
        assertPublicReachedWithoutIdentity(as("42", "MERCHANT").get().uri(BASE + "/restaurants/42/" + kind)
                .header("X-User-Id", "999")
                .header("X-User-Roles", "ADMIN")
                .exchange(), "/restaurants/42/" + kind);
    }

    @ParameterizedTest(name = "đường {0} không công khai → 401 UNAUTHENTICATED")
    @ValueSource(strings = {"/restaurants/abc/logo", "/restaurants/1a/logo", "/restaurants/-1/logo",
            "/restaurants/4.2/logo", "/restaurants/me/logo", "/restaurants/abc/cover", "/restaurants/1a/cover",
            "/restaurants/-1/cover", "/restaurants/4.2/cover", "/restaurants/me/cover", "/restaurants//logo",
            "/restaurants/42/logo/x", "/restaurants/42/logos", "/restaurants/42/covers", "/restaurants/42/image"})
    void everyOtherShapeIsNotPublic(String path) {
        assertStandardError(anonymous().get().uri(BASE + path).exchange(), 401, "UNAUTHENTICATED");
    }

    static Stream<Arguments> writeMethodsOnThePublicShape() {
        return Stream.of(HttpMethod.PUT, HttpMethod.POST, HttpMethod.DELETE)
                .flatMap(method -> Stream.of("logo", "cover").map(kind -> Arguments.of(method, kind)));
    }

    @ParameterizedTest(name = "{0} /restaurants/42/{1} không bị Gateway chặn")
    @MethodSource("writeMethodsOnThePublicShape")
    void aWriteToThePublicShapeReachesTheServiceWhichAnswers405(HttpMethod method, String kind) {
        // Mẫu công khai khớp mọi phương thức (gateway-http.md): Gateway cho qua, service thật mới trả 405.
        // Service giả ở đây chỉ phản hồi lại yêu cầu nên thấy 200 và phương thức đúng.
        call(anonymous(), method, BASE + "/restaurants/42/" + kind)
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.method").isEqualTo(method.name())
                .jsonPath("$.path").isEqualTo("/restaurants/42/" + kind)
                .jsonPath("$.headers['x-user-id']").doesNotExist();
    }

    // ===== đường ảnh của chủ quán =====

    static Stream<String> ownerImagePaths() {
        return Stream.of("/restaurants/me/logo", "/restaurants/me/cover");
    }

    @ParameterizedTest(name = "MERCHANT vào {0} → tới service với danh tính từ token")
    @MethodSource("ownerImagePaths")
    void aMerchantReachesTheOwnerImagePaths(String path) {
        as("42", "MERCHANT").get().uri(BASE + path)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.path").isEqualTo(path)
                .jsonPath("$.headers['x-user-id'][0]").isEqualTo("42")
                .jsonPath("$.headers['x-user-roles'][0]").isEqualTo("MERCHANT");
    }

    static Stream<Arguments> otherRolesOnOwnerImagePaths() {
        return ownerImagePaths().flatMap(path -> Stream.of("CUSTOMER", "ADMIN").map(role -> Arguments.of(role, path)));
    }

    @ParameterizedTest(name = "{0} vào {1} → 403 FORBIDDEN")
    @MethodSource("otherRolesOnOwnerImagePaths")
    void aCustomerOrAnAdminOnTheOwnerImagePathsIs403(String role, String path) {
        assertStandardError(as("7", role).get().uri(BASE + path).exchange(), 403, "FORBIDDEN");
    }

    static Stream<Arguments> ownerImageRequestsWithoutToken() {
        return ownerImagePaths().flatMap(path -> Stream.of(HttpMethod.GET, HttpMethod.PUT, HttpMethod.DELETE)
                .map(method -> Arguments.of(method, path)));
    }

    @ParameterizedTest(name = "không token {0} {1} → 401 UNAUTHENTICATED")
    @MethodSource("ownerImageRequestsWithoutToken")
    void withoutATokenTheOwnerImagePathsAre401(HttpMethod method, String path) {
        assertStandardError(call(anonymous(), method, BASE + path), 401, "UNAUTHENTICATED");
    }

    @Test
    void theOwnerDescriptionPathKeepsTheMerchantRule() {
        assertStandardError(call(anonymous(), HttpMethod.PUT, BASE + "/restaurants/me/description"), 401,
                "UNAUTHENTICATED");
        assertStandardError(call(as("7", "CUSTOMER"), HttpMethod.PUT, BASE + "/restaurants/me/description"), 403,
                "FORBIDDEN");
    }

    // ===== không hồi quy: đường công khai của 001 đến 006 =====

    @ParameterizedTest(name = "đường công khai cũ {0} vẫn 200")
    @ValueSource(strings = {"/cuisine-types", "/restaurants", "/restaurants/42", "/restaurants/42/menu", "/dishes",
            "/dishes/31/image"})
    void thePublicPathsOf006StayPublic(String path) {
        anonymous().get().uri(BASE + path)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.path").isEqualTo(path)
                .jsonPath("$.headers['x-user-id']").doesNotExist();
    }
}
