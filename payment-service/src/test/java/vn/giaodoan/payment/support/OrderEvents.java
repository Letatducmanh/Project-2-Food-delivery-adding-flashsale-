package vn.giaodoan.payment.support;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Dựng thông điệp {@code order-events} theo hợp đồng 008 ({@code specs/008-order-service/contracts/outbox-events.md}) cho
 * test của payment-service. Mặc định là đơn COD hợp lệ; test đổi hoặc bỏ từng trường để tạo ca sai.
 */
public final class OrderEvents {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    /** Mã đơn không trùng giữa các test trong cùng JVM (bản ghi của test trước không lẫn vào test sau). */
    private static final AtomicLong ORDER_IDS = new AtomicLong(700_000L + (System.nanoTime() % 10_000L) * 10);

    public static final Instant OCCURRED_AT = Instant.parse("2026-12-09T03:15:30Z");
    public static final long CUSTOMER_ID = 501;
    public static final long TOTAL_AMOUNT = 105_000;

    private OrderEvents() {
    }

    public static long newOrderId() {
        return ORDER_IDS.incrementAndGet();
    }

    public static String orderCode(long orderId) {
        return "DH261209" + String.format("%04d", orderId % 10_000);
    }

    public static Builder event(String eventType, long orderId) {
        return new Builder(eventType, orderId);
    }

    public static final class Builder {

        private final ObjectNode node = JSON.createObjectNode();
        private final UUID eventId = UUID.randomUUID();

        private Builder(String eventType, long orderId) {
            node.put("eventId", eventId.toString());
            node.put("eventType", eventType);
            node.put("occurredAt", OCCURRED_AT.toString());
            node.put("orderId", orderId);
            node.put("orderCode", orderCode(orderId));
            node.put("orderType", "NORMAL");
            node.put("customerId", CUSTOMER_ID);
            node.put("restaurantId", 144);
            node.put("merchantId", 77);
            node.put("paymentMethod", "COD");
            node.put("totalAmount", TOTAL_AMOUNT);
            node.put("status", statusOf(eventType));
            switch (eventType) {
                case "OrderCreated" -> {
                    node.put("confirmDeadline", OCCURRED_AT.plusSeconds(300).toString());
                    node.putNull("paymentDeadline");
                }
                case "OrderCompleted" -> node.put("paymentStatus", "UNPAID");
                case "OrderCancelled" -> {
                    node.put("cancelReason", "CUSTOMER_CANCELLED");
                    node.put("paymentStatus", "UNPAID");
                }
                default -> {
                }
            }
        }

        private static String statusOf(String eventType) {
            return switch (eventType) {
                case "OrderCreated" -> "PENDING_CONFIRMATION";
                case "OrderConfirmed" -> "CONFIRMED";
                case "OrderDelivering" -> "DELIVERING";
                case "OrderCompleted" -> "COMPLETED";
                case "OrderCancelled" -> "CANCELLED";
                default -> "UNKNOWN";
            };
        }

        public UUID eventId() {
            return eventId;
        }

        public Builder vnpay() {
            return set("paymentMethod", "VNPAY");
        }

        public Builder occurredAt(Instant occurredAt) {
            return set("occurredAt", occurredAt.toString());
        }

        public Builder set(String field, String value) {
            node.put(field, value);
            return this;
        }

        public Builder set(String field, long value) {
            node.put(field, value);
            return this;
        }

        public Builder remove(String field) {
            node.remove(field);
            return this;
        }

        public String json() {
            return JSON.writeValueAsString(node);
        }
    }
}
