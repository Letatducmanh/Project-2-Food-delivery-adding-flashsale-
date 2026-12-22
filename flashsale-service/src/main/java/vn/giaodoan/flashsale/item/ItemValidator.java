package vn.giaodoan.flashsale.item;

import java.util.ArrayList;
import java.util.List;

import org.springframework.http.HttpStatus;
import vn.giaodoan.flashsale.web.ApiException;
import vn.giaodoan.flashsale.web.ErrorCode;
import vn.giaodoan.flashsale.web.FieldError;

/**
 * Kiểm dữ liệu đăng ký món (FR-204, FR-206; research.md D200, D201). Thuần, không phụ thuộc Spring: giá sale &gt; 0; số suất
 * &ge; 1; hạn mức 1–99, không vượt số suất, mặc định 1 khi bỏ trống; mã phiên và mã món dương. Mọi trường sai được báo cùng
 * lúc theo thứ tự {@code sessionId}, {@code dishId}, {@code salePrice}, {@code totalQuantity}, {@code maxPerCustomer}. Việc
 * so giá sale với giá gốc cần restaurant-service nên làm ở {@code ItemRegistrationService}.
 */
public final class ItemValidator {

    static final int MAX_LIMIT = 99;

    private ItemValidator() {
    }

    public record Parsed(long sessionId, long dishId, long salePrice, int totalQuantity, int maxPerCustomer) {
    }

    public static Parsed validate(Long sessionId, Long dishId, Long salePrice, Integer totalQuantity,
            Integer maxPerCustomer) {
        List<FieldError> errors = new ArrayList<>();
        if (sessionId == null || sessionId < 1) {
            errors.add(new FieldError("sessionId", "Mã phiên là bắt buộc và phải dương"));
        }
        if (dishId == null || dishId < 1) {
            errors.add(new FieldError("dishId", "Mã món là bắt buộc và phải dương"));
        }
        if (salePrice == null || salePrice < 1) {
            errors.add(new FieldError("salePrice", "Giá sale là bắt buộc và phải lớn hơn 0"));
        }
        boolean quantityOk = totalQuantity != null && totalQuantity >= 1;
        if (!quantityOk) {
            errors.add(new FieldError("totalQuantity", "Số suất là bắt buộc và phải từ 1 trở lên"));
        }
        int limit = maxPerCustomer == null ? 1 : maxPerCustomer;
        if (limit < 1 || limit > MAX_LIMIT) {
            errors.add(new FieldError("maxPerCustomer", "Hạn mức mỗi khách phải từ 1 đến " + MAX_LIMIT));
        } else if (quantityOk && limit > totalQuantity) {
            errors.add(new FieldError("maxPerCustomer", "Hạn mức mỗi khách không được vượt số suất"));
        }
        if (!errors.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ", errors);
        }
        return new Parsed(sessionId, dishId, salePrice, totalQuantity, limit);
    }
}
