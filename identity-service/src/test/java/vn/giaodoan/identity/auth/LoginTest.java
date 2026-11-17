package vn.giaodoan.identity.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static vn.giaodoan.identity.support.AccountRequests.JSON;
import static vn.giaodoan.identity.support.AccountRequests.login;
import static vn.giaodoan.identity.support.AccountRequests.registerCustomer;
import static vn.giaodoan.identity.support.AccountRequests.validRegistration;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.web.servlet.MvcResult;
import vn.giaodoan.identity.support.IdentityIntegrationTest;

/** Đăng nhập thành công (US2): token ký đúng hợp đồng, một phiên mới cho mỗi lần đăng nhập. */
class LoginTest extends IdentityIntegrationTest {

    private static final String PASSWORD = "Matkhau123";

    private long registerAccount() throws Exception {
        MvcResult result = registerCustomer(mockMvc, validRegistration()).andExpect(status().isCreated()).andReturn();
        return JSON.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    private Jwt decode(String accessToken) {
        return NimbusJwtDecoder.withPublicKey(publicKey()).build().decode(accessToken);
    }

    @Test
    void loginReturnsTokensAndUser() throws Exception {
        long userId = registerAccount();

        MvcResult result = login(mockMvc, "khach@example.com", PASSWORD, null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.refreshExpiresIn").value(604800))
                .andExpect(jsonPath("$.user.id").value(userId))
                .andExpect(jsonPath("$.user.email").value("khach@example.com"))
                .andExpect(jsonPath("$.user.fullName").value("Nguyễn Văn A"))
                .andExpect(jsonPath("$.user.roles[0]").value("CUSTOMER"))
                .andExpect(jsonPath("$.refreshToken").value(org.hamcrest.Matchers.matchesPattern("[A-Za-z0-9_-]{43}")))
                .andReturn();

        var body = JSON.readTree(result.getResponse().getContentAsString());
        Jwt jwt = decode(body.get("accessToken").asString());
        assertThat(jwt.getClaims().keySet()).containsExactlyInAnyOrder("sub", "roles", "jti", "iat", "exp");
        assertThat(jwt.getSubject()).isEqualTo(Long.toString(userId));
        assertThat(jwt.getClaimAsStringList("roles")).containsExactly("CUSTOMER");
        assertThat(UUID.fromString(jwt.getId())).isNotNull();
        assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt()).toSeconds()).isEqualTo(900);
    }

    @Test
    void seededAdminCanLoginWithoutRegistrationPasswordRules() throws Exception {
        MvcResult result = login(mockMvc, ADMIN_EMAIL, "Admin@123", null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.roles[0]").value("ADMIN"))
                .andReturn();

        Jwt jwt = decode(JSON.readTree(result.getResponse().getContentAsString()).get("accessToken").asString());
        assertThat(jwt.getClaimAsStringList("roles")).containsExactly("ADMIN");
    }

    @Test
    void emailWithUpperCaseAndSpacesStillMatches() throws Exception {
        registerAccount();

        login(mockMvc, "  KHACH@Example.COM ", PASSWORD, null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.email").value("khach@example.com"));
    }

    @Test
    void sessionRowHasHashedTokenAndDeviceTrace() throws Exception {
        long userId = registerAccount();

        MvcResult result = login(mockMvc, "khach@example.com", PASSWORD, "JUnit-Agent/1.0", "1.2.3.4, 10.0.0.9")
                .andExpect(status().isOk())
                .andReturn();
        String refreshToken = JSON.readTree(result.getResponse().getContentAsString()).get("refreshToken").asString();

        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT token_hash, user_agent, ip_address, revoked_at, "
                        + "extract(epoch from expires_at)::bigint AS expires_epoch FROM refresh_tokens "
                        + "WHERE user_id = ?", userId);
        assertThat(rows).hasSize(1);
        Map<String, Object> row = rows.get(0);
        assertThat((String) row.get("token_hash")).matches("[0-9a-f]{64}").isNotEqualTo(refreshToken);
        assertThat(row.get("revoked_at")).isNull();
        assertThat(row.get("user_agent")).isEqualTo("JUnit-Agent/1.0");
        assertThat(row.get("ip_address")).isEqualTo("10.0.0.9");
        long expectedExpiry = Instant.now().plus(Duration.ofDays(7)).getEpochSecond();
        assertThat(((Number) row.get("expires_epoch")).longValue()).isBetween(expectedExpiry - 60, expectedExpiry + 60);
    }

    @Test
    void lastLoginAtIsSet() throws Exception {
        long userId = registerAccount();
        assertThat(jdbc.queryForObject("SELECT last_login_at FROM users WHERE id = ?", Object.class, userId)).isNull();

        login(mockMvc, "khach@example.com", PASSWORD, null, null).andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT last_login_at FROM users WHERE id = ?", Object.class, userId))
                .isNotNull();
    }

    @Test
    void twoLoginsMakeTwoDistinctSessions() throws Exception {
        long userId = registerAccount();

        String first = JSON.readTree(login(mockMvc, "khach@example.com", PASSWORD, null, null)
                .andReturn().getResponse().getContentAsString()).get("refreshToken").asString();
        String second = JSON.readTree(login(mockMvc, "khach@example.com", PASSWORD, null, null)
                .andReturn().getResponse().getContentAsString()).get("refreshToken").asString();

        assertThat(first).isNotEqualTo(second);
        assertThat(jdbc.queryForObject(
                "SELECT count(DISTINCT token_hash) FROM refresh_tokens WHERE user_id = ?", Integer.class, userId))
                .isEqualTo(2);
    }

    @Test
    void rawRefreshTokenIsNowhereInTheSessionTable() throws Exception {
        registerAccount();
        String refreshToken = JSON.readTree(login(mockMvc, "khach@example.com", PASSWORD, "agent", "9.9.9.9")
                .andReturn().getResponse().getContentAsString()).get("refreshToken").asString();

        List<String> rows = jdbc.queryForList("SELECT t::text FROM refresh_tokens t", String.class);

        assertThat(rows).isNotEmpty().allSatisfy(row -> assertThat(row).doesNotContain(refreshToken));
    }
}
