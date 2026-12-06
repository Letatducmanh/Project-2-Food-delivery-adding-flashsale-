package vn.giaodoan.restaurant.publicview;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Chuẩn hóa từ khóa tìm kiếm (tính năng 006, research.md D50): bỏ U+0000, NFC, gộp khoảng trắng, cắt hai đầu, đếm code
 * point, thoát {@code \}, {@code %}, {@code _} <b>sau</b> khi database đã chuẩn hóa. Đơn vị thuần: hàm bỏ dấu của
 * database là một hàm giả có ghi lại các lần gọi.
 */
class SearchKeywordTest {

    private static final String NUL = String.valueOf((char) 0);

    // ===== chuẩn hóa =====

    @ParameterizedTest(name = "[{0}] là vắng")
    @ValueSource(strings = {"", " ", "   ", "\t", "\n", " ", " ", "  \t\r\n   "})
    void anEmptyOrBlankKeywordIsAbsent(String raw) {
        assertThat(SearchKeyword.normalize(raw)).isEmpty();
    }

    @Test
    void aNullKeywordIsAbsent() {
        assertThat(SearchKeyword.normalize(null)).isEmpty();
    }

    @Test
    void everyKindOfWhiteSpaceBecomesOneSpace() {
        assertThat(SearchKeyword.normalize("  bun \t bo  hue \n")).isEqualTo("bun bo hue");
        assertThat(SearchKeyword.normalize("bun  bo")).isEqualTo("bun bo");
        assertThat(SearchKeyword.normalize("bun\r\n\tbo")).isEqualTo("bun bo");
        assertThat(SearchKeyword.normalize("bun bo")).isEqualTo("bun bo");
    }

    @Test
    void theKeywordIsComposedToNfc() {
        String decomposed = "bún bò";
        String composed = "bún bò";

        assertThat(SearchKeyword.normalize(decomposed)).isEqualTo(composed);
        assertThat(SearchKeyword.normalize(composed)).isEqualTo(composed);
    }

    @Test
    void caseAndAccentsAreLeftToTheDatabase() {
        assertThat(SearchKeyword.normalize("BÚN BÒ")).isEqualTo("BÚN BÒ");
    }

    @Test
    void everyNulCharacterIsRemovedBeforeAnythingElse() {
        assertThat(SearchKeyword.normalize("ph" + NUL + "o")).isEqualTo("pho");
        assertThat(SearchKeyword.normalize(NUL + NUL)).isEmpty();
        assertThat(SearchKeyword.normalize(NUL)).isEmpty();
        assertThat(SearchKeyword.normalize(" " + NUL + " ")).isEmpty();
        // U+0000 giữa hai khoảng trắng: sau khi bỏ, hai khoảng trắng liền nhau phải được gộp
        assertThat(SearchKeyword.normalize("a " + NUL + " b")).isEqualTo("a b");
    }

    // ===== độ dài =====

    @ParameterizedTest(name = "{0} ký tự → hợp lệ = {1}")
    @CsvSource({"1, false", "2, true", "3, true", "149, true", "150, true", "151, false", "300, false"})
    void theLengthMustBeTwoToOneHundredFiftyCodePoints(int length, boolean valid) {
        assertThat(SearchKeyword.hasValidLength(SearchKeyword.normalize("a".repeat(length)))).isEqualTo(valid);
    }

    @Test
    void aNulCharacterNeverCountsTowardTheLength() {
        assertThat(SearchKeyword.hasValidLength(SearchKeyword.normalize("a" + NUL))).as("1 ký tự kèm U+0000").isFalse();
        assertThat(SearchKeyword.hasValidLength(SearchKeyword.normalize("a" + NUL + NUL + NUL))).isFalse();
        assertThat(SearchKeyword.hasValidLength(SearchKeyword.normalize("a" + NUL + "b"))).as("2 ký tự kèm U+0000")
                .isTrue();
        assertThat(SearchKeyword.hasValidLength(SearchKeyword.normalize("a".repeat(150) + NUL))).as("150 + U+0000")
                .isTrue();
        assertThat(SearchKeyword.hasValidLength(SearchKeyword.normalize("a".repeat(75) + NUL + "a".repeat(75))))
                .isTrue();
        assertThat(SearchKeyword.hasValidLength(SearchKeyword.normalize("a".repeat(151) + NUL))).as("151 + U+0000")
                .isFalse();
    }

    @Test
    void theLengthIsCountedInCodePointsNotUtf16Units() {
        String twoEmoji = "😀😀";
        String oneEmoji = "😀";

        assertThat(twoEmoji).hasSize(4);
        assertThat(SearchKeyword.hasValidLength(SearchKeyword.normalize(twoEmoji))).isTrue();
        assertThat(SearchKeyword.hasValidLength(SearchKeyword.normalize(oneEmoji))).isFalse();
        assertThat(SearchKeyword.hasValidLength(SearchKeyword.normalize(oneEmoji.repeat(150)))).isTrue();
        assertThat(SearchKeyword.hasValidLength(SearchKeyword.normalize(oneEmoji.repeat(151)))).isFalse();
    }

    @Test
    void theLengthIsCountedAfterWhiteSpaceIsCollapsedAndTrimmed() {
        assertThat(SearchKeyword.hasValidLength(SearchKeyword.normalize(" a   "))).as("còn 1 ký tự").isFalse();
        assertThat(SearchKeyword.hasValidLength(SearchKeyword.normalize("a      b"))).as("còn 3 ký tự").isTrue();
        assertThat(SearchKeyword.hasValidLength(SearchKeyword.normalize("  " + "a".repeat(150) + "  "))).isTrue();
    }

    @Test
    void theLengthOfAnAbsentKeywordIsNotValid() {
        assertThat(SearchKeyword.hasValidLength("")).isFalse();
    }

    // ===== thoát ký tự LIKE =====

    @Test
    void backslashPercentAndUnderscoreAreEscaped() {
        assertThat(SearchKeyword.escapeLike("a\\b%c_d")).isEqualTo("a\\\\b\\%c\\_d");
        assertThat(SearchKeyword.escapeLike("50%")).isEqualTo("50\\%");
        assertThat(SearchKeyword.escapeLike("a_b")).isEqualTo("a\\_b");
        assertThat(SearchKeyword.escapeLike("x\\y")).isEqualTo("x\\\\y");
        assertThat(SearchKeyword.escapeLike("%%")).isEqualTo("\\%\\%");
    }

    @Test
    void otherCharactersAreLeftAlone() {
        assertThat(SearchKeyword.escapeLike("bun bo hue")).isEqualTo("bun bo hue");
        assertThat(SearchKeyword.escapeLike("o'brien \"x\" (a) [b] *?")).isEqualTo("o'brien \"x\" (a) [b] *?");
        assertThat(SearchKeyword.escapeLike("")).isEmpty();
    }

    // ===== mẫu so khớp: thoát SAU khi database chuẩn hóa =====

    /** Hàm giả của {@code fn_search_text}: chữ thường, và ký tự toàn chiều rộng thành ký tự thường như {@code unaccent}. */
    private static String fakeSearchText(String text) {
        return text.toLowerCase().replace('％', '%').replace('＿', '_').replace('＼', '\\')
                .replace("́", "");
    }

    @Test
    void thePatternIsBuiltFromTheKeyThatTheDatabaseReturns() {
        List<String> received = new ArrayList<>();

        Optional<SearchKeyword.MatchPattern> pattern = SearchKeyword.pattern("Bun Bo", text -> {
            received.add(text);
            return fakeSearchText(text);
        });

        assertThat(received).as("hàm bỏ dấu nhận từ khóa chưa thoát, đúng một lần").containsExactly("Bun Bo");
        assertThat(pattern).isPresent();
        assertThat(pattern.get().key()).isEqualTo("bun bo");
        assertThat(pattern.get().like()).isEqualTo("%bun bo%");
        assertThat(pattern.get().prefix()).isEqualTo("bun bo%");
    }

    @Test
    void theEscapeIsAppliedAfterTheDatabaseNormalisedTheKeyword() {
        List<String> received = new ArrayList<>();

        // ％ (toàn chiều rộng) thành % ở database: nếu thoát trước, % này trở thành ký tự đại diện
        Optional<SearchKeyword.MatchPattern> pattern = SearchKeyword.pattern("％％", text -> {
            received.add(text);
            return fakeSearchText(text);
        });

        assertThat(received).containsExactly("％％");
        assertThat(pattern).isPresent();
        assertThat(pattern.get().key()).isEqualTo("%%");
        assertThat(pattern.get().like()).isEqualTo("%\\%\\%%");
        assertThat(pattern.get().prefix()).isEqualTo("\\%\\%%");
    }

    @Test
    void literalSpecialCharactersAreEscapedInTheLikeAndPrefixButNotInTheKey() {
        Optional<SearchKeyword.MatchPattern> pattern = SearchKeyword.pattern("50% a_b x\\y", SearchKeywordTest::fakeSearchText);

        assertThat(pattern).isPresent();
        assertThat(pattern.get().key()).isEqualTo("50% a_b x\\y");
        assertThat(pattern.get().like()).isEqualTo("%50\\% a\\_b x\\\\y%");
        assertThat(pattern.get().prefix()).isEqualTo("50\\% a\\_b x\\\\y%");
    }

    @Test
    void aKeyThatIsEmptyAfterTheDatabaseNormalisedItGivesNoPattern() {
        List<String> received = new ArrayList<>();

        // Hai dấu thanh tổ hợp đứng một mình: database trả chuỗi rỗng, mẫu %% sẽ khớp tất cả
        Optional<SearchKeyword.MatchPattern> pattern = SearchKeyword.pattern("́́", text -> {
            received.add(text);
            return fakeSearchText(text);
        });

        assertThat(received).containsExactly("́́");
        assertThat(pattern).isEmpty();
    }

    @Test
    void aKeyThatIsOnlyWhiteSpaceAfterTheDatabaseNormalisedItGivesNoPattern() {
        assertThat(SearchKeyword.pattern("x", text -> "")).isEmpty();
        assertThat(SearchKeyword.pattern("x", text -> "   ")).isEmpty();
        assertThat(SearchKeyword.pattern("x", text -> " \t ")).isEmpty();
        assertThat(SearchKeyword.pattern("x", text -> "a")).isPresent();
    }
}
