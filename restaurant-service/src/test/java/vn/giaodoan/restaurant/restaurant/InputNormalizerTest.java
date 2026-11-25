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

    // ----- thực đơn (tính năng 005, research.md D31) -----

    @Test
    void dishNameIsStrippedAndLimitedTo150Characters() {
        assertThat(InputNormalizer.dishName("  Bún bò Huế 	")).contains("Bún bò Huế");
        assertThat(InputNormalizer.dishName("a".repeat(150))).isPresent();
        assertThat(InputNormalizer.dishName("a".repeat(151))).isEmpty();
        assertThat(InputNormalizer.dishName("   ")).isEmpty();
        assertThat(InputNormalizer.dishName(null)).isEmpty();
    }

    @Test
    void dishDescriptionIsStrippedAndBlankBecomesNull() {
        assertThat(InputNormalizer.dishDescription("  Nước dùng đậm \n")).isEqualTo("Nước dùng đậm");
        assertThat(InputNormalizer.dishDescription("   ")).isNull();
        assertThat(InputNormalizer.dishDescription("")).isNull();
        assertThat(InputNormalizer.dishDescription(null)).isNull();
    }

    @Test
    void dishDescriptionIsLimitedTo1000Characters() {
        assertThat(InputNormalizer.descriptionTooLong("a".repeat(1000))).isFalse();
        assertThat(InputNormalizer.descriptionTooLong("a".repeat(1001))).isTrue();
        assertThat(InputNormalizer.descriptionTooLong(null)).isFalse();
    }

    @Test
    void lengthsCountUnicodeCharactersLikeVarcharNotUtf16Units() {
        // 100 ký tự ngoài mặt phẳng cơ bản là 200 đơn vị UTF-16 nhưng 100 ký tự cho PostgreSQL
        assertThat(InputNormalizer.categoryName("😀".repeat(100))).isPresent();
        assertThat(InputNormalizer.categoryName("😀".repeat(101))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "55000", "10000000", "0001"})
    void priceAcceptsWholeDongBetweenOneAndTenMillion(String raw) {
        assertThat(InputNormalizer.parsePrice(raw)).isPresent();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-5", "abc", "1.5", "1,5", "10000001", "99999999999999999999", " 5000", "5000 ",
            "+5000", "٣٠٠٠", "1e3"})
    void priceRejectsEverythingElse(String raw) {
        assertThat(InputNormalizer.parsePrice(raw)).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    void priceRejectsNullAndEmpty(String raw) {
        assertThat(InputNormalizer.parsePrice(raw)).isEmpty();
    }

    @Test
    void priceBoundsAreTheConstants() {
        assertThat(InputNormalizer.parsePrice("10000000")).hasValue(InputNormalizer.MAX_PRICE);
        assertThat(InputNormalizer.parsePrice("1")).hasValue(InputNormalizer.MIN_PRICE);
    }

    @Test
    void reasonIsReusedFromTheExistingNormalizerWith500Characters() {
        // Thực đơn dùng lại InputNormalizer.reason và REASON_MAX_LENGTH của 004 (không có hàm riêng cho lý do)
        assertThat(InputNormalizer.reason("a".repeat(InputNormalizer.REASON_MAX_LENGTH))).isPresent();
        assertThat(InputNormalizer.reason("a".repeat(InputNormalizer.REASON_MAX_LENGTH + 1))).isEmpty();
        assertThat(InputNormalizer.reason("  Ảnh không rõ  ")).contains("Ảnh không rõ");
    }
}
