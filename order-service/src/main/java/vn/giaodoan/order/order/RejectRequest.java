package vn.giaodoan.order.order;

import java.util.List;

import org.springframework.http.HttpStatus;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vn.giaodoan.order.web.ApiException;
import vn.giaodoan.order.web.ErrorCode;
import vn.giaodoan.order.web.FieldError;

/**
 * Thân của {@code POST /merchant/orders/{orderId}/reject} (contracts/merchant-order-api.md mục 4): {@code reason} bắt
 * buộc, bỏ khoảng trắng hai đầu, 1–255 ký tự. Thân thiếu, không phải JSON, {@code reason} thiếu, không phải chuỗi, rỗng
 * hoặc quá dài đều là {@code 400 VALIDATION_ERROR} tại {@code reason}. Thân được đọc tay (dạng chuỗi) để lỗi thân luôn
 * được báo trước lỗi trạng thái.
 */
public record RejectRequest(String reason) {

    static final String FIELD = "reason";
    static final int MAX_LENGTH = 255;
    static final String REQUIRED_MESSAGE = "Vui lòng nhập lý do từ chối";
    static final String TOO_LONG_MESSAGE = "Lý do tối đa 255 ký tự";

    /** Đọc và kiểm thân thô; trả lý do đã bỏ khoảng trắng hai đầu. */
    static RejectRequest parse(JsonMapper jsonMapper, String rawBody) {
        JsonNode reason = null;
        if (rawBody != null && !rawBody.isBlank()) {
            try {
                JsonNode body = jsonMapper.readTree(rawBody);
                reason = body != null && body.isObject() ? body.get(FIELD) : null;
            } catch (JacksonException ex) {
                reason = null;
            }
        }
        if (reason == null || !reason.isString() || reason.asString().strip().isEmpty()) {
            throw invalid(REQUIRED_MESSAGE);
        }
        String value = reason.asString().strip();
        if (value.codePointCount(0, value.length()) > MAX_LENGTH) {
            throw invalid(TOO_LONG_MESSAGE);
        }
        return new RejectRequest(value);
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ",
                List.of(new FieldError(FIELD, message)));
    }
}
