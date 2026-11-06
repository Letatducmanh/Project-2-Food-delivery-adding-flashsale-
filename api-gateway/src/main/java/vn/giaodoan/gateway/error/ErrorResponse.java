package vn.giaodoan.gateway.error;

import java.time.Instant;

/**
 * Thân lỗi chuẩn của cổng: đúng bốn trường (FR-012, data-model.md mục 4).
 *
 * @param code      mã lỗi ổn định, ví dụ {@code UNAUTHENTICATED}
 * @param message   thông điệp tiếng Việt, không lộ chi tiết nội bộ
 * @param timestamp thời điểm cổng sinh lỗi, ISO-8601 UTC
 * @param traceId   bằng header {@code X-Correlation-Id} của phản hồi
 */
public record ErrorResponse(String code, String message, String timestamp, String traceId) {

    public static ErrorResponse of(ErrorCode errorCode, String traceId) {
        return new ErrorResponse(errorCode.name(), errorCode.message(), Instant.now().toString(), traceId);
    }
}
