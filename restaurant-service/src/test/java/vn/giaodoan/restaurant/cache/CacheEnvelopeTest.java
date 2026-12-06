package vn.giaodoan.restaurant.cache;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Phong bì {@code {"v":1,"data":...}} của giá trị đệm (tính năng 006, research.md D39). */
class CacheEnvelopeTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final CacheEnvelope ENVELOPE = new CacheEnvelope(JSON);

    /** Record mẫu: một trường nguyên thủy, chữ, số thập phân, số đóng hộp và danh sách. */
    record Sample(long id, String name, BigDecimal rating, Integer count, List<String> tags) {
    }

    private static final TypeReference<Sample> SAMPLE = new TypeReference<>() {
    };
    private static final TypeReference<List<Sample>> SAMPLES = new TypeReference<>() {
    };
    private static final Predicate<Sample> COMPLETE = sample -> sample.name() != null && sample.rating() != null
            && sample.count() != null && sample.tags() != null;
    private static final Predicate<List<Sample>> ALL_COMPLETE = list -> list.stream().allMatch(COMPLETE);

    private static final Sample VALUE = new Sample(7, "Bún bò Huế", new BigDecimal("4.50"), 12, List.of("a", "b"));

    private static final String GOOD_DATA =
            "{\"id\":7,\"name\":\"x\",\"rating\":4.50,\"count\":1,\"tags\":[]}";

    @Test
    void wrapWritesVersionOneAndTheData() {
        String wrapped = ENVELOPE.wrap(VALUE);

        assertThat(wrapped).isEqualTo("{\"v\":1,\"data\":" + JSON.writeValueAsString(VALUE) + "}");
        assertThat(JSON.readTree(wrapped).propertyNames()).containsExactly("v", "data");
    }

    @Test
    void aWrappedValueReadsBackEqual() {
        Optional<Sample> read = ENVELOPE.unwrap(ENVELOPE.wrap(VALUE), SAMPLE, COMPLETE);

        assertThat(read).contains(VALUE);
    }

    @Test
    void aListReadsBackEqual() {
        List<Sample> values = List.of(VALUE, new Sample(8, "y", new BigDecimal("0.00"), 0, List.of()));

        assertThat(ENVELOPE.unwrap(ENVELOPE.wrap(values), SAMPLES, ALL_COMPLETE)).contains(values);
    }

    @ParameterizedTest(name = "giữ nguyên số chữ số thập phân của {0}")
    @MethodSource("decimals")
    void theScaleOfADecimalIsKept(String decimal) {
        Sample value = new Sample(1, "x", new BigDecimal(decimal), 0, List.of());

        String wrapped = ENVELOPE.wrap(value);
        Sample read = ENVELOPE.unwrap(wrapped, SAMPLE, COMPLETE).orElseThrow();

        assertThat(wrapped).contains("\"rating\":" + decimal);
        assertThat(read.rating()).isEqualTo(new BigDecimal(decimal));
        assertThat(ENVELOPE.wrap(read)).isEqualTo(wrapped);
    }

    static Stream<String> decimals() {
        return Stream.of("0.00", "4.50", "5.00", "3.07");
    }

    @Test
    void aWellFormedLiteralIsAccepted() {
        // Chốt rằng các ca hỏng bên dưới hỏng đúng vì chỗ được đổi, không phải vì mẫu gốc sai
        assertThat(ENVELOPE.unwrap("{\"v\":1,\"data\":" + GOOD_DATA + "}", SAMPLE, COMPLETE)).isPresent();
    }

    static Stream<Arguments> broken() {
        return Stream.of(
                Arguments.of("chuỗi rỗng", ""),
                Arguments.of("không phải JSON", "khong phai json"),
                Arguments.of("JSON cụt", "{\"v\":1,\"data\":"),
                Arguments.of("thừa chữ phía sau", "{\"v\":1,\"data\":" + GOOD_DATA + "} x"),
                Arguments.of("null", "null"),
                Arguments.of("mảng", "[]"),
                Arguments.of("số", "5"),
                Arguments.of("đối tượng rỗng", "{}"),
                Arguments.of("thiếu v", "{\"data\":" + GOOD_DATA + "}"),
                Arguments.of("v bằng 2", "{\"v\":2,\"data\":" + GOOD_DATA + "}"),
                Arguments.of("v là chữ", "{\"v\":\"1\",\"data\":" + GOOD_DATA + "}"),
                Arguments.of("v là số thập phân", "{\"v\":1.5,\"data\":" + GOOD_DATA + "}"),
                Arguments.of("v tràn int", "{\"v\":4294967297,\"data\":" + GOOD_DATA + "}"),
                Arguments.of("thiếu data", "{\"v\":1}"),
                Arguments.of("data null", "{\"v\":1,\"data\":null}"),
                Arguments.of("data rỗng", "{\"v\":1,\"data\":{}}"),
                Arguments.of("data là chữ", "{\"v\":1,\"data\":\"x\"}"),
                Arguments.of("data là mảng", "{\"v\":1,\"data\":[]}"),
                Arguments.of("thiếu trường nguyên thủy",
                        "{\"v\":1,\"data\":{\"name\":\"x\",\"rating\":4.50,\"count\":1,\"tags\":[]}}"),
                Arguments.of("thiếu trường bắt buộc",
                        "{\"v\":1,\"data\":{\"id\":7,\"rating\":4.50,\"count\":1,\"tags\":[]}}"),
                Arguments.of("trường bắt buộc null",
                        "{\"v\":1,\"data\":{\"id\":7,\"name\":null,\"rating\":4.50,\"count\":1,\"tags\":[]}}"),
                Arguments.of("số viết thành chữ", "{\"v\":1,\"data\":" + GOOD_DATA.replace("\"id\":7", "\"id\":\"7\"")
                        + "}"),
                Arguments.of("chữ viết thành số", "{\"v\":1,\"data\":" + GOOD_DATA.replace("\"x\"", "5") + "}"),
                Arguments.of("thập phân viết thành chữ",
                        "{\"v\":1,\"data\":" + GOOD_DATA.replace("4.50", "\"4.50\"") + "}"),
                Arguments.of("số nguyên viết thành thập phân",
                        "{\"v\":1,\"data\":" + GOOD_DATA.replace("\"count\":1", "\"count\":1.5") + "}"),
                Arguments.of("danh sách viết thành chữ",
                        "{\"v\":1,\"data\":" + GOOD_DATA.replace("[]", "\"a\"") + "}"));
    }

    @ParameterizedTest(name = "hỏng: {0}")
    @MethodSource("broken")
    void aBrokenValueIsReportedAsBrokenWithoutThrowing(String description, String value) {
        assertThat(ENVELOPE.unwrap(value, SAMPLE, COMPLETE)).isEmpty();
    }

    @Test
    void aListWithABrokenElementIsBroken() {
        assertThat(ENVELOPE.unwrap("{\"v\":1,\"data\":[" + GOOD_DATA + ",{}]}", SAMPLES, ALL_COMPLETE)).isEmpty();
        // phần tử null làm hàm kiểm ném NullPointerException: vẫn chỉ là "hỏng"
        assertThat(ENVELOPE.unwrap("{\"v\":1,\"data\":[null]}", SAMPLES, ALL_COMPLETE)).isEmpty();
    }
}
