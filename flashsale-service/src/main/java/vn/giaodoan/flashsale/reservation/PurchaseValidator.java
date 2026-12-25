package vn.giaodoan.flashsale.reservation;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.JsonNodeType;
import vn.giaodoan.flashsale.web.ApiException;
import vn.giaodoan.flashsale.web.ErrorCode;
import vn.giaodoan.flashsale.web.FieldError;

/**
 * Đọc và kiểm thân {@code POST /reservations} (tính năng 014; FR-103; contracts/purchase-api.md mục 2): gom MỌI lỗi trường
 * vào một {@code 400 VALIDATION_ERROR}; thông báo không lặp lại giá trị người gọi gửi. Quy tắc giao hàng sao từ
 * {@code PlaceOrderValidator} của order-service (008); độ dài tính theo code point như {@code VARCHAR} của PostgreSQL. Thân
 * đọc ở đây (không qua record của {@code @RequestBody}) để mọi lỗi nằm trong một phản hồi.
 */
@Component
public class PurchaseValidator {

    private static final int MAX_QUANTITY = 99;

    /** Bỏ khoảng trắng và dấu chấm, rồi {@code 0} và 9 chữ số (008). */
    private static final Pattern PHONE = Pattern.compile("0[0-9]{9}");
    private static final Pattern PHONE_SEPARATORS = Pattern.compile("[\\s.]");

    private final JsonMapper jsonMapper;

    PurchaseValidator(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    public PurchaseRequest validate(String rawBody) {
        JsonNode body = parse(rawBody);
        List<FieldError> errors = new ArrayList<>();

        long itemId = positiveInteger(body.get("itemId"), Long.MAX_VALUE, "itemId", "Mã suất bán không hợp lệ", errors);
        long quantity = positiveInteger(body.get("quantity"), MAX_QUANTITY, "quantity", "Số lượng phải từ 1 đến 99",
                errors);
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
        return new PurchaseRequest(itemId, (int) quantity, recipientName, recipientPhone, street, ward, province, note);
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

    /** Số nguyên từ 1 đến {@code max}; sai thì ghi lỗi và trả 0. */
    private static long positiveInteger(JsonNode node, long max, String field, String message,
            List<FieldError> errors) {
        if (absent(node) || !node.isIntegralNumber() || !node.canConvertToLong() || node.longValue() < 1
                || node.longValue() > max) {
            errors.add(new FieldError(field, message));
            return 0;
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
                : PHONE_SEPARATORS.matcher(node.asString()).replaceAll("");
        if (!PHONE.matcher(value).matches()) {
            errors.add(new FieldError("recipientPhone", "Số điện thoại không hợp lệ"));
            return null;
        }
        return value;
    }
}
