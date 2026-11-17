package vn.giaodoan.identity.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static vn.giaodoan.identity.support.AccountRequests.JSON;
import static vn.giaodoan.identity.support.AccountRequests.login;
import static vn.giaodoan.identity.support.AccountRequests.post;
import static vn.giaodoan.identity.support.AccountRequests.registerCustomer;
import static vn.giaodoan.identity.support.AccountRequests.validRegistration;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import vn.giaodoan.identity.support.IdentityIntegrationTest;

/** Làm mới token truy cập (US3): không xoay vòng, không gia hạn, không ghi gì vào DB, vai trò hiện tại. */
class RefreshTest extends IdentityIntegrationTest {

    private static final String PASSWORD = "Matkhau123";

    private record Session(long userId, String accessToken, String refreshToken) {
    }

    private Session registerAndLogin() throws Exception {
        MvcResult registered = registerCustomer(mockMvc, validRegistration()).andExpect(status().isCreated())
                .andReturn();
        long userId = JSON.readTree(registered.getResponse().getContentAsString()).get("id").asLong();
        MvcResult loggedIn = login(mockMvc, "khach@example.com", PASSWORD, null, null)
                .andExpect(status().isOk()).andReturn();
        var body = JSON.readTree(loggedIn.getResponse().getContentAsString());
        return new Session(userId, body.get("accessToken").asString(), body.get("refreshToken").asString());
    }

    private ResultActions refresh(String refreshToken) throws Exception {
        return post(mockMvc, "/auth/refresh", Map.of("refreshToken", refreshToken));
    }

    private Jwt decode(String accessToken) {
        return NimbusJwtDecoder.withPublicKey(publicKey()).build().decode(accessToken);
    }

    private List<Map<String, Object>> sessionRows(long userId) {
        return jdbc.queryForList("SELECT id, token_hash, user_agent, ip_address, revoked_at, expires_at, created_at "
                + "FROM refresh_tokens WHERE user_id = ? ORDER BY id", userId);
    }

    @Test
    void refreshReturnsNewAccessTokenOnly() throws Exception {
        Session session = registerAndLogin();
        Jwt loginJwt = decode(session.accessToken());
        Thread.sleep(1100); // iat tính theo giây nguyên: chờ để iat mới chắc chắn lớn hơn

        MvcResult result = refresh(session.refreshToken())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andExpect(jsonPath("$.refreshExpiresIn").doesNotExist())
                .andReturn();

        var body = JSON.readTree(result.getResponse().getContentAsString());
        Jwt jwt = decode(body.get("accessToken").asString());
        assertThat(jwt.getClaims().keySet()).containsExactlyInAnyOrder("sub", "roles", "jti", "iat", "exp");
        assertThat(jwt.getSubject()).isEqualTo(Long.toString(session.userId()));
        assertThat(jwt.getId()).isNotEqualTo(loginJwt.getId());
        assertThat(jwt.getIssuedAt()).isAfter(loginJwt.getIssuedAt());
        assertThat(jwt.getExpiresAt()).isAfter(loginJwt.getExpiresAt());
        assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt()).toSeconds()).isEqualTo(900);
    }

    @Test
    void sameRefreshTokenWorksRepeatedlyAndSessionRowNeverChanges() throws Exception {
        Session session = registerAndLogin();
        List<Map<String, Object>> before = sessionRows(session.userId());
        assertThat(before).hasSize(1);

        for (int i = 0; i < 5; i++) {
            refresh(session.refreshToken()).andExpect(status().isOk());
        }

        List<Map<String, Object>> after = sessionRows(session.userId());
        assertThat(after).isEqualTo(before);
        assertThat(after.get(0).get("revoked_at")).isNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM refresh_tokens WHERE user_id = ?", Integer.class,
                session.userId())).isEqualTo(1);
    }

    @Test
    void refreshDoesNotNeedAuthorizationHeader() throws Exception {
        Session session = registerAndLogin();

        // MockMvc không gửi Authorization: làm mới vẫn phải thành công (token truy cập cũ có thể đã hết hạn)
        refresh(session.refreshToken()).andExpect(status().isOk());
    }

    @Test
    void newTokenCarriesTheCurrentRolesNotTheOnesAtLogin() throws Exception {
        Session session = registerAndLogin();
        assertThat(decode(session.accessToken()).getClaimAsStringList("roles")).containsExactly("CUSTOMER");

        jdbc.update("DELETE FROM user_roles WHERE user_id = ?", session.userId());
        jdbc.update("INSERT INTO user_roles (user_id, role_id) SELECT ?, id FROM roles WHERE code = 'MERCHANT'",
                session.userId());

        MvcResult result = refresh(session.refreshToken()).andExpect(status().isOk()).andReturn();

        Jwt jwt = decode(JSON.readTree(result.getResponse().getContentAsString()).get("accessToken").asString());
        assertThat(jwt.getClaimAsStringList("roles")).containsExactly("MERCHANT");
    }

    @Test
    void refreshTokenOfOneDeviceDoesNotTouchTheOther() throws Exception {
        Session first = registerAndLogin();
        MvcResult secondLogin = login(mockMvc, "khach@example.com", PASSWORD, null, null).andReturn();
        String secondRefresh = JSON.readTree(secondLogin.getResponse().getContentAsString()).get("refreshToken")
                .asString();

        refresh(first.refreshToken()).andExpect(status().isOk());
        refresh(secondRefresh).andExpect(status().isOk());

        assertThat(sessionRows(first.userId())).hasSize(2)
                .allSatisfy(row -> assertThat(row.get("revoked_at")).isNull());
    }
}
