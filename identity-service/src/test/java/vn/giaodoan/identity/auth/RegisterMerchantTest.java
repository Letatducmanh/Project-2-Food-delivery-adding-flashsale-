package vn.giaodoan.identity.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static vn.giaodoan.identity.support.AccountRequests.JSON;
import static vn.giaodoan.identity.support.AccountRequests.login;
import static vn.giaodoan.identity.support.AccountRequests.post;
import static vn.giaodoan.identity.support.AccountRequests.registerCustomer;
import static vn.giaodoan.identity.support.AccountRequests.validRegistration;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import vn.giaodoan.identity.support.IdentityIntegrationTest;

/** Đăng ký đối tác nhà hàng (US5): chỉ bước tài khoản, vai trò MERCHANT, không hồ sơ quán. */
class RegisterMerchantTest extends IdentityIntegrationTest {

    private static final String PASSWORD = "Matkhau123";

    private ResultActions registerMerchant(Map<String, Object> body) throws Exception {
        return post(mockMvc, "/auth/register/merchant", body);
    }

    @Test
    void successCreatesActiveMerchantWithNoToken() throws Exception {
        MvcResult result = registerMerchant(validRegistration())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.email").value("khach@example.com"))
                .andExpect(jsonPath("$.roles.length()").value(1))
                .andExpect(jsonPath("$.roles[0]").value("MERCHANT"))
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andExpect(jsonPath("$.password").doesNotExist())
                .andReturn();
        long userId = JSON.readTree(result.getResponse().getContentAsString()).get("id").asLong();

        assertThat(jdbc.queryForObject("SELECT status FROM users WHERE id = ?", String.class, userId))
                .isEqualTo("ACTIVE");
        List<String> roles = jdbc.queryForList(
                "SELECT r.code FROM user_roles ur JOIN roles r ON r.id = ur.role_id WHERE ur.user_id = ?",
                String.class, userId);
        assertThat(roles).containsExactly("MERCHANT");
    }

    @Test
    void writesExactlyOnePendingUserRegisteredEventWithMerchantRole() throws Exception {
        MvcResult result = registerMerchant(validRegistration()).andExpect(status().isCreated()).andReturn();
        long userId = JSON.readTree(result.getResponse().getContentAsString()).get("id").asLong();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events", Integer.class)).isEqualTo(1);
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT aggregate_id, event_type, status, payload::text AS payload FROM outbox_events");
        assertThat(row.get("event_type")).isEqualTo("UserRegistered");
        assertThat(row.get("status")).isEqualTo("PENDING");
        assertThat(row.get("aggregate_id")).isEqualTo(Long.toString(userId));
        var payload = JSON.readTree((String) row.get("payload"));
        assertThat(payload.get("role").asString()).isEqualTo("MERCHANT");
        assertThat(payload.get("userId").asLong()).isEqualTo(userId);
    }

    @Test
    void roleFieldSentByCallerIsIgnored() throws Exception {
        Map<String, Object> body = validRegistration();
        body.put("role", "ADMIN");
        body.put("roles", List.of("ADMIN"));

        registerMerchant(body)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.roles[0]").value("MERCHANT"))
                .andExpect(jsonPath("$.roles.length()").value(1));

        List<String> roles = jdbc.queryForList(
                "SELECT r.code FROM user_roles ur JOIN roles r ON r.id = ur.role_id "
                        + "JOIN users u ON u.id = ur.user_id WHERE u.email <> ?", String.class, ADMIN_EMAIL);
        assertThat(roles).containsExactly("MERCHANT");
    }

    @Test
    void merchantCanLoginAndTokenCarriesMerchantRoleWithoutAnyRestaurantProfile() throws Exception {
        registerMerchant(validRegistration()).andExpect(status().isCreated());

        MvcResult result = login(mockMvc, "khach@example.com", PASSWORD, null, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.roles.length()").value(1))
                .andExpect(jsonPath("$.user.roles[0]").value("MERCHANT"))
                .andReturn();

        String accessToken = JSON.readTree(result.getResponse().getContentAsString()).get("accessToken").asString();
        Jwt jwt = NimbusJwtDecoder.withPublicKey(publicKey()).build().decode(accessToken);
        assertThat(jwt.getClaimAsStringList("roles")).containsExactly("MERCHANT");
    }

    @Test
    void emailTakenByCustomerIsConflictOnMerchantRoute() throws Exception {
        registerCustomer(mockMvc, validRegistration()).andExpect(status().isCreated());

        Map<String, Object> again = validRegistration();
        again.put("phone", "0912345678");
        registerMerchant(again)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"))
                .andExpect(jsonPath("$.errors[?(@.field=='email')].message").value("Email đã được dùng"));
    }

    @Test
    void emailTakenByMerchantIsConflictOnCustomerRoute() throws Exception {
        registerMerchant(validRegistration()).andExpect(status().isCreated());

        Map<String, Object> again = validRegistration();
        again.put("phone", "0912345678");
        registerCustomer(mockMvc, again)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"))
                .andExpect(jsonPath("$.errors[?(@.field=='email')].message").value("Email đã được dùng"));
    }

    @Test
    void sameValidationRulesAsCustomerRegistration() throws Exception {
        Map<String, Object> badPassword = validRegistration();
        badPassword.put("password", "mậtkhẩu123");
        registerMerchant(badPassword)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[?(@.field=='password')].message").value(PasswordRules.MESSAGE));

        Map<String, Object> badPhone = validRegistration();
        badPhone.put("phone", "12345");
        registerMerchant(badPhone)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[?(@.field=='phone')]").exists());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE email <> ?", Integer.class, ADMIN_EMAIL))
                .isZero();
    }
}
