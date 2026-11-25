package vn.giaodoan.restaurant.web;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;

/**
 * Trang kết quả (contracts/restaurant-api.md mục 0): {@code page} tính từ 0, {@code size} mặc định 20 tối đa 100.
 */
public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 100;

    public static <T> PageResponse<T> of(Page<?> page, List<T> content) {
        return new PageResponse<>(content, page.getNumber(), page.getSize(), page.getTotalElements(),
                page.getTotalPages());
    }

    /** {@code page < 0} hoặc {@code size} ngoài {@code 1..100}: {@code 400 VALIDATION_ERROR} tại {@code page} và/hoặc {@code size}. */
    public static void validate(int page, int size) {
        List<FieldError> errors = new java.util.ArrayList<>();
        if (page < 0) {
            errors.add(new FieldError("page", "Số trang phải từ 0 trở lên"));
        }
        if (size < 1 || size > MAX_SIZE) {
            errors.add(new FieldError("size", "Kích thước trang phải từ 1 đến " + MAX_SIZE));
        }
        if (!errors.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ", errors);
        }
    }
}
