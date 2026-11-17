package vn.giaodoan.identity.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static vn.giaodoan.identity.support.AccountRequests.logout;
import static vn.giaodoan.identity.support.AccountRequests.post;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import vn.giaodoan.identity.session.RefreshTokenGenerator;
import vn.giaodoan.identity.support.IdentityIntegrationTest;

/** Đăng xuất thiết bị hiện tại (US4): chỉ phiên của thiết bị đó mất hiệu lực; token truy cập vào blacklist. */
class LogoutTest extends IdentityIntegrationTest {

    private static final String EMAIL = "khach@example.com";

    private ResultActions logoutOf(TestSession session) throws Exception {
        return logout(mockMvc, Long.toString(session.userId()), session.jti(), Long.toString(session.exp()),
                Map.of("refreshToken", session.refreshToken()));
    }

    private ResultActions refresh(TestSession session) throws Exception {
        return post(mockMvc, "/auth/refresh", Map.of("refreshToken", session.refreshToken()));
    }

    private List<Object> revokedAt(TestSession session) {
        return jdbc.queryForList("SELECT revoked_at FROM refresh_tokens WHERE user_id = ? ORDER BY id",
                Object.class, session.userId());
    }

    private boolean isRevoked(String refreshToken) {
        // Chọn đúng dòng theo bản băm của token gốc
        String hash = new RefreshTokenGenerator().hash(refreshToken);
        return jdbc.queryForObject("SELECT revoked_at IS NOT NULL FROM refresh_tokens WHERE token_hash = ?",
                Boolean.class, hash);
    }

    @Test
    void logoutOfDeviceARevokesOnlyDeviceA() throws Exception {
        TestSession deviceA = registerAndLogin(EMAIL, "0901234567");
        TestSession deviceB = loginAgain(deviceA.userId(), EMAIL);

        logoutOf(deviceA).andExpect(status().isNoContent()).andExpect(content().string(""));

        assertThat(isRevoked(deviceA.refreshToken())).isTrue();
        assertThat(isRevoked(deviceB.refreshToken())).isFalse();
    }

    @Test
    void accessTokenGoesToBlacklistWithTtlOfRemainingLifePlusSkew() throws Exception {
        TestSession deviceA = registerAndLogin(EMAIL, "0901234567");
        long remaining = deviceA.exp() - Instant.now().getEpochSecond();

        logoutOf(deviceA).andExpect(status().isNoContent());

        String key = "auth:blacklist:" + deviceA.jti();
        assertThat(redis.opsForValue().get(key)).isEqualTo("1");
        Long ttl = redis.getExpire(key);
        assertThat(ttl).isNotNull().isBetween(remaining - 5, remaining + 60);
    }

    @Test
    void revokedSessionCannotRefreshButOtherDeviceCan() throws Exception {
        TestSession deviceA = registerAndLogin(EMAIL, "0901234567");
        TestSession deviceB = loginAgain(deviceA.userId(), EMAIL);

        logoutOf(deviceA).andExpect(status().isNoContent());

        refresh(deviceA).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
        refresh(deviceB).andExpect(status().isOk());
        logoutOf(deviceB).andExpect(status().isNoContent());
        assertThat(isRevoked(deviceB.refreshToken())).isTrue();
    }

    @Test
    void repeatedLogoutOfTheSameSessionIsStill204AndKeepsTheBlacklistKey() throws Exception {
        TestSession deviceA = registerAndLogin(EMAIL, "0901234567");
        logoutOf(deviceA).andExpect(status().isNoContent());
        List<Object> firstRevokedAt = revokedAt(deviceA);

        logoutOf(deviceA).andExpect(status().isNoContent());

        assertThat(redis.hasKey("auth:blacklist:" + deviceA.jti())).isTrue();
        assertThat(revokedAt(deviceA)).as("revoked_at không bị ghi đè khi đăng xuất lặp").isEqualTo(firstRevokedAt);
    }

    @Test
    void ownersExpiredRefreshTokenStillLogsOutAndBlacklists() throws Exception {
        TestSession deviceA = registerAndLogin(EMAIL, "0901234567");
        jdbc.update("UPDATE refresh_tokens SET expires_at = now() - interval '1 hour' WHERE user_id = ?",
                deviceA.userId());

        logoutOf(deviceA).andExpect(status().isNoContent());

        assertThat(isRevoked(deviceA.refreshToken())).isTrue();
        assertThat(redis.hasKey("auth:blacklist:" + deviceA.jti())).isTrue();
    }

    @Test
    void neverWritesTheUserRevokedKeys() throws Exception {
        TestSession deviceA = registerAndLogin(EMAIL, "0901234567");

        logoutOf(deviceA).andExpect(status().isNoContent());

        Set<String> userRevoked = redis.keys("auth:user-revoked:*");
        assertThat(userRevoked).isNullOrEmpty();
    }
}
