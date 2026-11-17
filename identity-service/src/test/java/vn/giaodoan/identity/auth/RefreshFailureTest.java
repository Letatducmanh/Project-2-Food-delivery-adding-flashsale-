package vn.giaodoan.identity.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static vn.giaodoan.identity.support.AccountRequests.JSON;
import static vn.giaodoan.identity.support.AccountRequests.login;
import static vn.giaodoan.identity.support.AccountRequests.post;
import static vn.giaodoan.identity.support.AccountRequests.registerCustomer;
import static vn.giaodoan.identity.support.AccountRequests.validRegistration;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import vn.giaodoan.identity.support.IdentityIntegrationTest;

/** Làm mới thất bại (US3): token không hợp lệ, hết hạn, đã thu hồi; tài khoản khóa; thân sai. */
class RefreshFailureTest extends IdentityIntegrationTest {

    private static final String PASSWORD = "Matkhau123";

    private String registerAndLogin() throws Exception {
        registerCustomer(mockMvc, validRegistration()).andExpect(status().isCreated());
        MvcResult loggedIn = login(mockMvc, "khach@example.com", PASSWORD, null, null).andExpect(status().isOk())
                .andReturn();
        return JSON.readTree(loggedIn.getResponse().getContentAsString()).get("refreshToken").asString();
    }

    private ResultActions refresh(String refreshToken) throws Exception {
        return post(mockMvc, "/auth/refresh", Map.of("refreshToken", refreshToken));
    }

    private String messageOf(ResultActions actions) throws Exception {
        return JSON.readTree(actions.andReturn().getResponse().getContentAsString()).get("message").asString();
    }

    @Test
    void unknownTruncatedAndWhitespaceTokensAre401() throws Exception {
        String real = registerAndLogin();
        Set<String> messages = new TreeSet<>();

        for (String bad : new String[] {"A".repeat(43), real.substring(0, 20), real + " ", " " + real, "abc def"}) {
            ResultActions actions = refresh(bad)
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
            messages.add(messageOf(actions));
        }
        assertThat(messages).hasSize(1);
    }

    @Test
    void expiredAndRevokedTokensAre401WithTheSameMessageAsUnknown() throws Exception {
        String token = registerAndLogin();
        String unknownMessage = messageOf(refresh("B".repeat(43)).andExpect(status().isUnauthorized()));

        jdbc.update("UPDATE refresh_tokens SET expires_at = now() - interval '1 second'");
        ResultActions expired = refresh(token).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
        String expiredMessage = messageOf(expired);

        jdbc.update("UPDATE refresh_tokens SET expires_at = now() + interval '1 day', revoked_at = now()");
        ResultActions revoked = refresh(token).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_REFRESH_TOKEN"));
        String revokedMessage = messageOf(revoked);

        assertThat(new TreeSet<>(List.of(unknownMessage, expiredMessage, revokedMessage))).hasSize(1);
    }

    @Test
    void lockedAccountWithValidTokenIs403AndGetsNoAccessToken() throws Exception {
        String token = registerAndLogin();
        jdbc.update("UPDATE users SET status = 'LOCKED', locked_at = now() WHERE email = 'khach@example.com'");

        refresh(token)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"))
                .andExpect(jsonPath("$.accessToken").doesNotExist());
    }

    @Test
    void missingOrBlankRefreshTokenIs400ValidationError() throws Exception {
        Map<String, Object> blank = new HashMap<>();
        blank.put("refreshToken", "   ");
        Map<String, Object> nullValue = new HashMap<>();
        nullValue.put("refreshToken", null);

        post(mockMvc, "/auth/refresh", Map.of()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        post(mockMvc, "/auth/refresh", blank).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        post(mockMvc, "/auth/refresh", nullValue).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }
}
