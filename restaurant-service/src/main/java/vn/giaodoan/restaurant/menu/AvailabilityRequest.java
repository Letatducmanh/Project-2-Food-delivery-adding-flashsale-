package vn.giaodoan.restaurant.menu;

import java.util.List;

import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.web.FieldError;

/**
 * Thân {@code PUT /restaurants/me/dishes/{dishId}/availability} (contracts/menu-api.md mục 7): {@code available} bắt
 * buộc đúng kiểu logic JSON; chuỗi {@code "true"} hay số không được ép kiểu. KHÔNG có {@code version}: thao tác lặp lại
 * được; trường lạ trong thân bị bỏ qua.
 */
public record AvailabilityRequest(JsonNode available) {

    /** {@code request} là {@code null} khi thân thiếu hẳn. Sai thì {@code 400 VALIDATION_ERROR} tại {@code available}. */
    public static boolean validate(AvailabilityRequest request) {
        JsonNode node = request == null ? null : request.available();
        if (node == null || !node.isBoolean()) {
            DishForm.throwIfErrors(
                    List.of(new FieldError("available", "Trạng thái còn món phải là true hoặc false")));
        }
        return node.booleanValue();
    }
}
