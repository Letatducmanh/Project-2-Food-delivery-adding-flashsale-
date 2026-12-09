package vn.giaodoan.order.support;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Chèn thẳng dòng {@code outbox_events} (JDBC) cho test của bộ phát, không qua nghiệp vụ đơn. Mỗi dòng có {@code created_at}
 * tăng dần (1 mili giây mỗi dòng) để thứ tự trong đơn xác định (research.md D132). Nội dung theo các trường chung của hợp
 * đồng 008 ({@code eventId} = mã dòng). Mã đơn (khóa thông điệp) lấy từ {@link #newOrderId()}: dải số lớn, không trùng đơn
 * thật và không trùng giữa các lớp test dùng chung một topic.
 */
public final class OutboxFixtures {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Instant BASE = Instant.parse("2026-12-01T00:00:00Z");
    private static final AtomicLong SEQUENCE = new AtomicLong();
    private static final AtomicLong ORDER_IDS = new AtomicLong(900_000_000L + (System.nanoTime() % 1_000_000L) * 100);

    private final JdbcTemplate jdbc;

    public OutboxFixtures(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Mã đơn mới cho khóa thông điệp, không trùng trong JVM test. */
    public static String newOrderId() {
        return Long.toString(ORDER_IDS.incrementAndGet());
    }

    /** Dòng {@code PENDING} với nội dung bình thường (khoảng 300 byte). */
    public UUID insert(String orderId, String eventType) {
        return insert(orderId, eventType, 0);
    }

    /**
     * Dòng {@code PENDING} có thêm trường đệm {@code padding} dài {@code paddingLength} ký tự, để thông điệp lớn hơn
     * {@code max.request.size} của test (research.md D143).
     */
    public UUID insert(String orderId, String eventType, int paddingLength) {
        UUID id = UUID.randomUUID();
        Instant createdAt = BASE.plusMillis(SEQUENCE.incrementAndGet());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventId", id.toString());
        payload.put("eventType", eventType);
        payload.put("occurredAt", createdAt.toString());
        payload.put("orderId", Long.parseLong(orderId));
        payload.put("orderCode", "DH2612010001");
        payload.put("orderType", "NORMAL");
        payload.put("customerId", 501);
        payload.put("restaurantId", 144);
        payload.put("merchantId", 77);
        payload.put("paymentMethod", "COD");
        payload.put("totalAmount", 105_000);
        payload.put("status", "PENDING_CONFIRMATION");
        if (paddingLength > 0) {
            payload.put("padding", "x".repeat(paddingLength));
        }
        jdbc.update("""
                INSERT INTO outbox_events (id, aggregate_type, aggregate_id, event_type, topic, payload, status,
                    retry_count, created_at)
                VALUES (?, 'Order', ?, ?, 'order-events', ?::jsonb, 'PENDING', 0, ?)
                """, id, orderId, eventType, JSON.writeValueAsString(payload), Timestamp.from(createdAt));
        return id;
    }

    /** Một cột của một dòng. */
    public Object column(UUID id, String column) {
        return jdbc.queryForObject("SELECT " + column + " FROM outbox_events WHERE id = ?", Object.class, id);
    }

    public String status(UUID id) {
        return (String) column(id, "status");
    }

    public int retryCount(UUID id) {
        return ((Number) column(id, "retry_count")).intValue();
    }
}
