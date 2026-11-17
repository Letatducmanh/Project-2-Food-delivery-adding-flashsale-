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
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.node.ObjectNode;
import vn.giaodoan.identity.support.IdentityIntegrationTest;

/** Đăng nhập thất bại (US2): không lộ email có tồn tại, khóa chỉ lộ khi đúng mật khẩu. */
class LoginFailureTest extends IdentityIntegrationTest {

    private static final String PASSWORD = "Matkhau123";

    private void register() throws Exception {
        registerCustomer(mockMvc, validRegistration()).andExpect(status().isCreated());
    }

    /** Thân lỗi không kể {@code timestamp} và {@code traceId}, hai trường luôn khác nhau giữa các lần gọi. */
    private ObjectNode stableBody(MvcResult result) throws Exception {
        ObjectNode body = (ObjectNode) JSON.readTree(result.getResponse().getContentAsString());
        body.remove("timestamp");
        body.remove("traceId");
        return body;
    }

    @Test
    void unknownEmailAndWrongPasswordGiveIdenticalResponses() throws Exception {
        register();

        MvcResult unknown = login(mockMvc, "khong-ton-tai@example.com", PASSWORD, null, null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                .andExpect(jsonPath("$.message").value("Email hoặc mật khẩu không đúng"))
                .andReturn();
        MvcResult wrongPassword = login(mockMvc, "khach@example.com", "SaiMatKhau9", null, null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                .andExpect(jsonPath("$.message").value("Email hoặc mật khẩu không đúng"))
                .andReturn();

        assertThat(stableBody(unknown)).isEqualTo(stableBody(wrongPassword));
    }

    @Test
    void lockedAccountWithCorrectPasswordIs403AndCreatesNoSession() throws Exception {
        register();
        jdbc.update("UPDATE users SET status = 'LOCKED', locked_at = now() WHERE email = 'khach@example.com'");

        login(mockMvc, "khach@example.com", PASSWORD, null, null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"))
                .andExpect(jsonPath("$.message").value("Tài khoản đã bị khóa"));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM refresh_tokens", Integer.class)).isZero();
    }

    @Test
    void lockedAccountWithWrongPasswordDoesNotRevealTheLock() throws Exception {
        register();
        jdbc.update("UPDATE users SET status = 'LOCKED', locked_at = now() WHERE email = 'khach@example.com'");

        login(mockMvc, "khach@example.com", "SaiMatKhau9", null, null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void passwordLongerThan64CharactersIs401NotServerError() throws Exception {
        register();

        login(mockMvc, "khach@example.com", "a1".repeat(40), null, null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        login(mockMvc, "khach@example.com", "a1".repeat(1000), null, null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void missingOrTooLongFieldsAre400() throws Exception {
        Map<String, Object> noPassword = new HashMap<>(Map.of("email", "khach@example.com"));
        Map<String, Object> noEmail = new HashMap<>(Map.of("password", PASSWORD));
        Map<String, Object> blankPassword = new HashMap<>(Map.of("email", "khach@example.com", "password", ""));
        Map<String, Object> longEmail = new HashMap<>(Map.of("email", "a".repeat(251) + "@b.co", "password", PASSWORD));

        for (Map<String, Object> body : java.util.List.of(noPassword, noEmail, blankPassword, longEmail)) {
            post(mockMvc, "/auth/login", body)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
    }

    @Test
    void responseNeverContainsThePasswordThatWasSent() throws Exception {
        register();

        MvcResult result = login(mockMvc, "khach@example.com", "Zq9!xT7mK2sai", null, null).andReturn();

        assertThat(result.getResponse().getContentAsString()).doesNotContain("Zq9!xT7mK2sai");
    }
}
