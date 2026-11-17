package vn.giaodoan.identity.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static vn.giaodoan.identity.support.AccountRequests.logout;

import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.Test;
import vn.giaodoan.identity.session.RefreshTokenGenerator;
import vn.giaodoan.identity.support.IdentityIntegrationTest;

/**
 * Test bắt buộc: đăng xuất khi access token vừa hết hạn dưới 60 giây. Gateway còn chấp nhận token đó, nên khóa
 * blacklist vẫn phải được ghi (không bỏ qua khi {@code exp ≤ now}) và sống thêm đúng độ lệch 60 giây.
 */
class LogoutRecentlyExpiredTokenTest extends IdentityIntegrationTest {

    private Long logoutWithExpiry(TestSession session, long exp) throws Exception {
        logout(mockMvc, Long.toString(session.userId()), session.jti(), Long.toString(exp),
                Map.of("refreshToken", session.refreshToken())).andExpect(status().isNoContent());

        Boolean revoked = jdbc.queryForObject("SELECT revoked_at IS NOT NULL FROM refresh_tokens WHERE token_hash = ?",
                Boolean.class, new RefreshTokenGenerator().hash(session.refreshToken()));
        assertThat(revoked).isTrue();
        String key = "auth:blacklist:" + session.jti();
        assertThat(redis.hasKey(key)).as("khóa blacklist phải được ghi dù exp ≤ now").isTrue();
        return redis.getExpire(key);
    }

    @Test
    void expiredThirtySecondsAgoStillWritesTheKeyWithAboutSixtySeconds() throws Exception {
        TestSession session = registerAndLogin("khach@example.com", "0901234567");

        Long ttl = logoutWithExpiry(session, Instant.now().getEpochSecond() - 30);

        assertThat(ttl).isBetween(58L, 60L);
    }

    @Test
    void expiredExactlyNowWritesTheKeyWithAboutSixtySeconds() throws Exception {
        TestSession session = registerAndLogin("khach@example.com", "0901234567");

        Long ttl = logoutWithExpiry(session, Instant.now().getEpochSecond());

        assertThat(ttl).isBetween(58L, 60L);
    }

    @Test
    void expiredFiftyNineSecondsAgoStillWritesTheKeyWithAboutSixtySeconds() throws Exception {
        TestSession session = registerAndLogin("khach@example.com", "0901234567");

        Long ttl = logoutWithExpiry(session, Instant.now().getEpochSecond() - 59);

        assertThat(ttl).isBetween(58L, 60L);
    }

    @Test
    void stillValidTokenGetsRemainingLifePlusSixtySeconds() throws Exception {
        TestSession session = registerAndLogin("khach@example.com", "0901234567");

        Long ttl = logoutWithExpiry(session, Instant.now().getEpochSecond() + 900);

        assertThat(ttl).isBetween(955L, 960L);
    }
}
