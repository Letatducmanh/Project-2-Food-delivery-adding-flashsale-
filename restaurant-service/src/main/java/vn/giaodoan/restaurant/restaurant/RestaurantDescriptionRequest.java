package vn.giaodoan.restaurant.restaurant;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;

import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.web.FieldError;

/**
 * Thân {@code PUT /restaurants/me/description} (tính năng 007, D65; contracts/merchant-media-api.md mục 5). Hai trường
 * giữ nguyên dạng {@link JsonNode} như {@link OperatingStatusRequest} để kiểm CHẶT ở bậc 2 của hợp đồng: {@code version}
 * là số nguyên JSON không âm; {@code description} phải là chuỗi JSON (vắng, {@code null}, số, mảng, đối tượng, logic đều
 * lỗi; muốn xóa thì gửi chuỗi rỗng). Trường lạ (kể cả {@code restaurantId}, {@code ownerId}) bị bỏ qua.
 */
public record RestaurantDescriptionRequest(JsonNode version, JsonNode description) {

    public static final String VERSION_FIELD = "version";
    public static final String VERSION_MESSAGE = "Thiếu số phiên bản hoặc không hợp lệ";
    public static final String DESCRIPTION_FIELD = "description";
    public static final String MISSING_DESCRIPTION_MESSAGE = "Thiếu mô tả; gửi chuỗi rỗng để xóa";

    /** Lỗi bậc 2 của thân {@code request} (có thể {@code null} khi thân thiếu hẳn), gom cả hai trường. */
    public static List<FieldError> typeErrors(RestaurantDescriptionRequest request) {
        List<FieldError> errors = new ArrayList<>();
        if (request == null || request.parsedVersion().isEmpty()) {
            errors.add(new FieldError(VERSION_FIELD, VERSION_MESSAGE));
        }
        if (request == null || request.rawDescription() == null) {
            errors.add(new FieldError(DESCRIPTION_FIELD, MISSING_DESCRIPTION_MESSAGE));
        }
        return errors;
    }

    /** {@code version} hợp lệ (số nguyên JSON vừa 64 bit, không âm), hoặc rỗng. */
    public OptionalLong parsedVersion() {
        OptionalLong value = JsonValues.integral(version);
        return value.isPresent() && value.getAsLong() >= 0 ? value : OptionalLong.empty();
    }

    /** Chuỗi mô tả chưa chuẩn hóa, hoặc {@code null} khi vắng hay không phải chuỗi JSON. */
    public String rawDescription() {
        return JsonValues.isAbsent(description) || !description.isString() ? null : description.stringValue();
    }

    /** Không in mô tả người gọi gửi. */
    @Override
    public String toString() {
        return "RestaurantDescriptionRequest[version=" + parsedVersion() + ", description=(ẩn)]";
    }
}
