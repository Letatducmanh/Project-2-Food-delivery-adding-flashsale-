package vn.giaodoan.restaurant.admin;

import java.util.List;

import org.springframework.http.HttpStatus;
import vn.giaodoan.restaurant.restaurant.InputNormalizer;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;
import vn.giaodoan.restaurant.web.FieldError;

/**
 * Thân JSON của từ chối giấy tờ (đường 14) và từ chối hồ sơ (đường 16): {@code {"reason": "..."}}. {@code reason} bắt
 * buộc, bỏ khoảng trắng hai đầu, không rỗng, tối đa 500 ký tự; lỗi tại {@code errors[].field = "reason"}. Chỉ nhận
 * {@code reason}: mọi trường khác (ví dụ {@code reviewedBy}) bị bỏ qua, người xử lý luôn lấy từ {@code X-User-Id}.
 * {@code toString()} không ghi nội dung lý do (không để lý do lọt vào log).
 */
public record ReviewRequest(String reason) {

    /** Lý do đã chuẩn hóa; sai thì {@code 400 VALIDATION_ERROR} tại {@code reason}. {@code request} có thể là {@code null}. */
    public static String validReason(ReviewRequest request) {
        return InputNormalizer.reason(request == null ? null : request.reason()).orElseThrow(
                () -> new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ",
                        List.of(new FieldError("reason",
                                "Lý do là bắt buộc, không được để trống và tối đa "
                                        + InputNormalizer.REASON_MAX_LENGTH + " ký tự"))));
    }

    @Override
    public String toString() {
        return "ReviewRequest[reason=" + (reason == null ? "null" : reason.length() + " ký tự") + "]";
    }
}
