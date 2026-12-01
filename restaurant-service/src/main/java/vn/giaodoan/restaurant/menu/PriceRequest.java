package vn.giaodoan.restaurant.menu;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;

import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.restaurant.InputNormalizer;
import vn.giaodoan.restaurant.restaurant.JsonValues;
import vn.giaodoan.restaurant.web.FieldError;

/**
 * Thân {@code PUT /restaurants/me/dishes/{dishId}/price} (contracts/menu-api.md mục 5): {@code version} bắt buộc là số
 * nguyên JSON; {@code price} là số nguyên JSON hoặc chuỗi chữ số, đồng, trong
 * {@code [InputNormalizer.MIN_PRICE, InputNormalizer.MAX_PRICE]}. Giữ dạng {@link JsonNode} để kiểm chặt kiểu (số thực
 * không bị làm tròn, số vượt 64 bit không bị cắt; xem {@link JsonValues}).
 */
public record PriceRequest(JsonNode version, JsonNode price) {

    /** Dữ liệu đã kiểm. */
    public record Valid(long version, long price) {
    }

    /** {@code request} là {@code null} khi thân thiếu hẳn. Sai thì {@code 400 VALIDATION_ERROR} theo trường. */
    public static Valid validate(PriceRequest request) {
        List<FieldError> errors = new ArrayList<>();

        OptionalLong version = request == null ? OptionalLong.empty() : JsonValues.integral(request.version());
        if (version.isEmpty()) {
            errors.add(new FieldError("version", "Thiếu số phiên bản hoặc không hợp lệ"));
        }

        OptionalLong price = request == null ? OptionalLong.empty() : parse(request.price());
        if (price.isEmpty()) {
            errors.add(new FieldError("price", "Giá phải là số nguyên đồng từ " + InputNormalizer.MIN_PRICE + " đến "
                    + InputNormalizer.MAX_PRICE));
        }

        DishForm.throwIfErrors(errors);
        return new Valid(version.getAsLong(), price.getAsLong());
    }

    private static OptionalLong parse(JsonNode node) {
        if (node != null && node.isString()) {
            return InputNormalizer.parsePrice(node.stringValue());
        }
        OptionalLong number = JsonValues.integral(node);
        boolean inRange = number.isPresent() && number.getAsLong() >= InputNormalizer.MIN_PRICE
                && number.getAsLong() <= InputNormalizer.MAX_PRICE;
        return inRange ? number : OptionalLong.empty();
    }
}
