package vn.giaodoan.restaurant.restaurant;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import vn.giaodoan.restaurant.restaurant.InputNormalizer.RestaurantDescription;
import vn.giaodoan.restaurant.web.FieldError;

/**
 * Chuẩn hóa mô tả quán (tính năng 007, research.md D74, spec FR-003 và C4): đổi {@code \r\n} thành {@code \n}, từ chối
 * ký tự điều khiển nhóm {@code Cc} khác {@code \n} trên CẢ chuỗi (trước khi cắt khoảng trắng), cắt khoảng trắng hai
 * đầu, trống thì {@code null}, tối đa 500 code point.
 */
class RestaurantDescriptionRulesTest {

    private static final FieldError CONTROL_ERROR = new FieldError("description",
            "Mô tả không được chứa ký tự điều khiển (kể cả tab)");
    private static final FieldError TOO_LONG_ERROR = new FieldError("description", "Mô tả tối đa 500 ký tự");
    private static final String EMOJI = "😀";

    /** Mọi ký tự {@code Cc} khác {@code \n}: U+0000 đến U+0009, U+000B đến U+001F, U+007F đến U+009F. */
    static IntStream controlCharactersOtherThanNewline() {
        return IntStream.concat(IntStream.rangeClosed(0x00, 0x09),
                IntStream.concat(IntStream.rangeClosed(0x0B, 0x1F), IntStream.rangeClosed(0x7F, 0x9F)));
    }

    private static RestaurantDescription normalise(String raw) {
        return InputNormalizer.restaurantDescription(raw);
    }

    private static void assertAccepted(RestaurantDescription result, String expected) {
        assertThat(result.errors()).isEmpty();
        assertThat(result.value()).isEqualTo(expected);
    }

    private static void assertRejected(RestaurantDescription result, FieldError error) {
        assertThat(result.errors()).containsExactly(error);
    }

    @Test
    void theLimitsAreFiveHundredForTheRestaurantAndStillOneThousandForADish() {
        assertThat(InputNormalizer.RESTAURANT_DESCRIPTION_MAX_LENGTH).isEqualTo(500);
        assertThat(InputNormalizer.DESCRIPTION_MAX_LENGTH).isEqualTo(1000);
    }

    @Test
    void crLfBecomesLf() {
        assertAccepted(normalise("a\r\nb"), "a\nb");
        assertAccepted(normalise("a\r\nb\r\nc"), "a\nb\nc");
    }

    @Test
    void aValidDescriptionNeverContainsACarriageReturn() {
        RestaurantDescription result = normalise("Dòng 1\r\nDòng 2\r\n");

        assertThat(result.errors()).isEmpty();
        assertThat(result.value()).doesNotContain("\r").isEqualTo("Dòng 1\nDòng 2");
    }

    @Test
    void aCarriageReturnLeftOverAfterTheCrLfStepIsAControlCharacter() {
        assertRejected(normalise("a\rb"), CONTROL_ERROR);
        // "\r\r\n": chỉ cặp cuối là xuống dòng kiểu Windows; \r đứng trước vẫn đứng riêng
        assertRejected(normalise("a\r\r\nb"), CONTROL_ERROR);
        assertRejected(normalise("a\n\r"), CONTROL_ERROR);
    }

    @Test
    void whitespaceAtBothEndsIsStrippedAndTheMiddleIsKept() {
        assertAccepted(normalise("  abc  "), "abc");
        assertAccepted(normalise(" abc\n"), "abc");
        assertAccepted(normalise("\n\nabc\n\n"), "abc");
        assertAccepted(normalise("a  b\n\nc"), "a  b\n\nc");
    }

    @ParameterizedTest
    @ValueSource(strings = { "", " ", "   ", "\n", "\n\n", " \n \n ", "\r\n", "\r\n\r\n" })
    void blankMeansDeleteAndBecomesNullWithoutError(String raw) {
        assertAccepted(normalise(raw), null);
    }

    @Test
    void nullIsTreatedAsBlank() {
        assertAccepted(normalise(null), null);
    }

    @ParameterizedTest(name = "mã ký tự {0} giữa chuỗi bị từ chối")
    @MethodSource("controlCharactersOtherThanNewline")
    void everyControlCharacterOtherThanNewlineIsRejected(int codePoint) {
        assertRejected(normalise("a" + Character.toString(codePoint) + "b"), CONTROL_ERROR);
    }

    @Test
    void tabNulAndNextLineAreNamedExplicitly() {
        assertRejected(normalise("a\tb"), CONTROL_ERROR);
        assertRejected(normalise("a\u0000b"), CONTROL_ERROR);
        assertRejected(normalise("a\u0085b"), CONTROL_ERROR);
        assertRejected(normalise("a\u007Fb"), CONTROL_ERROR);
    }

    @Test
    void controlCharactersAreCheckedOnTheWholeStringBeforeStripping() {
        assertRejected(normalise("abc\t"), CONTROL_ERROR);
        assertRejected(normalise("\tabc"), CONTROL_ERROR);
        assertRejected(normalise("\t"), CONTROL_ERROR);
        assertRejected(normalise("  \t  "), CONTROL_ERROR);
        assertRejected(normalise("abc\u0000"), CONTROL_ERROR);
    }

    @Test
    void aControlCharacterWinsOverTheLengthCheck() {
        assertRejected(normalise("a".repeat(600) + "\t"), CONTROL_ERROR);
    }

    @Test
    void exactlyFiveHundredCodePointsAreAcceptedAndFiveHundredAndOneAreNot() {
        assertAccepted(normalise("a".repeat(500)), "a".repeat(500));
        assertRejected(normalise("a".repeat(501)), TOO_LONG_ERROR);
    }

    @Test
    void theLengthIsCountedInCodePointsNotUtf16Units() {
        String fiveHundredEmoji = EMOJI.repeat(500);
        assertThat(fiveHundredEmoji.length()).isEqualTo(1000);

        assertAccepted(normalise(fiveHundredEmoji), fiveHundredEmoji);
        assertRejected(normalise(EMOJI.repeat(501)), TOO_LONG_ERROR);
    }

    @Test
    void aNewlineCountsAsOneCodePoint() {
        String limit = "a".repeat(250) + "\n" + "b".repeat(249);
        assertAccepted(normalise(limit), limit);
        assertRejected(normalise("a".repeat(250) + "\n" + "b".repeat(250)), TOO_LONG_ERROR);
    }

    @Test
    void theLengthIsCountedAfterNormalisation() {
        assertAccepted(normalise("  " + "a".repeat(500) + "  "), "a".repeat(500));
        // "\r\n" (2 đơn vị) thành "\n" (1): 250 + 1 + 249 = 500 code point sau khi đổi
        String crLf = "a".repeat(250) + "\r\n" + "b".repeat(249);
        assertAccepted(normalise(crLf), "a".repeat(250) + "\n" + "b".repeat(249));
    }

    @Test
    void markupAccentsAndSymbolsAreKeptVerbatim() {
        String text = "<script>alert(1)</script> & &amp; Phở bò tái 🍜 \"quote\" 'q' 100%";
        assertAccepted(normalise(text), text);
    }

    @Test
    void onlyTheCcGroupIsRejectedFormatAndSeparatorCharactersAreKept() {
        // Cf: U+200E, U+202E; Zl: U+2028; Zp: U+2029 (ở giữa chuỗi nên không bị cắt)
        String text = "a‎b‮c d e";
        assertAccepted(normalise(text), text);
    }

    // ----- ký tự thay thế đứng riêng (sau việc đo #3, T064) -----

    private static final FieldError INVALID_CHARACTER_ERROR = new FieldError("description",
            "Mô tả chứa ký tự không hợp lệ");

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = { "a\uD800b", "a\uDC00b", "a\uDC00\uD800b", "\uD800", "abc\uDBFF", "\uDFFFabc",
            "  \uD800  " })
    void aLoneSurrogateIsRejected(String raw) {
        assertRejected(normalise(raw), INVALID_CHARACTER_ERROR);
    }

    @Test
    void theMessageConstantMatchesTheContract() {
        assertThat(InputNormalizer.DESCRIPTION_INVALID_CHARACTER_MESSAGE).isEqualTo("Mô tả chứa ký tự không hợp lệ");
    }

    @Test
    void aValidSurrogatePairAndAccentsAreAccepted() {
        assertAccepted(normalise("Phở " + EMOJI + " ngon"), "Phở " + EMOJI + " ngon");
        assertAccepted(normalise("😀"), EMOJI);
        assertAccepted(normalise("􏿿"), "􏿿");
    }

    @Test
    void aControlCharacterIsReportedBeforeALoneSurrogate() {
        assertRejected(normalise("a\t\uD800b"), CONTROL_ERROR);
        assertRejected(normalise("a\uD800\tb"), CONTROL_ERROR);
    }

    @Test
    void aLoneSurrogateWinsOverTheLengthCheck() {
        assertRejected(normalise("a".repeat(600) + "\uD800"), INVALID_CHARACTER_ERROR);
    }

    @Test
    void theErrorListHoldsExactlyOneEntryForTheDescriptionField() {
        assertThat(normalise("a\tb").errors()).hasSize(1).extracting(FieldError::field)
                .isEqualTo(List.of("description"));
        assertThat(normalise("a".repeat(501)).errors()).hasSize(1).extracting(FieldError::field)
                .isEqualTo(List.of("description"));
    }
}
