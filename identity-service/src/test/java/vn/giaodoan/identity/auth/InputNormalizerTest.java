package vn.giaodoan.identity.auth;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Chuẩn hóa trước khi kiểm tra (research.md D11); dùng chung cho đăng ký và đăng nhập. */
class InputNormalizerTest {

    @Test
    void emailIsTrimmedAndLowerCased() {
        assertThat(InputNormalizer.email("  Khach@Example.COM ")).isEqualTo("khach@example.com");
    }

    @Test
    void nullEmailStaysNull() {
        assertThat(InputNormalizer.email(null)).isNull();
    }

    @ParameterizedTest
    @CsvSource({
            "'0901 234 567', 0901234567",
            "0901.234.567, 0901234567",
            "' 0901234567 ', 0901234567",
            "'0901 234.567', 0901234567"})
    void phoneSpacesAndDotsAreRemoved(String input, String expected) {
        assertThat(InputNormalizer.phone(input)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"+84901234567", "0901-234-567", "09O1234567"})
    void phoneKeepsOtherCharactersSoValidationStillRejectsThem(String input) {
        assertThat(InputNormalizer.phone(input)).isEqualTo(input);
    }

    @Test
    void nullPhoneStaysNull() {
        assertThat(InputNormalizer.phone(null)).isNull();
    }

    @Test
    void fullNameIsTrimmed() {
        assertThat(InputNormalizer.fullName("  Nguyễn Văn A  ")).isEqualTo("Nguyễn Văn A");
        assertThat(InputNormalizer.fullName(null)).isNull();
    }
}
