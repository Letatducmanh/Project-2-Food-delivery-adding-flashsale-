package vn.giaodoan.restaurant.web;

import java.util.List;

import org.springframework.http.HttpStatus;

/** Lỗi nghiệp vụ có chủ đích: mã HTTP, mã lỗi, thông báo cho người dùng và (tùy chọn) lỗi theo trường. */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final ErrorCode code;
    private final List<FieldError> errors;

    public ApiException(HttpStatus status, ErrorCode code, String message) {
        this(status, code, message, List.of());
    }

    public ApiException(HttpStatus status, ErrorCode code, String message, List<FieldError> errors) {
        super(message);
        this.status = status;
        this.code = code;
        this.errors = List.copyOf(errors);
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
}
