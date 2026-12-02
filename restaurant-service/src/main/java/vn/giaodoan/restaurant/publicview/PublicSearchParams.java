package vn.giaodoan.restaurant.publicview;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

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
 * @param page      từ 0
 * @param size      từ 1 đến {@link PageResponse#MAX_SIZE}
 * @param cuisineId mã loại hình đang dùng cần lọc, {@code null} khi không lọc
 * @param keyword   từ khóa đã chuẩn hóa ({@link SearchKeyword#normalize}), 2 đến 150 ký tự; {@code null} khi vắng
 */
record PublicSearchParams(int page, int size, Short cuisineId, String keyword) {

    /** Thông điệp lỗi của {@code cuisine}, đúng chữ ở contracts/public-api.md mục 1. */
    static final String CUISINE_UNKNOWN = "Loại hình không tồn tại hoặc đã ngừng dùng";
    static final String CUISINE_SEVERAL = "Chỉ được chọn một loại hình";

    /** Thông điệp lỗi của {@code q}, đúng chữ ở contracts/public-api.md mục 1. */
    static final String KEYWORD_REQUIRED = "Từ khóa là bắt buộc";
    static final String KEYWORD_LENGTH = "Từ khóa phải từ 2 đến 150 ký tự";

    /**
     * @param cuisine       các giá trị của tham số {@code cuisine}, đọc từng giá trị riêng (dấu phẩy không tách giá trị);
     *                      {@code null} hoặc rỗng là vắng; chuỗi rỗng cũng là vắng
     * @param cuisineLookup tra slug trong {@code cuisine_types} đang dùng; <b>không</b> được gọi khi đã biết giá trị sai
     * @param keyword       giá trị thô của tham số {@code q}; vắng (sau khi chuẩn hóa) là hợp lệ khi {@code keywordRequired}
     *                      là {@code false}
     * @param keywordRequired {@code true} ở đường tìm món
     */
    static PublicSearchParams of(int page, int size, String[] cuisine,
            Function<String, Optional<Short>> cuisineLookup, String keyword, boolean keywordRequired) {
        List<FieldError> errors = new ArrayList<>();
        String normalized = SearchKeyword.normalize(keyword);
        String validKeyword = null;
        if (normalized.isEmpty()) {
            if (keywordRequired) {
                errors.add(new FieldError("q", KEYWORD_REQUIRED));
            }
        } else if (!SearchKeyword.hasValidLength(normalized)) {
            errors.add(new FieldError("q", KEYWORD_LENGTH));
        } else {
            validKeyword = normalized;
        }
        Short cuisineId = null;
        if (cuisine != null && cuisine.length > 1) {
            errors.add(new FieldError("cuisine", CUISINE_SEVERAL));
        } else if (cuisine != null && cuisine.length == 1 && !cuisine[0].isEmpty()) {
            // U+0000 coi là slug không tồn tại, kiểm trước khi gọi database (PostgreSQL từ chối ký tự này)
            Optional<Short> found = cuisine[0].indexOf('\0') >= 0 ? Optional.empty()
                    : cuisineLookup.apply(cuisine[0]);
            if (found.isPresent()) {
                cuisineId = found.get();
            } else {
                errors.add(new FieldError("cuisine", CUISINE_UNKNOWN));
            }
        }
        if (page < 0) {
            errors.add(new FieldError("page", "Số trang phải từ 0 trở lên"));
        }
        if (size < 1 || size > PageResponse.MAX_SIZE) {
            errors.add(new FieldError("size", "Kích thước trang phải từ 1 đến " + PageResponse.MAX_SIZE));
        }
        if (!errors.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ", errors);
        }
        return new PublicSearchParams(page, size, cuisineId, validKeyword);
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
