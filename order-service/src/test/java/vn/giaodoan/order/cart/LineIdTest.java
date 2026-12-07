package vn.giaodoan.order.cart;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Mã dòng giỏ: Base64URL không đệm của {@code {dishId}|{ghi chú}} (research.md D92). */
class LineIdTest {

    @Test
    void encodesTheFieldAsUnpaddedBase64Url() {
        String expected = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("901|ít hành".getBytes(StandardCharsets.UTF_8));

        assertThat(LineId.encode(901, "ít hành")).isEqualTo(expected);
        assertThat(LineId.encode(901, "ít hành")).doesNotContain("=", "+", "/");
        assertThat(LineId.field(901, "ít hành")).isEqualTo("901|ít hành");
    }

    @Test
    void noNoteEncodesAnEmptyNotePart() {
        assertThat(LineId.field(901, null)).isEqualTo("901|");
        assertThat(LineId.decode(LineId.encode(901, null))).contains(new LineId.Key(901, null));
    }

    @Test
    void roundTrips() {
        assertThat(LineId.decode(LineId.encode(901, "ít hành"))).contains(new LineId.Key(901, "ít hành"));
        assertThat(LineId.decode(LineId.encode(Long.MAX_VALUE, "😀"))).contains(new LineId.Key(Long.MAX_VALUE, "😀"));
    }

    @Test
    void aNoteWithAPipeIsSplitAtTheFirstPipe() {
        String lineId = LineId.encode(7, "a|b|c");

        assertThat(LineId.decode(lineId)).contains(new LineId.Key(7, "a|b|c"));
        assertThat(LineId.fromField("7|a|b|c")).contains(new LineId.Key(7, "a|b|c"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "!!!", "%%%", "abc=", "a b"})
    void aStringThatIsNotBase64UrlIsEmpty(String lineId) {
        assertThat(LineId.decode(lineId)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"901", "abc|x", "0|x", "-1|x", "|x", "99999999999999999999|x", "restaurant"})
    void aDecodedValueWithoutAValidDishIdAndPipeIsEmpty(String raw) {
        String lineId = Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));

        assertThat(LineId.decode(lineId)).isEmpty();
        assertThat(LineId.fromField(raw)).isEmpty();
    }

    @Test
    void nullIsEmpty() {
        assertThat(LineId.decode(null)).isEmpty();
    }
}
