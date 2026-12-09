package vn.giaodoan.payment.outbox;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Ghi sự kiện {@code payment-events} vào {@code outbox_events} (contracts/payment-events.md, research.md D154). CHỈ GHI, không
 * phát lên Kafka (bộ phát {@link OutboxRelay} làm việc đó). Bắt buộc chạy trong giao dịch của thay đổi thanh toán
 * ({@code MANDATORY}): thay đổi và sự kiện cùng thành công hoặc cùng rollback (FR-142); gọi ngoài giao dịch thì ném
 * {@code IllegalTransactionStateException}.
 *
 * <p>Dòng ghi: {@code id} = {@code eventId}, {@code aggregate_type = 'Payment'}, {@code aggregate_id} = mã đơn dạng chuỗi
 * (khóa thông điệp Kafka), {@code topic = 'payment-events'}, {@code created_at} = lúc xảy ra sự kiện (xác định thứ tự trong
 * đơn). Chỉ ba loại sự kiện của hợp đồng; các trường nhạy cảm của VNPay không bao giờ vào sự kiện.
 */
@Component
public class PaymentEventWriter {

    public static final String COMPLETED = "PaymentCompleted";
    public static final String FAILED = "PaymentFailed";
    public static final String REFUNDED = "PaymentRefunded";
    public static final String TOPIC = "payment-events";
    public static final String AGGREGATE_TYPE = "Payment";
    public static final String PAYMENT_METHOD = "VNPAY";

    private static final String INSERT = """
            INSERT INTO outbox_events (id, aggregate_type, aggregate_id, event_type, topic, payload, status, created_at)
            VALUES (?, ?, ?, ?, ?, ?::jsonb, 'PENDING', ?)""";

    /** Các trường chung của mọi sự kiện, lấy từ {@code payments}. */
    public record Subject(long orderId, String orderCode, long customerId, long amount) {
    }

    private final JdbcTemplate jdbc;
    private final JsonMapper jsonMapper;

    public PaymentEventWriter(JdbcTemplate jdbc, JsonMapper jsonMapper) {
        this.jdbc = jdbc;
        this.jsonMapper = jsonMapper;
    }

    /** {@code PaymentCompleted}: thêm {@code paidAt} (lúc khách trả do VNPay báo, hoặc giờ nhận IPN). */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID writeCompleted(Subject subject, Instant paidAt, Instant occurredAt) {
        UUID eventId = UUID.randomUUID();
        Map<String, Object> payload = common(eventId, COMPLETED, occurredAt, subject);
        payload.put("paidAt", paidAt);
        save(eventId, subject, COMPLETED, payload, occurredAt);
        return eventId;
    }

    /** {@code PaymentFailed}: thêm {@code vnpResponseCode} ({@code vnp_ResponseCode} của IPN). */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID writeFailed(Subject subject, String vnpResponseCode, Instant occurredAt) {
        UUID eventId = UUID.randomUUID();
        Map<String, Object> payload = common(eventId, FAILED, occurredAt, subject);
        payload.put("vnpResponseCode", vnpResponseCode);
        save(eventId, subject, FAILED, payload, occurredAt);
        return eventId;
    }

    /** {@code PaymentRefunded}: thêm {@code refundId}, {@code refundReason}, {@code refundedAt}. */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID writeRefunded(Subject subject, long refundId, String refundReason, Instant refundedAt,
            Instant occurredAt) {
        UUID eventId = UUID.randomUUID();
        Map<String, Object> payload = common(eventId, REFUNDED, occurredAt, subject);
        payload.put("refundId", refundId);
        payload.put("refundReason", refundReason);
        payload.put("refundedAt", refundedAt);
        save(eventId, subject, REFUNDED, payload, occurredAt);
        return eventId;
    }

    private static Map<String, Object> common(UUID eventId, String eventType, Instant occurredAt, Subject subject) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventId", eventId);
        payload.put("eventType", eventType);
        payload.put("occurredAt", occurredAt);
        payload.put("orderId", subject.orderId());
        payload.put("orderCode", subject.orderCode());
        payload.put("customerId", subject.customerId());
        payload.put("amount", subject.amount());
        payload.put("paymentMethod", PAYMENT_METHOD);
        return payload;
    }

    private void save(UUID eventId, Subject subject, String eventType, Map<String, Object> payload, Instant occurredAt) {
        jdbc.update(INSERT, eventId, AGGREGATE_TYPE, Long.toString(subject.orderId()), eventType, TOPIC,
                jsonMapper.writeValueAsString(payload), Timestamp.from(occurredAt));
    }
}
