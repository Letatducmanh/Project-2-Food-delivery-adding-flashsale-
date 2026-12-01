package vn.giaodoan.restaurant.menu;

import java.util.List;
import java.util.Optional;

import vn.giaodoan.restaurant.restaurant.InputNormalizer;
import vn.giaodoan.restaurant.web.FieldError;

/**
 * Thân tạo và đổi tên danh mục (contracts/menu-api.md mục 1, đường 2 và 3): {@code name} bắt buộc, chuẩn hóa bằng
 * {@link InputNormalizer#categoryName} (bỏ khoảng trắng hai đầu, NFC, 1 đến 100 ký tự).
 */
public record CategoryNameRequest(String name) {

    /**
     * Tên đã chuẩn hóa. {@code request} là {@code null} khi thân thiếu hẳn. Sai thì {@code 400 VALIDATION_ERROR} tại
     * {@code name}.
     */
    public static String validName(CategoryNameRequest request) {
        Optional<String> name = InputNormalizer.categoryName(request == null ? null : request.name());
        if (name.isEmpty()) {
            DishForm.throwIfErrors(List.of(new FieldError("name", "Tên danh mục phải có từ 1 đến "
                    + InputNormalizer.CATEGORY_NAME_MAX_LENGTH + " ký tự")));
        }
        return name.orElseThrow();
    }
}
