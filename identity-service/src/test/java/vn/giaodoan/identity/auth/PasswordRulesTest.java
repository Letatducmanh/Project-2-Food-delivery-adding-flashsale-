package vn.giaodoan.identity.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;

/** Quy tắc mật khẩu đăng ký: {@code ^(?=.*[A-Za-z])(?=.*\d)[\x21-\x7E]{8,64}$} (FR-007). */
class PasswordRulesTest {

    static Stream<String> validPasswords() {
        return Stream.of(
                "abcdefg1",                      // đúng 8 ký tự
                "a".repeat(63) + "1",            // đúng 64 ký tự
                "!!!!!!a1",                      // ký tự biên 0x21
                "~~~~~~a1",                      // ký tự biên 0x7E
                "Admin@123",
                "p4ss#w0rd!");
    }

    static Stream<String> invalidPasswords() {
        return Stream.of(
                "abcdef1",                       // 7 ký tự
                "a".repeat(64) + "1",            // 65 ký tự
                "",
                "abcdefgh",                      // chỉ chữ cái
                "12345678",                      // chỉ chữ số
                "!!!!!!!!",                      // chỉ ký hiệu
                "áàảã1234");                     // chữ cái chỉ có dấu
    }

    @ParameterizedTest
    @MethodSource("validPasswords")
    void validPasswordIsAccepted(String password) {
        assertThat(PasswordRules.isValid(password)).as(password).isTrue();
    }

    @ParameterizedTest
    @MethodSource("invalidPasswords")
    @NullSource
    void invalidPasswordIsRejected(String password) {
        assertThat(PasswordRules.isValid(password)).as(password).isFalse();
    }

    @Test
    void boundaryLengthsAreExactly8To64() {
        assertThat(PasswordRules.isValid("a1".repeat(4))).isTrue();
        assertThat(PasswordRules.isValid("a1".repeat(32))).isTrue();
        assertThat(PasswordRules.isValid("a1".repeat(32) + "x")).isFalse();
    }
}
