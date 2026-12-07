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
 * Thân TÙY CHỌN của {@code POST /orders/{orderId}/cancel} (contracts/order-api.md mục 4): không gửi thân, thân
 * {@code {}}, {@code reason} {@code null} hoặc rỗng sau khi bỏ khoảng trắng hai đầu đều cho {@code reason = null}.
 * {@code reason} dài hơn 255 ký tự, không phải chuỗi, hoặc thân không phải đối tượng JSON → {@code 400 VALIDATION_ERROR}
 * tại {@code reason}. Thân được đọc tay để lỗi thân luôn được báo trước lỗi trạng thái.
 */
public record CancelRequest(String reason) {

    static final String FIELD = "reason";
    static final int MAX_LENGTH = 255;
    static final String INVALID_MESSAGE = "Lý do hủy không hợp lệ";
    static final String TOO_LONG_MESSAGE = "Lý do tối đa 255 ký tự";

    /** Đọc và kiểm thân thô; trả lý do đã bỏ khoảng trắng hai đầu, hoặc {@code null}. */
    static CancelRequest parse(JsonMapper jsonMapper, String rawBody) {
        if (rawBody == null || rawBody.isBlank()) {
            return new CancelRequest(null);
        }
        JsonNode body;
        try {
            body = jsonMapper.readTree(rawBody);
        } catch (JacksonException ex) {
            throw invalid(INVALID_MESSAGE);
        }
        if (body == null || !body.isObject()) {
            throw invalid(INVALID_MESSAGE);
        }
        JsonNode reason = body.get(FIELD);
        if (reason == null || reason.isNull()) {
            return new CancelRequest(null);
        }
        if (!reason.isString()) {
            throw invalid(INVALID_MESSAGE);
        }
        String value = reason.asString().strip();
        if (value.codePointCount(0, value.length()) > MAX_LENGTH) {
            throw invalid(TOO_LONG_MESSAGE);
        }
        return new CancelRequest(value.isEmpty() ? null : value);
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ",
                List.of(new FieldError(FIELD, message)));
    }
}
