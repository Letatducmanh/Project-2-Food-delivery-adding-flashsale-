package vn.giaodoan.flashsale.web;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Thân lỗi chung (contracts/common.md mục 2, research.md D91): bốn trường như Gateway và restaurant-service
 * ({@code code}, {@code message}, {@code timestamp}, {@code traceId}), {@code errors} chỉ khi có lỗi theo trường,
 * {@code details} chỉ ở các mã có dữ liệu kèm (bảng mục 3 của hợp đồng).
 */
public record ApiError(
        String code,
        String message,
        String timestamp,
        String traceId,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) List<FieldError> errors,
        @JsonInclude(JsonInclude.Include.NON_NULL) Map<String, Object> details) {
}
