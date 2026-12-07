package vn.giaodoan.restaurant.cache;

import java.util.Optional;
import java.util.function.Predicate;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.cfg.CoercionAction;
import tools.jackson.databind.cfg.CoercionInputShape;
import tools.jackson.databind.cfg.JsonNodeFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.type.LogicalType;

/**
 * Phong bì {@code {"v":1,"data":...}} của giá trị đệm (research.md D39). Đọc lại chặt tay: JSON hợp lệ nhưng sai hình
 * (ví dụ {@code {}}) nếu đọc thẳng sẽ ra phản hồi rỗng trường, nên mọi trường hợp sai đều coi là <b>hỏng</b> và trả
 * {@link Optional#empty()}, không ném ra ngoài.
 *
 * <p>Tính năng sau thêm trường vào dữ liệu đệm thì phải tăng số phiên bản của loại khóa đó (contracts/public-api.md mục
 * 6). Từ tính năng 007 số phiên bản theo từng loại khóa: {@link PublicCacheKeys#envelopeVersion}; hàm tạo một tham số
 * giữ phiên bản {@link #VERSION} cho loại chưa đổi hình dạng.
 */
public class CacheEnvelope {

    /** Phiên bản gốc của 006; loại khóa chưa đổi hình dạng (thực đơn, danh sách loại hình) vẫn dùng số này. */
    static final int VERSION = 1;

    private final int version;
    /** Ghi bằng đúng cấu hình của service. */
    private final JsonMapper writer;
    /** Đọc bản đệm: giữ số chữ số thập phân, không tự đổi kiểu, không bỏ qua chữ thừa phía sau. */
    private final JsonMapper strictReader;

    public CacheEnvelope(JsonMapper json) {
        this(json, VERSION);
    }

    /** Phong bì có số phiên bản {@code version}: chỉ ghi và chỉ nhận đúng số đó (tính năng 007, research.md D72). */
    public CacheEnvelope(JsonMapper json, int version) {
        this.version = version;
        this.writer = json;
        this.strictReader = json.rebuild()
                .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
                .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                .disable(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES)
                .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
                .withCoercionConfig(LogicalType.Textual, config -> config
                        .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                        .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                        .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail))
                .build();
    }

    public String wrap(Object data) {
        return "{\"v\":" + version + ",\"data\":" + writer.writeValueAsString(data) + "}";
    }

    /**
     * Mở phong bì. Rỗng nghĩa là bản đệm hỏng: không phải JSON, {@code v} thiếu hoặc khác phiên bản của phong bì này, thiếu
     * {@code data}, sai kiểu, hoặc {@code complete} cho biết thiếu trường bắt buộc.
     *
     * @param complete kiểm các trường bắt buộc của kiểu; được phép ném ngoại lệ (coi là hỏng)
     */
    public <T> Optional<T> unwrap(String value, TypeReference<T> type, Predicate<? super T> complete) {
        try {
            JsonNode root = strictReader.readTree(value);
            if (!root.isObject()) {
                return Optional.empty();
            }
            JsonNode version = root.get("v");
            if (version == null || !version.isIntegralNumber() || version.asLong() != this.version) {
                return Optional.empty();
            }
            JsonNode data = root.get("data");
            if (data == null || data.isNull()) {
                return Optional.empty();
            }
            T result = strictReader.readerFor(type).readValue(data);
            return result != null && complete.test(result) ? Optional.of(result) : Optional.empty();
        } catch (RuntimeException broken) {
            return Optional.empty();
        }
    }
}
