package vn.giaodoan.order.flashsale;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.UUID;

import tools.jackson.databind.JsonNode;

import vn.giaodoan.event.consumer.EventEnvelope;
import vn.giaodoan.event.consumer.InvalidEventException;

/**
 * {@code FlashSaleReserved} phần order-service cần (tính năng 015; contracts/flashsale-events-consumer.md mục 3, hợp đồng
 * gốc của 014). Thiếu, sai kiểu, sai miền giá trị hoặc dài hơn cột tương ứng là thông điệp hỏng; thông báo lỗi chỉ nêu TÊN
 * trường, không nêu giá trị (FR-403). {@link #toString} không in người nhận và địa chỉ.
 */
public record FlashSaleReservedEvent(UUID eventId, UUID reservationId, long customerId, long dishId, long restaurantId,
        long merchantId, int quantity, long salePrice, long originalPrice, Instant expiresAt, String dishName,
        String dishImageUrl, String restaurantName, String recipientName, String recipientPhone, String deliveryStreet,
        String deliveryWard, String deliveryProvince, String deliveryNote) {

    public static final String EVENT_TYPE = "FlashSaleReserved";

    private static final int MAX_QUANTITY = 99;

    public static FlashSaleReservedEvent from(EventEnvelope envelope) {
        JsonNode payload = envelope.payload();
        long salePrice = positive(payload, "salePrice");
        long originalPrice = positive(payload, "originalPrice");
        if (originalPrice < salePrice) {
            throw invalid("originalPrice");
        }
        long quantity = positive(payload, "quantity");
        if (quantity > MAX_QUANTITY) {
            throw invalid("quantity");
        }
        return new FlashSaleReservedEvent(envelope.eventId(), uuid(payload, "reservationId"),
                positive(payload, "customerId"), positive(payload, "dishId"), positive(payload, "restaurantId"),
                positive(payload, "merchantId"), (int) quantity, salePrice, originalPrice,
                instant(payload, "expiresAt"), text(payload, "dishName", 150),
                optionalText(payload, "dishImageUrl", 500), text(payload, "restaurantName", 150),
                text(payload, "recipientName", 100), text(payload, "recipientPhone", 15),
                text(payload, "deliveryStreet", 255), text(payload, "deliveryWard", 100),
                text(payload, "deliveryProvince", 100), optionalText(payload, "deliveryNote", 255));
    }

    /** Hết hạn giữ chỗ: {@code expiresAt <= now} (FR-103). Hàm duy nhất quyết định việc này. */
    public boolean expiredAt(Instant now) {
        return !now.isBefore(expiresAt);
    }

    @Override
    public String toString() {
        return "FlashSaleReserved[eventId=" + eventId + ", reservationId=" + reservationId + ", expiresAt="
                + expiresAt + "]";
    }

    private static InvalidEventException invalid(String field) {
        return new InvalidEventException("Trường thiếu hoặc không hợp lệ: " + field);
    }

    private static long positive(JsonNode payload, String field) {
        JsonNode node = payload.get(field);
        if (node == null || !node.isIntegralNumber() || !node.canConvertToLong() || node.asLong() <= 0) {
            throw invalid(field);
        }
        return node.asLong();
    }

    private static String text(JsonNode payload, String field, int maxLength) {
        String value = optionalText(payload, field, maxLength);
        if (value == null || value.isBlank()) {
            throw invalid(field);
        }
        return value;
    }

    private static String optionalText(JsonNode payload, String field, int maxLength) {
        JsonNode node = payload.get(field);
        if (node == null || node.isNull()) {
            return null;
        }
        // VARCHAR(n) của PostgreSQL đếm ký tự (code point), không đếm char của Java
        if (!node.isString() || node.asString().codePointCount(0, node.asString().length()) > maxLength) {
            throw invalid(field);
        }
        return node.asString();
    }

    private static UUID uuid(JsonNode payload, String field) {
        String value = text(payload, field, 36);
        try {
            UUID id = UUID.fromString(value);
            // fromString nhận cả dạng rút gọn như "1-1-1-1-1"; chỉ nhận dạng chuẩn
            if (id.toString().equalsIgnoreCase(value)) {
                return id;
            }
        } catch (IllegalArgumentException e) {
            // thông báo của JDK chứa giá trị: không giữ
        }
        throw invalid(field);
    }

    private static Instant instant(JsonNode payload, String field) {
        String value = text(payload, field, 40);
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException e) {
            throw invalid(field);
        }
    }
}
