package vn.giaodoan.identity.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static vn.giaodoan.identity.support.AccountRequests.logout;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.ResultActions;
import vn.giaodoan.identity.session.RefreshTokenGenerator;
import vn.giaodoan.identity.support.IdentityIntegrationTest;

/**
 * Redis lỗi hoặc quá hạn khi đăng xuất (research.md D6): DB đã thu hồi refresh token trước, Redis lỗi thì trả 503 và
 * thử lại an toàn. Spy bọc bean {@link StringRedisTemplate} thật: lần gọi đầu ném lỗi, các lần sau chạy thật.
 */
class LogoutRedisFailureTest extends IdentityIntegrationTest {

    @MockitoSpyBean
    private StringRedisTemplate redisSpy;

    private ResultActions logoutOf(TestSession session) throws Exception {
        return logout(mockMvc, Long.toString(session.userId()), session.jti(), Long.toString(session.exp()),
                Map.of("refreshToken", session.refreshToken()));
    }

    private boolean isRevoked(TestSession session) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT revoked_at IS NOT NULL FROM refresh_tokens WHERE token_hash = ?", Boolean.class,
                new RefreshTokenGenerator().hash(session.refreshToken())));
    }

    @Test
    void redisConnectionFailureIs503ButSessionIsAlreadyRevokedAndRetryWorks() throws Exception {
        TestSession session = registerAndLogin("khach@example.com", "0901234567");
        doThrow(new RedisConnectionFailureException("Redis down")).doCallRealMethod().when(redisSpy).opsForValue();

        logoutOf(session).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));

        assertThat(isRevoked(session)).as("DB thu hồi trước Redis").isTrue();
        assertThat(redisSpy.hasKey("auth:blacklist:" + session.jti())).isFalse();

        // Redis hoạt động lại: cùng yêu cầu, refresh token đúng chủ nhưng đã thu hồi vẫn được chấp nhận
        logoutOf(session).andExpect(status().isNoContent());

        assertThat(isRevoked(session)).isTrue();
        assertThat(redisSpy.hasKey("auth:blacklist:" + session.jti())).isTrue();
    }

    @Test
    void redisTimeoutIs503TooAndDoesNotHangTheRequest() throws Exception {
        TestSession session = registerAndLogin("khach@example.com", "0901234567");
        doThrow(new QueryTimeoutException("Redis timeout")).doCallRealMethod().when(redisSpy).opsForValue();

        logoutOf(session).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));

        assertThat(isRevoked(session)).isTrue();
        assertThat(redisSpy.hasKey("auth:blacklist:" + session.jti())).isFalse();

        logoutOf(session).andExpect(status().isNoContent());
        assertThat(redisSpy.hasKey("auth:blacklist:" + session.jti())).isTrue();
    }
}
