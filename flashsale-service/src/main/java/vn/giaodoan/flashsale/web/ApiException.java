package vn.giaodoan.flashsale.web;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;

/**
 * Lỗi nghiệp vụ có chủ đích: mã HTTP, mã lỗi, thông báo cho người dùng, (tùy chọn) lỗi theo trường và (tùy chọn) dữ liệu
 * kèm {@code details} (contracts/common.md mục 3).
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final ErrorCode code;
    private final List<FieldError> errors;
    private final Map<String, Object> details;

    public ApiException(HttpStatus status, ErrorCode code, String message) {
        this(status, code, message, List.of(), null);
    }

    public ApiException(HttpStatus status, ErrorCode code, String message, List<FieldError> errors) {
        this(status, code, message, errors, null);
    }

    public ApiException(HttpStatus status, ErrorCode code, String message, List<FieldError> errors,
            Map<String, Object> details) {
        super(message);
        this.status = status;
        this.code = code;
        this.errors = List.copyOf(errors);
        // giữ thứ tự khóa và cho phép giá trị null (ví dụ removedLines[].name), nên không dùng Map.copyOf
        this.details = details == null ? null : Collections.unmodifiableMap(new LinkedHashMap<>(details));
    }

    public HttpStatus status() {
        return status;
    }

    public ErrorCode code() {
        return code;
    }

    public List<FieldError> errors() {
        return errors;
    }

    /** Dữ liệu kèm, hoặc {@code null} nếu mã lỗi này không có. */
    public Map<String, Object> details() {
        return details;
    }
}
