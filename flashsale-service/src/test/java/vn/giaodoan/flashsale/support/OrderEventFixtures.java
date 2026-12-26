package vn.giaodoan.flashsale.support;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import tools.jackson.databind.json.JsonMapper;

/**
 * Sự kiện {@code order-events} như order-service phát (specs/015-fs-don-hoan-kho/contracts/order-events-delta.md): các
 * trường chung của 008, thêm {@code reservationId} cho đơn {@code FLASH_SALE}; đơn {@code NORMAL} không có khóa này.
 */
public final class OrderEventFixtures {

    public static final String TOPIC = "order-events";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final Map<String, Object> fields;

    private OrderEventFixtures(Map<String, Object> fields) {
        this.fields = fields;
    }

    /** Sự kiện của đơn Flash Sale. */
    public static OrderEventFixtures flashSale(String eventType, long orderId, UUID reservationId) {
        return common(eventType, orderId, "FLASH_SALE").with("reservationId", reservationId.toString());
    }

    /** Sự kiện của đơn thường: không có khóa {@code reservationId}. */
    public static OrderEventFixtures normal(String eventType, long orderId) {
        return common(eventType, orderId, "NORMAL");
    }

    private static OrderEventFixtures common(String eventType, long orderId, String orderType) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("eventId", UUID.randomUUID().toString());
        fields.put("eventType", eventType);
        fields.put("occurredAt", "2026-12-25T10:05:35Z");
        fields.put("orderId", orderId);
        fields.put("orderCode", "DH2612250007");
        fields.put("orderType", orderType);
        fields.put("customerId", 501);
        fields.put("restaurantId", 144);
        fields.put("merchantId", 77);
        fields.put("paymentMethod", "VNPAY");
        fields.put("totalAmount", 75_000);
        fields.put("status", "OrderCancelled".equals(eventType) ? "CANCELLED" : "PENDING_PAYMENT");
        if ("OrderCancelled".equals(eventType)) {
            fields.put("cancelReason", "PAYMENT_TIMEOUT");
            fields.put("paymentStatus", "UNPAID");
        }
        return new OrderEventFixtures(fields);
    }

    public OrderEventFixtures with(String field, Object value) {
        Map<String, Object> copy = new LinkedHashMap<>(fields);
        copy.put(field, value);
        return new OrderEventFixtures(copy);
    }

    public OrderEventFixtures without(String field) {
        Map<String, Object> copy = new LinkedHashMap<>(fields);
        copy.remove(field);
        return new OrderEventFixtures(copy);
    }

    public UUID eventId() {
        return UUID.fromString((String) fields.get("eventId"));
    }

    public String json() {
        return JSON.writeValueAsString(fields);
    }
}
