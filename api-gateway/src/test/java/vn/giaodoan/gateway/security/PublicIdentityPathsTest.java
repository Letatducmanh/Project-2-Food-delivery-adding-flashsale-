package vn.giaodoan.gateway.security;

import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;
import vn.giaodoan.gateway.support.RedisTestSupport;
import vn.giaodoan.gateway.support.TestTokenFactory;

/**
 * Bốn đường công khai của identity-service (đăng ký khách hàng, đăng ký đối tác, đăng nhập, làm mới) và
 * đường đăng xuất KHÔNG công khai (specs/002-tai-khoan/contracts/gateway-delta.md mục 1 và 3).
 */
class PublicIdentityPathsTest extends GatewayIntegrationTest {

    private static final String LOGOUT = "/api/identity-service/auth/logout";

    @BeforeEach
    @AfterEach
    void cleanRedis() {
        // Đường công khai có giới hạn tần suất khóa theo địa chỉ; dọn bộ đếm để các test không ảnh hưởng nhau
        RedisTestSupport.start();
        RedisTestSupport.flushAll();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/api/identity-service/auth/register/customer",
            "/api/identity-service/auth/register/merchant",
            "/api/identity-service/auth/login",
            "/api/identity-service/auth/refresh"})
    void publicPathWorksWithoutTokenAndGivesNoIdentity(String path) {
        anonymous().post().uri(path)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.headers['x-user-id']").doesNotExist()
                .jsonPath("$.headers['x-user-roles']").doesNotExist()
                .jsonPath("$.headers['x-token-id']").doesNotExist()
                .jsonPath("$.headers['x-token-expires-at']").doesNotExist();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/api/identity-service/auth/register/customer",
            "/api/identity-service/auth/register/merchant",
            "/api/identity-service/auth/login",
            "/api/identity-service/auth/refresh"})
    void publicPathIgnoresExpiredOrGarbageToken(String path) {
        withToken(TestTokenFactory.token().expired().build()).post().uri(path)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.headers['x-user-id']").doesNotExist()
                .jsonPath("$.headers['authorization']").doesNotExist();

        withToken(TestTokenFactory.malformed()).post().uri(path)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.headers['x-user-id']").doesNotExist()
                .jsonPath("$.headers['authorization']").doesNotExist();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/api/identity-service/auth/register/customer",
            "/api/identity-service/auth/register/merchant",
            "/api/identity-service/auth/login",
            "/api/identity-service/auth/refresh"})
    void publicPathRemovesSpoofedIdentityHeaders(String path) {
        // Kể cả khi gửi kèm token hợp lệ: đường công khai không có danh tính
        client().post().uri(path)
                .header("X-User-Id", "999")
                .header("X-User-Roles", "ADMIN")
                .header("X-Token-Id", "gia-mao")
                .header("X-Token-Expires-At", "9999999999")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.headers['x-user-id']").doesNotExist()
                .jsonPath("$.headers['x-user-roles']").doesNotExist()
                .jsonPath("$.headers['x-token-id']").doesNotExist()
                .jsonPath("$.headers['x-token-expires-at']").doesNotExist();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/api/identity-service/auth/register/customer",
            "/api/identity-service/auth/register/merchant",
            "/api/identity-service/auth/login",
            "/api/identity-service/auth/refresh"})
    void publicPathStillHasRateLimit(String path) {
        // Vẫn dùng route identity-service nên vẫn chịu RequestRateLimiter khóa theo địa chỉ
        anonymous().post().uri(path)
                .exchange()
                .expectStatus().isOk()
                .expectHeader().exists("X-RateLimit-Remaining")
                .expectHeader().valueEquals("X-RateLimit-Burst-Capacity", "20");
    }

    @Test
    void logoutWithoutTokenIs401() {
        assertStandardError(anonymous().post().uri(LOGOUT).exchange(), 401, "UNAUTHENTICATED");
    }

    @Test
    void logoutWithValidTokenReachesServiceWithIdentity() {
        withToken(TestTokenFactory.valid("42", "CUSTOMER")).post().uri(LOGOUT)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.headers['x-user-id'][0]").isEqualTo("42");
    }

    @Test
    void logoutWithRevokedTokenIs401() {
        String jti = UUID.randomUUID().toString();
        RedisTestSupport.set("auth:blacklist:" + jti, "1", 60);

        assertStandardError(
                withToken(TestTokenFactory.token().jti(jti).build()).post().uri(LOGOUT).exchange(),
                401, "UNAUTHENTICATED");
    }

    @Test
    void unknownAuthPathIsNotPublic() {
        assertStandardError(
                anonymous().post().uri("/api/identity-service/auth/other").exchange(),
                401, "UNAUTHENTICATED");
    }
}
