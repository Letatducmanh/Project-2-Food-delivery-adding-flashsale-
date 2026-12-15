package vn.giaodoan.payment.web;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;

/** Lỗi nghiệp vụ có chủ đích: mã HTTP, mã lỗi, thông báo cho người dùng và (tùy chọn) dữ liệu kèm {@code details}. */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final ErrorCode code;
    private final Map<String, Object> details;

    public ApiException(HttpStatus status, ErrorCode code, String message) {
        this(status, code, message, null);
    }

    public ApiException(HttpStatus status, ErrorCode code, String message, Map<String, Object> details) {
        super(message);
        this.status = status;
        this.code = code;
        // giữ thứ tự khóa và cho phép giá trị null (ví dụ paymentDeadline của bản ghi không có hạn)
        this.details = details == null ? null : Collections.unmodifiableMap(new LinkedHashMap<>(details));
    }

    public HttpStatus status() {
        return status;
    }

    public ErrorCode code() {
        return code;
    }

    /** Dữ liệu kèm, hoặc {@code null} nếu mã lỗi này không có. */
    public Map<String, Object> details() {
        return details;
    }
}
