package vn.giaodoan.order.cart;

import java.util.ArrayList;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeType;
import vn.giaodoan.order.security.CurrentUser;
import vn.giaodoan.order.web.ApiException;
import vn.giaodoan.order.web.ErrorCode;
import vn.giaodoan.order.web.FieldError;

/**
 * Năm đường giỏ hàng của khách (contracts/cart-api.md); vai trò {@code CUSTOMER} do {@code RoleInterceptor} kiểm. Thân
 * yêu cầu đọc dạng cây JSON để gom mọi lỗi trường (kể cả sai kiểu) vào một {@code 400}.
 */
@RestController
@RequestMapping("/cart")
public class CartController {

    private final CartService carts;

    CartController(CartService carts) {
        this.carts = carts;
    }

    @GetMapping
    public CartView view(CurrentUser user) {
        return carts.view(user.userId());
    }

    @PostMapping("/items")
    public CartView add(CurrentUser user, @RequestBody JsonNode body) {
        List<FieldError> errors = new ArrayList<>();
        requireObject(body);
        Long dishId = positiveLong(body.get("dishId"), "dishId", "Mã món không hợp lệ", errors);
        Integer quantity = quantity(body.get("quantity"), true, errors);
        String note = note(body.get("note"), errors);
        Boolean replaceCart = optionalBoolean(body.get("replaceCart"), "replaceCart", errors);
        throwIfAny(errors);
        return carts.add(user.userId(), dishId, quantity, note, Boolean.TRUE.equals(replaceCart));
    }

    @PatchMapping("/items/{lineId}")
    public CartView update(CurrentUser user, @PathVariable String lineId, @RequestBody JsonNode body) {
        List<FieldError> errors = new ArrayList<>();
        requireObject(body);
        boolean hasQuantity = body.has("quantity");
        boolean hasNote = body.has("note");
        if (!hasQuantity && !hasNote) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR,
                    "Cần đổi số lượng hoặc ghi chú");
        }
        Integer quantity = hasQuantity ? quantity(body.get("quantity"), true, errors) : null;
        String note = hasNote ? note(body.get("note"), errors) : null;
        throwIfAny(errors);
        return carts.update(user.userId(), lineId, quantity, hasNote, note);
    }

    @DeleteMapping("/items/{lineId}")
    public CartView removeLine(CurrentUser user, @PathVariable String lineId) {
        return carts.removeLine(user.userId(), lineId);
    }

    @DeleteMapping
    public ResponseEntity<Void> clear(CurrentUser user) {
        carts.clear(user.userId());
        return ResponseEntity.noContent().build();
    }

    // ---------------------------------------------------------------- đọc trường

    private static void requireObject(JsonNode body) {
        if (body == null || !body.isObject()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu yêu cầu không hợp lệ");
        }
    }

    private static void throwIfAny(List<FieldError> errors) {
        if (!errors.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ", errors);
        }
    }

    private static boolean absent(JsonNode node) {
        return node == null || node.isNull();
    }

    private static Long positiveLong(JsonNode node, String field, String message, List<FieldError> errors) {
        if (absent(node) || !node.isIntegralNumber() || !node.canConvertToLong() || node.longValue() <= 0) {
            errors.add(new FieldError(field, message));
            return null;
        }
        return node.longValue();
    }

    private static Integer quantity(JsonNode node, boolean required, List<FieldError> errors) {
        if (absent(node) && !required) {
            return null;
        }
        if (absent(node) || !node.isIntegralNumber() || !node.canConvertToInt() || node.intValue() < 1
                || node.intValue() > CartStore.MAX_QUANTITY) {
            errors.add(new FieldError("quantity", "Số lượng phải từ 1 đến " + CartStore.MAX_QUANTITY));
            return null;
        }
        return node.intValue();
    }

    /** Ghi chú: thiếu, {@code null} hoặc rỗng sau chuẩn hóa = không ghi chú. */
    private static String note(JsonNode node, List<FieldError> errors) {
        if (absent(node)) {
            return null;
        }
        if (node.getNodeType() != JsonNodeType.STRING) {
            errors.add(new FieldError("note", "Ghi chú không hợp lệ"));
            return null;
        }
        try {
            return NoteNormalizer.normalize(node.asString());
        } catch (IllegalArgumentException ex) {
            errors.add(new FieldError("note", ex.getMessage()));
            return null;
        }
    }

    private static Boolean optionalBoolean(JsonNode node, String field, List<FieldError> errors) {
        if (absent(node)) {
            return null;
        }
        if (!node.isBoolean()) {
            errors.add(new FieldError(field, "Giá trị phải là true hoặc false"));
            return null;
        }
        return node.booleanValue();
    }
}
