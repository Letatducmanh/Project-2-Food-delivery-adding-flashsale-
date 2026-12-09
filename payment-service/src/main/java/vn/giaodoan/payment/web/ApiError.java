package vn.giaodoan.payment.web;

import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Thân lỗi chung (contracts/payment-api.md mục 1, cùng phong bì với order-service 008): {@code code}, {@code message},
 * {@code timestamp}, {@code traceId}, và {@code details} chỉ ở các mã có dữ liệu kèm.
 */
public record ApiError(
        String code,
        String message,
        String timestamp,
        String traceId,
        @JsonInclude(JsonInclude.Include.NON_NULL) Map<String, Object> details) {
}
