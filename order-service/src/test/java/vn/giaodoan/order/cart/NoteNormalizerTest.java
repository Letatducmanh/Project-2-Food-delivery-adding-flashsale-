package vn.giaodoan.order.cart;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.text.Normalizer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Ghi chú của dòng giỏ (research.md D92, contracts/cart-api.md mục 3). */
class NoteNormalizerTest {

    @Test
    void trimsBothEnds() {
        assertThat(NoteNormalizer.normalize("  ít đá  ")).isEqualTo("ít đá");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   ", "　"})
    void blankBecomesNull(String raw) {
        assertThat(NoteNormalizer.normalize(raw)).isNull();
    }

    @Test
    void nullStaysNull() {
        assertThat(NoteNormalizer.normalize(null)).isNull();
    }

    @Test
    void composedAndDecomposedFormsAreTheSameNote() {
        String decomposed = Normalizer.normalize("ít đá", Normalizer.Form.NFD);
        String composed = Normalizer.normalize("ít đá", Normalizer.Form.NFC);
        assertThat(decomposed).isNotEqualTo(composed);

        assertThat(NoteNormalizer.normalize("  " + decomposed + "  ")).isEqualTo(composed);
        assertThat(NoteNormalizer.normalize(composed)).isEqualTo(composed);
    }

    @Test
    void twoHundredCodePointsAreAcceptedAndTwoHundredOneAreRejected() {
        // "😀" là một code point nhưng hai char: giới hạn tính theo code point
        String twoHundred = "😀".repeat(100) + "a".repeat(100);
        assertThat(twoHundred.codePointCount(0, twoHundred.length())).isEqualTo(200);
        assertThat(NoteNormalizer.normalize(twoHundred)).isEqualTo(twoHundred);

        assertThatThrownBy(() -> NoteNormalizer.normalize(twoHundred + "b"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void lengthIsCountedAfterNormalization() {
        // 200 ký tự dựng sẵn viết dạng tổ hợp dài hơn 200 code point trước khi chuẩn hóa
        String decomposed = Normalizer.normalize("á".repeat(200), Normalizer.Form.NFD);
        assertThat(decomposed.codePointCount(0, decomposed.length())).isEqualTo(400);

        assertThat(NoteNormalizer.normalize(decomposed)).isEqualTo("á".repeat(200));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ít\tđá", "ít\nđá", "ít\rđá", "ít\u0000đá", "ít\u007fđá", "ít\u0085đá"})
    void controlCharactersInsideAreRejected(String raw) {
        assertThatThrownBy(() -> NoteNormalizer.normalize(raw)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aPipeIsAllowedInsideANote() {
        assertThat(NoteNormalizer.normalize("ít | nhiều")).isEqualTo("ít | nhiều");
    }
}
