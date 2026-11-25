package vn.giaodoan.restaurant.web;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Thân lỗi chung: cùng bốn trường với Gateway ({@code code}, {@code message}, {@code timestamp}, {@code traceId}),
 * thêm {@code errors} chỉ khi có lỗi theo trường (contracts/restaurant-api.md mục 17).
 */
public record ApiError(
        String code,
        String message,
        String timestamp,
        String traceId,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) List<FieldError> errors) {
}
