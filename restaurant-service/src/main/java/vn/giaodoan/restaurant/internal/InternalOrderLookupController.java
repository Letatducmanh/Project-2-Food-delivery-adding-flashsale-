package vn.giaodoan.restaurant.internal;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;
import vn.giaodoan.restaurant.web.FieldError;

/**
 * Đường đọc nội bộ cho order-service (tính năng 008, research.md D83,
 * specs/008-order-service/contracts/restaurant-internal-api.md). Chỉ order-service gọi qua OpenFeign trong mạng Docker;
 * Gateway chặn mọi đường {@code /api/*}{@code /internal/**} từ ngoài. Không đọc {@code X-User-*}, không đòi vai trò
 * ({@code RoleInterceptor} không có luật cho {@code /internal/**}).
 */
@RestController
public class InternalOrderLookupController {

    /** Số mã món khác nhau tối đa trong một lần gọi (giỏ có tối đa 30 dòng, thêm một mã khi thêm món mới). */
    static final int MAX_DISH_IDS = 31;

    private static final Pattern POSITIVE_INTEGER = Pattern.compile("[1-9][0-9]{0,18}");

    private final OrderLookupQuery query;

    InternalOrderLookupController(OrderLookupQuery query) {
        this.query = query;
    }

    /**
     * {@code dishIds}: 1–31 số nguyên dương, ngăn bằng dấu phẩy hoặc lặp tham số; trùng được gộp. Thiếu, rỗng, không phải
     * số nguyên dương hay quá 31 mã khác nhau: {@code 400 VALIDATION_ERROR} tại {@code dishIds}.
     */
    @GetMapping("/internal/order-lookup")
    public OrderLookupResponse lookup(@RequestParam(name = "dishIds", required = false) List<String> dishIds) {
        return query.find(parse(dishIds));
    }

    private static Set<Long> parse(List<String> raw) {
        Set<Long> ids = new LinkedHashSet<>();
        if (raw == null || raw.isEmpty()) {
            throw invalid();
        }
        for (String value : raw) {
            // Spring có thể đã tách theo dấu phẩy hoặc chưa (tham số lặp): tách lại, giữ phần rỗng để từ chối "1,,2"
            for (String part : (value == null ? "" : value).split(",", -1)) {
                ids.add(parseId(part.strip()));
            }
        }
        if (ids.size() > MAX_DISH_IDS) {
            throw invalid();
        }
        return ids;
    }

    private static long parseId(String value) {
        if (POSITIVE_INTEGER.matcher(value).matches()) {
            try {
                return Long.parseLong(value);
            } catch (NumberFormatException ex) {
                // vượt phạm vi long: coi như sai định dạng
            }
        }
        throw invalid();
    }

    private static ApiException invalid() {
        return new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ",
                List.of(new FieldError("dishIds", "Danh sách món phải có từ 1 đến " + MAX_DISH_IDS
                        + " mã số nguyên dương")));
    }
}
