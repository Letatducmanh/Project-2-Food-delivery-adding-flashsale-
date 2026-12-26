package vn.giaodoan.order.outbox;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;
import vn.giaodoan.order.order.CancelReason;
import vn.giaodoan.order.order.Order;
import vn.giaodoan.order.order.OrderStatus;
import vn.giaodoan.order.order.PaymentStatus;

/**
 * Ghi sự kiện của đơn vào {@code outbox_events} (contracts/outbox-events.md, research.md D94). CHỈ GHI, không phát lên
 * Kafka. Bắt buộc chạy trong giao dịch của thay đổi đơn ({@code MANDATORY}): đơn và sự kiện cùng thành công hoặc cùng
 * rollback. {@code cancelNote} không bao giờ vào sự kiện.
 */
@Component
public class OrderEventWriter {

    public static final String CREATED = "OrderCreated";
    public static final String CONFIRMED = "OrderConfirmed";
    public static final String DELIVERING = "OrderDelivering";
    public static final String COMPLETED = "OrderCompleted";
    public static final String CANCELLED = "OrderCancelled";

    private final OutboxEventRepository outbox;
    private final JsonMapper jsonMapper;

    public OrderEventWriter(OutboxEventRepository outbox, JsonMapper jsonMapper) {
        this.outbox = outbox;
        this.jsonMapper = jsonMapper;
    }

    /** {@code OrderCreated}: thêm {@code confirmDeadline}, {@code paymentDeadline}. {@code occurredAt} = lúc tạo đơn. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void writeCreated(Order order) {
        UUID eventId = UUID.randomUUID();
        Map<String, Object> payload = common(eventId, CREATED, order.getCreatedAt(), order, order.getStatus());
        payload.put("confirmDeadline", order.getConfirmDeadline());
        payload.put("paymentDeadline", order.getPaymentDeadline());
        save(eventId, order, CREATED, payload, order.getCreatedAt());
    }

    /**
     * Sự kiện của một bước đổi trạng thái (data-model.md mục 2). {@code order} là đơn đọc TRƯỚC khi đổi; {@code status}
     * là trạng thái mới.
     *
     * @param eventType     {@link #CONFIRMED}, {@link #DELIVERING}, {@link #COMPLETED} hoặc {@link #CANCELLED}
     * @param cancelReason  lý do hủy khi {@code eventType} là {@link #CANCELLED}, ngược lại {@code null}
     * @param paymentStatus trạng thái tiền SAU bước (FR-103): {@code PAID} khi hoàn tất đơn COD, ngược lại trạng thái
     *                      của đơn trước bước
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void writeTransition(String eventType, Order order, OrderStatus status, CancelReason cancelReason,
            PaymentStatus paymentStatus, Instant occurredAt) {
        UUID eventId = UUID.randomUUID();
        Map<String, Object> payload = common(eventId, eventType, occurredAt, order, status);
        if (COMPLETED.equals(eventType)) {
            payload.put("paymentStatus", paymentStatus);
        } else if (CANCELLED.equals(eventType)) {
            payload.put("cancelReason", cancelReason);
            payload.put("paymentStatus", paymentStatus);
        }
        save(eventId, order, eventType, payload, occurredAt);
    }

    private static Map<String, Object> common(UUID eventId, String eventType, Instant occurredAt, Order order,
            OrderStatus status) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventId", eventId);
        payload.put("eventType", eventType);
        payload.put("occurredAt", occurredAt);
        payload.put("orderId", order.getId());
        payload.put("orderCode", order.getOrderCode());
        payload.put("orderType", order.getOrderType());
        payload.put("customerId", order.getCustomerId());
        payload.put("restaurantId", order.getRestaurantId());
        payload.put("merchantId", order.getMerchantId());
        payload.put("paymentMethod", order.getPaymentMethod());
        payload.put("totalAmount", order.getTotalAmount());
        payload.put("status", status);
        // Chỉ đơn Flash Sale có khóa này (tính năng 015, research.md D224); đơn thường giữ đúng tập khóa của 008
        if (order.getFlashSaleReservationId() != null) {
            payload.put("reservationId", order.getFlashSaleReservationId());
        }
        return payload;
    }

    private void save(UUID eventId, Order order, String eventType, Map<String, Object> payload, Instant now) {
        outbox.save(OutboxEvent.pending(eventId, order.getId(), eventType, jsonMapper.writeValueAsString(payload),
                now));
    }
}
