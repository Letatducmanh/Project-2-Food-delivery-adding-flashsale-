package vn.giaodoan.restaurant.restaurant;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** Chuẩn hóa dữ liệu nhập: số điện thoại, chuỗi chữ và lý do (contracts/restaurant-api.md mục 2 và mục 10). */
class InputNormalizerTest {

    // ----- điện thoại -----

    @Test
    void phoneWithSpacesIsNormalised() {
        assertThat(InputNormalizer.phone("0901 234 567")).contains("0901234567");
    }

    @Test
    void phoneWithDotsIsNormalised() {
        assertThat(InputNormalizer.phone("0901.234.567")).contains("0901234567");
    }

    @Test
    void phoneWithSpacesAndDotsAndOuterWhitespaceIsNormalised() {
        assertThat(InputNormalizer.phone("  0901 234.567  ")).contains("0901234567");
        assertThat(InputNormalizer.phone("\t0901234567\n")).contains("0901234567");
    }

    @Test
    void plainTenDigitPhoneIsKept() {
        assertThat(InputNormalizer.phone("0901234567")).contains("0901234567");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "+84901234567",   // đầu số quốc tế không nhận
            "84901234567",
            "090123456",      // thiếu một chữ số
            "09012345678",    // thừa một chữ số
            "1901234567",     // không bắt đầu bằng 0
            "090123456a",     // có chữ
            "abcdefghij",
            "0901-234-567",   // dấu gạch không nhận
            "(090) 1234567",
            "0901 234 567 8",
            "０９０１２３４５６７" // chữ số toàn chiều rộng không phải 0-9 ASCII
    })
    void invalidPhonesAreRejected(String raw) {
        assertThat(InputNormalizer.phone(raw)).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = { " ", "   ", ". .", "\t" })
    void blankPhoneIsRejected(String raw) {
        assertThat(InputNormalizer.phone(raw)).isEmpty();
    }

    // ----- chuỗi chữ -----

    @Test
    void textIsTrimmedAtBothEnds() {
        assertThat(InputNormalizer.text("  Quán Bún Bò  ")).isEqualTo("Quán Bún Bò");
        assertThat(InputNormalizer.text("\t12 Nguyễn Trãi\n")).isEqualTo("12 Nguyễn Trãi");
        assertThat(InputNormalizer.text("Phường Bến Thành")).isEqualTo("Phường Bến Thành");
    }

    @Test
    void textKeepsInnerSpaces() {
        assertThat(InputNormalizer.text("  Bún  Bò  ")).isEqualTo("Bún  Bò");
    }

    @Test
    void textOfNullOrBlankIsEmptyString() {
        assertThat(InputNormalizer.text(null)).isEmpty();
        assertThat(InputNormalizer.text("   ")).isEmpty();
    }

    // ----- lý do -----

    @Test
    void reasonIsTrimmed() {
        assertThat(InputNormalizer.reason("  Giấy phép mờ  ")).contains("Giấy phép mờ");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = { " ", "     ", "\t\n " })
    void blankReasonIsRejected(String raw) {
        assertThat(InputNormalizer.reason(raw)).isEmpty();
    }

    @Test
    void reasonOf500CharactersIsAcceptedAndOf501IsRejected() {
        assertThat(InputNormalizer.reason("a".repeat(500))).isPresent();
        assertThat(InputNormalizer.reason("a".repeat(501))).isEmpty();
    }

    @Test
    void reasonLengthIsMeasuredAfterTrimming() {
        assertThat(InputNormalizer.reason("  " + "a".repeat(500) + "  ")).isPresent();
        assertThat(InputNormalizer.reason("  " + "a".repeat(501) + "  ")).isEmpty();
    }
}
