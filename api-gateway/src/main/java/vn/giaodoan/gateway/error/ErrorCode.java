package vn.giaodoan.gateway.error;

import org.springframework.http.HttpStatus;

/**
 * Mã lỗi ổn định cho frontend (contracts/gateway-http.md mục 4).
 * Thông điệp bằng tiếng Việt và không lộ chi tiết nội bộ.
 */
public enum ErrorCode {

    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "Chưa đăng nhập hoặc phiên đã hết hạn"),
    FORBIDDEN(HttpStatus.FORBIDDEN, "Không đủ quyền truy cập"),
    NOT_FOUND(HttpStatus.NOT_FOUND, "Không tìm thấy tài nguyên"),
    PAYLOAD_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE, "Nội dung yêu cầu vượt quá giới hạn cho phép"),
    TOO_MANY_REQUESTS(HttpStatus.TOO_MANY_REQUESTS, "Quá nhiều yêu cầu, vui lòng thử lại sau"),
    BAD_GATEWAY(HttpStatus.BAD_GATEWAY, "Dịch vụ phía sau trả phản hồi không hợp lệ"),
    SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Dịch vụ tạm thời không khả dụng"),
    GATEWAY_TIMEOUT(HttpStatus.GATEWAY_TIMEOUT, "Dịch vụ phía sau không phản hồi kịp thời"),
    /** Mã dự phòng cho lỗi 4xx khác do cổng sinh ra (ví dụ yêu cầu sai cú pháp). */
    BAD_REQUEST(HttpStatus.BAD_REQUEST, "Yêu cầu không hợp lệ"),
    /** Mã dự phòng cho lỗi không lường trước của cổng. */
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Lỗi hệ thống, vui lòng thử lại sau");

    private final HttpStatus status;
    private final String message;

    ErrorCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }

    public HttpStatus status() {
        return status;
    }

    public String message() {
        return message;
    }
}
