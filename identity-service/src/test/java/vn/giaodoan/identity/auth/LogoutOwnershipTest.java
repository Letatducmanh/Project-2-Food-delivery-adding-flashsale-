package vn.giaodoan.identity.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static vn.giaodoan.identity.support.AccountRequests.JSON;
import static vn.giaodoan.identity.support.AccountRequests.logout;
import static vn.giaodoan.identity.support.AccountRequests.post;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import vn.giaodoan.identity.support.IdentityIntegrationTest;

/**
 * Test bắt buộc: đăng xuất bằng refresh token của người khác (FR-024). Phải bị từ chối và không đổi gì ở DB hay
 * Redis; không phân biệt được với refresh token không tồn tại.
 */
class LogoutOwnershipTest extends IdentityIntegrationTest {

    private ResultActions logoutAs(TestSession caller, String refreshTokenInBody) throws Exception {
        return logout(mockMvc, Long.toString(caller.userId()), caller.jti(), Long.toString(caller.exp()),
                Map.of("refreshToken", refreshTokenInBody));
    }

    private List<Object> allRevokedAt() {
        return jdbc.queryForList("SELECT revoked_at FROM refresh_tokens ORDER BY id", Object.class);
    }

    private String bodyOf(ResultActions actions) throws Exception {
        var node = JSON.readTree(actions.andReturn().getResponse().getContentAsString());
        // Bỏ các trường đổi theo từng yêu cầu; phần còn lại phải giống hệt nhau
        return node.get("code").asString() + "|" + node.get("message").asString() + "|" + node.propertyNames()
                .stream().sorted().toList();
    }

    @Test
    void refreshTokenOfAnotherUserIs400AndChangesNothing() throws Exception {
        TestSession u1 = registerAndLogin("mot@example.com", "0901111111");
        TestSession u2 = registerAndLogin("hai@example.com", "0902222222");
        List<Object> before = allRevokedAt();

        logoutAs(u1, u2.refreshToken())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));

        assertThat(allRevokedAt()).isEqualTo(before).allSatisfy(value -> assertThat(value).isNull());
        assertThat(redis.hasKey("auth:blacklist:" + u1.jti())).isFalse();
        assertThat(redis.hasKey("auth:blacklist:" + u2.jti())).isFalse();
        post(mockMvc, "/auth/refresh", Map.of("refreshToken", u2.refreshToken())).andExpect(status().isOk());
    }

    @Test
    void anotherUsersTokenAndUnknownTokenAreIndistinguishable() throws Exception {
        TestSession u1 = registerAndLogin("mot@example.com", "0901111111");
        TestSession u2 = registerAndLogin("hai@example.com", "0902222222");

        ResultActions someoneElses = logoutAs(u1, u2.refreshToken()).andExpect(status().isBadRequest());
        ResultActions unknown = logoutAs(u1, "Z".repeat(43)).andExpect(status().isBadRequest());

        assertThat(bodyOf(someoneElses)).isEqualTo(bodyOf(unknown));
        assertThat(bodyOf(unknown)).startsWith("INVALID_REFRESH_TOKEN|Phiên đăng nhập không hợp lệ");
    }

    @Test
    void missingOrBlankRefreshTokenIs400ValidationError() throws Exception {
        TestSession u1 = registerAndLogin("mot@example.com", "0901111111");

        logout(mockMvc, Long.toString(u1.userId()), u1.jti(), Long.toString(u1.exp()), Map.of())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        logoutAs(u1, "  ").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        assertThat(redis.hasKey("auth:blacklist:" + u1.jti())).isFalse();
    }

    @Test
    void missingOrMalformedGatewayHeadersAre400ValidationError() throws Exception {
        TestSession u1 = registerAndLogin("mot@example.com", "0901111111");
        String id = Long.toString(u1.userId());
        String exp = Long.toString(u1.exp());
        Map<String, String> body = Map.of("refreshToken", u1.refreshToken());

        logout(mockMvc, null, u1.jti(), exp, body).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        logout(mockMvc, id, null, exp, body).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        logout(mockMvc, id, u1.jti(), null, body).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        logout(mockMvc, "abc", u1.jti(), exp, body).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        logout(mockMvc, id, u1.jti(), "soon", body).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        assertThat(allRevokedAt()).allSatisfy(value -> assertThat(value).isNull());
        assertThat(redis.hasKey("auth:blacklist:" + u1.jti())).isFalse();
    }
}
