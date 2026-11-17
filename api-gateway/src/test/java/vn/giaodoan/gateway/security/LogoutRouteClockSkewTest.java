package vn.giaodoan.gateway.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;
import vn.giaodoan.gateway.support.RedisTestSupport;
import vn.giaodoan.gateway.support.TestTokenFactory;

/**
 * Tiền đề của TTL {@code max(exp − now, 0) + 60} ở specs/002-tai-khoan/research.md D6: Gateway chấp nhận token
 * hết hạn dưới 60 giây (độ lệch đồng hồ), nên khóa {@code auth:blacklist:{jti}} phải sống thêm 60 giây sau
 * {@code exp}. Nếu test (a) thất bại thì công thức TTL không còn đúng: dừng và báo sinh viên.
 */
class LogoutRouteClockSkewTest extends GatewayIntegrationTest {

    private static final String LOGOUT = "/api/identity-service/auth/logout";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @BeforeEach
    @AfterEach
    void cleanRedis() {
        RedisTestSupport.start();
        RedisTestSupport.flushAll();
    }

    private static String tokenExpiredSecondsAgo(String jti, long seconds) {
        Instant now = Instant.now();
        return TestTokenFactory.token()
                .jti(jti)
                .issuedAt(now.minusSeconds(seconds + 900))
                .expiresAt(now.minusSeconds(seconds))
                .build();
    }

    @Test
    void tokenExpired30SecondsAgoStillPassesAndExpiresAtIsInThePast() throws Exception {
        String jti = UUID.randomUUID().toString();

        byte[] body = withToken(tokenExpiredSecondsAgo(jti, 30)).post().uri(LOGOUT)
                .exchange()
                .expectStatus().isOk()
                .expectBody().returnResult().getResponseBody();

        @SuppressWarnings("unchecked")
        var echoed = (java.util.Map<String, java.util.List<String>>) JSON.readValue(body, java.util.Map.class)
                .get("headers");
        assertThat(echoed.get("x-token-id")).containsExactly(jti);
        long expiresAt = Long.parseLong(echoed.get("x-token-expires-at").get(0));
        assertThat(expiresAt).as("X-Token-Expires-At của token hết hạn dưới 60 giây").isLessThan(Instant.now().getEpochSecond());
    }

    @Test
    void sameTokenWithBlacklistKeyIs401() {
        String jti = UUID.randomUUID().toString();
        RedisTestSupport.set("auth:blacklist:" + jti, "1", 60);

        assertStandardError(
                withToken(tokenExpiredSecondsAgo(jti, 30)).post().uri(LOGOUT).exchange(),
                401, "UNAUTHENTICATED");
    }

    @Test
    void tokenExpired90SecondsAgoIs401EvenWithoutBlacklistKey() {
        assertStandardError(
                withToken(tokenExpiredSecondsAgo(UUID.randomUUID().toString(), 90)).post().uri(LOGOUT).exchange(),
                401, "UNAUTHENTICATED");
    }
}
