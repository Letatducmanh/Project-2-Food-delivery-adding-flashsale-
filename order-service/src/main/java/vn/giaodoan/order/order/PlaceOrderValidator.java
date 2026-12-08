package vn.giaodoan.order.order;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.JsonNodeType;
import vn.giaodoan.order.web.ApiException;
import vn.giaodoan.order.web.ErrorCode;
import vn.giaodoan.order.web.FieldError;

/**
 * Đọc và kiểm thân {@code POST /orders} (FR-020, contracts/order-api.md mục 1, research.md D88 bước 4): gom MỌI lỗi
 * trường vào một {@code 400 VALIDATION_ERROR}. Thân đọc ở đây (không qua {@code @RequestBody}) để bước kiểm khóa và tìm
 * đơn sẵn có (D88 bước 2, 3) chạy trước, kể cả khi thân hỏng. {@code VNPAY} hợp lệ ở bước này; bước 5 mới từ chối.
 * Độ dài tính theo code point (như {@code VARCHAR} của PostgreSQL).
 */
@Component
public class PlaceOrderValidator {

    /** Quy tắc của {@code InputNormalizer.phone} (tính năng 004): bỏ khoảng trắng và dấu chấm, rồi {@code 0} + 9 số. */
    private static final Pattern PHONE = Pattern.compile("0[0-9]{9}");

    private final JsonMapper jsonMapper;

    PlaceOrderValidator(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    public PlaceOrderRequest validate(String rawBody) {
        JsonNode body = parse(rawBody);
        List<FieldError> errors = new ArrayList<>();

        PaymentMethod paymentMethod = paymentMethod(body.get("paymentMethod"), errors);
        Long expectedTotal = expectedTotal(body.get("expectedTotal"), errors);
        String recipientName = text(body.get("recipientName"), "recipientName", 100, true,
                "Tên người nhận phải từ 1 đến 100 ký tự", errors);
        String recipientPhone = phone(body.get("recipientPhone"), errors);
        String street = text(body.get("deliveryStreet"), "deliveryStreet", 255, true,
                "Địa chỉ (số nhà, đường) phải từ 1 đến 255 ký tự", errors);
        String ward = text(body.get("deliveryWard"), "deliveryWard", 100, true,
                "Phường/xã phải từ 1 đến 100 ký tự", errors);
        String province = text(body.get("deliveryProvince"), "deliveryProvince", 100, true,
                "Tỉnh/thành phố phải từ 1 đến 100 ký tự", errors);
        String note = text(body.get("deliveryNote"), "deliveryNote", 255, false,
                "Chỉ dẫn giao hàng tối đa 255 ký tự", errors);

        if (!errors.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ", errors);
        }
        return new PlaceOrderRequest(paymentMethod, expectedTotal, recipientName, recipientPhone, street, ward,
                province, note);
    }

    private JsonNode parse(String rawBody) {
        JsonNode body = null;
        if (rawBody != null && !rawBody.isBlank()) {
            try {
                body = jsonMapper.readTree(rawBody);
            } catch (JacksonException ex) {
                body = null;
            }
        }
        if (body == null || !body.isObject()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu yêu cầu không hợp lệ");
        }
        return body;
    }

    private static boolean absent(JsonNode node) {
        return node == null || node.isNull();
    }

    private static PaymentMethod paymentMethod(JsonNode node, List<FieldError> errors) {
        if (!absent(node) && node.getNodeType() == JsonNodeType.STRING) {
            for (PaymentMethod method : PaymentMethod.values()) {
                if (method.name().equals(node.asString())) {
                    return method;
                }
            }
        }
        errors.add(new FieldError("paymentMethod", "Phương thức thanh toán không hợp lệ"));
        return null;
    }

    private static Long expectedTotal(JsonNode node, List<FieldError> errors) {
        if (absent(node) || !node.isIntegralNumber() || !node.canConvertToLong() || node.longValue() < 0) {
            errors.add(new FieldError("expectedTotal", "Tổng tiền không hợp lệ"));
            return null;
        }
        return node.longValue();
    }

    /** Chuỗi đã bỏ khoảng trắng hai đầu; rỗng thành {@code null} (lỗi nếu bắt buộc). */
    private static String text(JsonNode node, String field, int max, boolean required, String message,
            List<FieldError> errors) {
        if (!absent(node) && node.getNodeType() != JsonNodeType.STRING) {
            errors.add(new FieldError(field, message));
            return null;
        }
        String value = absent(node) ? "" : node.asString().strip();
        if (value.isEmpty()) {
            if (required) {
                errors.add(new FieldError(field, message));
            }
            return null;
        }
        if (value.codePointCount(0, value.length()) > max) {
            errors.add(new FieldError(field, message));
            return null;
        }
        return value;
    }

    private static String phone(JsonNode node, List<FieldError> errors) {
        String value = absent(node) || node.getNodeType() != JsonNodeType.STRING ? ""
                : node.asString().replaceAll("[\\s.]", "");
        if (!PHONE.matcher(value).matches()) {
            errors.add(new FieldError("recipientPhone", "Số điện thoại không hợp lệ"));
            return null;
        }
        return value;
    }
}
