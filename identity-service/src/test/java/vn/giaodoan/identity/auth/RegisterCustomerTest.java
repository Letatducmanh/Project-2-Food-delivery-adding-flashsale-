package vn.giaodoan.identity.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static vn.giaodoan.identity.support.AccountRequests.registerCustomer;
import static vn.giaodoan.identity.support.AccountRequests.validRegistration;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import vn.giaodoan.identity.support.IdentityIntegrationTest;

/** Đăng ký khách hàng thành công (US1): vai trò CUSTOMER, ACTIVE, mật khẩu băm, không có token. */
class RegisterCustomerTest extends IdentityIntegrationTest {

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void successReturns201WithAccountAndNoToken() throws Exception {
        registerCustomer(mockMvc, validRegistration())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.email").value("khach@example.com"))
                .andExpect(jsonPath("$.fullName").value("Nguyễn Văn A"))
                .andExpect(jsonPath("$.roles[0]").value("CUSTOMER"))
                .andExpect(jsonPath("$.roles.length()").value(1))
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andExpect(jsonPath("$.password").doesNotExist());
    }

    @Test
    void emailIsStoredLowerCaseAndTrimmed() throws Exception {
        Map<String, Object> body = validRegistration();
        body.put("email", "  A@Example.COM ");

        registerCustomer(mockMvc, body)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("a@example.com"));

        assertThat(jdbc.queryForObject("SELECT email FROM users WHERE email <> ?", String.class, ADMIN_EMAIL))
                .isEqualTo("a@example.com");
    }

    @Test
    void phoneIsStoredAsTenPlainDigits() throws Exception {
        Map<String, Object> body = validRegistration();
        body.put("phone", "0901 234.567");

        registerCustomer(mockMvc, body).andExpect(status().isCreated());

        assertThat(jdbc.queryForObject("SELECT phone FROM users WHERE email <> ?", String.class, ADMIN_EMAIL))
                .isEqualTo("0901234567");
    }

    @Test
    void accountIsActiveHashedAndUnverified() throws Exception {
        registerCustomer(mockMvc, validRegistration()).andExpect(status().isCreated());

        Map<String, Object> user = jdbc.queryForMap(
                "SELECT status, email_verified_at, password_hash FROM users WHERE email <> ?", ADMIN_EMAIL);
        assertThat(user.get("status")).isEqualTo("ACTIVE");
        assertThat(user.get("email_verified_at")).isNull();
        String hash = (String) user.get("password_hash");
        assertThat(hash).matches("^\\$2[ab]\\$10\\$.+").isNotEqualTo("Matkhau123");
        assertThat(passwordEncoder.matches("Matkhau123", hash)).isTrue();
    }

    @Test
    void exactlyOneRoleRowPointsToCustomer() throws Exception {
        registerCustomer(mockMvc, validRegistration()).andExpect(status().isCreated());

        List<String> roles = jdbc.queryForList(
                "SELECT r.code FROM user_roles ur JOIN roles r ON r.id = ur.role_id "
                        + "JOIN users u ON u.id = ur.user_id WHERE u.email <> ?", String.class, ADMIN_EMAIL);
        assertThat(roles).containsExactly("CUSTOMER");
    }

    @Test
    void unknownRoleFieldsAreIgnored() throws Exception {
        Map<String, Object> body = validRegistration();
        body.put("role", "ADMIN");
        body.put("roles", List.of("ADMIN"));

        registerCustomer(mockMvc, body)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.roles[0]").value("CUSTOMER"));

        List<String> roles = jdbc.queryForList(
                "SELECT r.code FROM user_roles ur JOIN roles r ON r.id = ur.role_id "
                        + "JOIN users u ON u.id = ur.user_id WHERE u.email <> ?", String.class, ADMIN_EMAIL);
        assertThat(roles).containsExactly("CUSTOMER");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM roles", Integer.class)).isEqualTo(3);
    }
}
