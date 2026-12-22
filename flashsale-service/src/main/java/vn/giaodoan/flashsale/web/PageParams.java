package vn.giaodoan.flashsale.web;

import java.util.ArrayList;
import java.util.List;

import org.springframework.http.HttpStatus;
import vn.giaodoan.flashsale.config.FlashSaleProperties;

/**
 * Tham số phân trang đã kiểm ({@code page}, {@code size}) của danh sách Admin và Merchant (contracts/common.md mục 4):
 * {@code page} từ 0, {@code size} từ 1 tới {@code app.flashsale.paging.max-size}. Sai thì MỘT {@code 400 VALIDATION_ERROR}
 * gom lỗi của cả hai trường.
 */
public record PageParams(int page, int size) {

    /** Áp mặc định ({@code page} 0, {@code size} {@code default-size}) rồi kiểm. */
    public static PageParams of(Integer page, Integer size, FlashSaleProperties.Paging paging) {
        int resolvedPage = page == null ? 0 : page;
        int resolvedSize = size == null ? paging.defaultSize() : size;
        validate(resolvedPage, resolvedSize, paging.maxSize());
        return new PageParams(resolvedPage, resolvedSize);
    }

    /** {@code page < 0} hoặc {@code size} ngoài {@code 1..maxSize}: lỗi tại {@code page} và/hoặc {@code size}. */
    public static void validate(int page, int size, int maxSize) {
        List<FieldError> errors = new ArrayList<>();
        if (page < 0) {
            errors.add(new FieldError("page", "Số trang phải từ 0 trở lên"));
        }
        if (size < 1 || size > maxSize) {
            errors.add(new FieldError("size", "Kích thước trang phải từ 1 đến " + maxSize));
        }
        if (!errors.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ", errors);
        }
    }
}
