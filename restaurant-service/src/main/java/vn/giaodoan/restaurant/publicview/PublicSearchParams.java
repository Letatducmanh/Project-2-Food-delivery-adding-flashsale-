package vn.giaodoan.restaurant.publicview;

import java.util.ArrayList;
import java.util.List;

import org.springframework.http.HttpStatus;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;
import vn.giaodoan.restaurant.web.FieldError;
import vn.giaodoan.restaurant.web.PageResponse;

/**
 * Tham số của đường danh sách và tìm kiếm công khai, đã kiểm (specs/006-khach-xem-quan/contracts/public-api.md mục 1;
 * research.md D53). Mọi lỗi dữ liệu gom vào <b>một</b> phản hồi {@code 400 VALIDATION_ERROR}: tham số thêm sau này thêm
 * lỗi vào cùng danh sách, vì vậy không gọi {@link PageResponse#validate} (hàm đó ném ngay).
 *
 * @param page từ 0
 * @param size từ 1 đến {@link PageResponse#MAX_SIZE}
 */
record PublicSearchParams(int page, int size) {

    static PublicSearchParams of(int page, int size) {
        List<FieldError> errors = new ArrayList<>();
        if (page < 0) {
            errors.add(new FieldError("page", "Số trang phải từ 0 trở lên"));
        }
        if (size < 1 || size > PageResponse.MAX_SIZE) {
            errors.add(new FieldError("size", "Kích thước trang phải từ 1 đến " + PageResponse.MAX_SIZE));
        }
        if (!errors.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ", errors);
        }
        return new PublicSearchParams(page, size);
    }

    /** Số dòng bỏ qua; kiểu {@code long} để số trang lớn không tràn số. */
    long offset() {
        return (long) page * size;
    }

    /** Số trang của {@code totalElements} dòng. */
    int totalPages(long totalElements) {
        return (int) Math.min(Integer.MAX_VALUE, (totalElements + size - 1) / size);
    }
}
