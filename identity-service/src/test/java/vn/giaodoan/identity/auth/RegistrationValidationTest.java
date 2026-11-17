package vn.giaodoan.identity.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static vn.giaodoan.identity.support.AccountRequests.registerCustomer;
import static vn.giaodoan.identity.support.AccountRequests.validRegistration;

import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.test.web.servlet.MvcResult;
import vn.giaodoan.identity.support.IdentityIntegrationTest;

/** Kiểm tra dữ liệu đăng ký (FR-007): mỗi lỗi là 400 {@code VALIDATION_ERROR} đúng trường và không ghi gì. */
class RegistrationValidationTest extends IdentityIntegrationTest {

    /** 256 ký tự: vượt giới hạn 255. */
    private static final String LONG_EMAIL = "a".repeat(251) + "@b.co";

    static Stream<Arguments> invalidFields() {
        return Stream.of(
                // fullName
                Arguments.of("fullName", null, "fullName"),
                Arguments.of("fullName", "", "fullName"),
                Arguments.of("fullName", "     ", "fullName"),
                Arguments.of("fullName", "x".repeat(101), "fullName"),
                // email
                Arguments.of("email", null, "email"),
                Arguments.of("email", "khong-co-a", "email"),
                Arguments.of("email", "a@b", "email"),
                Arguments.of("email", LONG_EMAIL, "email"),
                // phone
                Arguments.of("phone", null, "phone"),
                Arguments.of("phone", "090123456", "phone"),
                Arguments.of("phone", "09012345678", "phone"),
                Arguments.of("phone", "1901234567", "phone"),
                Arguments.of("phone", "+84901234567", "phone"),
                Arguments.of("phone", "0901-234-567", "phone"),
                Arguments.of("phone", "09O1234567", "phone"),
                // password
                Arguments.of("password", null, "password"),
                Arguments.of("password", "mậtkhẩu123", "password"));
    }

    @ParameterizedTest(name = "{0} = {1}")
    @MethodSource("invalidFields")
    void invalidFieldIs400AndWritesNothing(String field, String value, String expectedField) throws Exception {
        Map<String, Object> body = validRegistration();
        if (value == null) {
            body.remove(field);
        } else {
            body.put(field, value);
        }

        registerCustomer(mockMvc, body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[?(@.field=='" + expectedField + "')]").exists());

        assertNothingWritten();
    }

    @Test
    void passwordErrorStatesTheRule() throws Exception {
        Map<String, Object> body = validRegistration();
        body.put("password", "mậtkhẩu123");

        registerCustomer(mockMvc, body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field=='password')].message").value(PasswordRules.MESSAGE));
    }

    @Test
    void severalInvalidFieldsAreAllReported() throws Exception {
        Map<String, Object> body = Map.of("fullName", "", "email", "sai", "phone", "123", "password", "ab");

        MvcResult result = registerCustomer(mockMvc, body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andReturn();

        assertThat(result.getResponse().getContentAsString())
                .contains("\"field\":\"fullName\"", "\"field\":\"email\"", "\"field\":\"phone\"",
                        "\"field\":\"password\"");
        assertNothingWritten();
    }

    @Test
    void invalidDataPlusDuplicateEmailIs400NotConflict() throws Exception {
        registerCustomer(mockMvc, validRegistration()).andExpect(status().isCreated());

        Map<String, Object> body = validRegistration();
        body.put("phone", "123");
        registerCustomer(mockMvc, body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void responseNeverContainsThePasswordThatWasSent() throws Exception {
        Map<String, Object> body = validRegistration();
        body.put("password", "mậtkhẩu123Zq9");
        body.put("phone", "123");

        MvcResult result = registerCustomer(mockMvc, body).andReturn();

        assertThat(result.getResponse().getContentAsString()).doesNotContain("mậtkhẩu123Zq9");
    }

    private void assertNothingWritten() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE email <> ?", Integer.class, ADMIN_EMAIL))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM user_roles", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events", Integer.class)).isZero();
    }
}
