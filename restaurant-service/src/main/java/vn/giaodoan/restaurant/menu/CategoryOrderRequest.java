package vn.giaodoan.restaurant.menu;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;

import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.restaurant.JsonValues;
import vn.giaodoan.restaurant.web.FieldError;

/**
 * Thân {@code PUT /restaurants/me/menu-categories/order} (contracts/menu-api.md mục 1, đường 4): {@code categoryIds} là
 * mảng số nguyên bắt buộc (có thể rỗng). Giữ dạng {@link JsonNode} để kiểm chặt kiểu (xem {@link JsonValues}). Mảng có
 * khớp tập danh mục của quán hay không do tầng dịch vụ kiểm.
 */
public record CategoryOrderRequest(JsonNode categoryIds) {

    /** {@code request} là {@code null} khi thân thiếu hẳn. Sai thì {@code 400 VALIDATION_ERROR} tại {@code categoryIds}. */
    public static List<Long> validIds(CategoryOrderRequest request) {
        JsonNode array = request == null ? null : request.categoryIds();
        if (array == null || !array.isArray()) {
            throw invalid();
        }
        List<Long> ids = new ArrayList<>(array.size());
        for (JsonNode element : array) {
            OptionalLong id = JsonValues.integral(element);
            if (id.isEmpty()) {
                throw invalid();
            }
            ids.add(id.getAsLong());
        }
        return ids;
    }

    private static RuntimeException invalid() {
        return DishForm.validationError(
                List.of(new FieldError("categoryIds", "Danh sách mã danh mục phải là mảng số nguyên")));
    }
}
