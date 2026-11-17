package vn.giaodoan.identity.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Test bắt buộc: mật khẩu có ký tự ngoài ASCII in được 0x21–0x7E bị từ chối dù đủ độ dài và có cả chữ cái lẫn
 * chữ số (FR-007, spec Edge Case về Unicode).
 */
class PasswordOutsideAsciiTest {

    static Stream<String> passwordsWithForbiddenCharacters() {
        return Stream.of(
                "mat khau123",                   // dấu cách thường ở giữa
                " matkhau123",                   // dấu cách đầu
                "matkhau123 ",                   // dấu cách cuối
                "matkhau\t123",                  // tab (0x09)
                "matkhau\n123",                  // xuống dòng (0x0A)
                "matkhau\u007F123",              // DEL (0x7F)
                "matkhau\u0001123",              // ký tự điều khiển (0x01)
                "mậtkhẩu123",                    // chữ có dấu
                "Matkhau1é",                     // chữ có dấu ở cuối
                "matkhau123😀",        // emoji
                "mat khau123",              // khoảng trắng không ngắt U+00A0
                "abcdefg１",                 // chữ số toàn chiều rộng U+FF11
                "matkhau123中文");       // ký tự CJK
    }

    @ParameterizedTest
    @MethodSource("passwordsWithForbiddenCharacters")
    void isRejectedEvenWhenLongEnoughWithLetterAndDigit(String password) {
        assertThat(PasswordRules.isValid(password)).isFalse();
    }

    @Test
    void errorMessageStatesTheWholeRule() {
        assertThat(PasswordRules.MESSAGE).isEqualTo(
                "Mật khẩu dài 8–64 ký tự, chỉ gồm chữ không dấu, chữ số và ký hiệu (không dấu cách), "
                        + "có ít nhất một chữ cái và một chữ số");
    }
}
