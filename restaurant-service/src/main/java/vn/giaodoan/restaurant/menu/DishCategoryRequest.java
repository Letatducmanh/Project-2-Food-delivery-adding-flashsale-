package vn.giaodoan.restaurant.menu;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;

import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.restaurant.JsonValues;
import vn.giaodoan.restaurant.web.FieldError;

/**
 * Thân {@code PUT /restaurants/me/dishes/{dishId}/category} (contracts/menu-api.md mục 6): {@code version} bắt buộc;
 * {@code categoryId} là {@code null} hoặc VẮNG nghĩa là bỏ danh mục. Giữ dạng {@link JsonNode} để kiểm chặt kiểu (chuỗi,
 * số thực, {@code true} không được ép thành số; xem {@link JsonValues}).
 */
public record DishCategoryRequest(JsonNode version, JsonNode categoryId) {

    /** Dữ liệu đã kiểm kiểu; {@code categoryId} có thuộc quán hay không kiểm dưới khóa dòng món. */
    public record Valid(long version, Long categoryId) {
    }

    /** {@code request} là {@code null} khi thân thiếu hẳn. Sai thì {@code 400 VALIDATION_ERROR} theo trường. */
    public static Valid validate(DishCategoryRequest request) {
        List<FieldError> errors = new ArrayList<>();

        OptionalLong version = request == null ? OptionalLong.empty() : JsonValues.integral(request.version());
        if (version.isEmpty()) {
            errors.add(new FieldError("version", "Thiếu số phiên bản hoặc không hợp lệ"));
        }

        Long category = null;
        if (request != null && !JsonValues.isAbsent(request.categoryId())) {
            OptionalLong id = JsonValues.integral(request.categoryId());
            if (id.isEmpty()) {
                errors.add(new FieldError(DishForm.CATEGORY_FIELD, "Danh mục không hợp lệ"));
            } else {
                category = id.getAsLong();
            }
        }

        DishForm.throwIfErrors(errors);
        return new Valid(version.getAsLong(), category);
    }
}
