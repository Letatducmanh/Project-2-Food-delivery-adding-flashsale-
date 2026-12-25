package vn.giaodoan.flashsale.support;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Chèn thẳng dòng {@code outbox_events} (JDBC) cho test của bộ phát, không qua đường mua (tính năng 014, T072; sao mẫu
 * order-service). {@code created_at} tăng 1 mili giây mỗi dòng để thứ tự xác định. Nội dung {@code FlashSaleReserved} có dữ
 * liệu nhận hàng là các giá trị đánh dấu {@link #MARKS}, để test quét nhật ký.
 */
public final class OutboxFixtures {

    /** Giá trị đánh dấu: tên, điện thoại, đường, phường, tỉnh, chỉ dẫn giao. Không bao giờ được có trong nhật ký. */
    public static final String[] MARKS = {"BIMATTEN", "0987654321", "BIMATDUONG", "BIMATPHUONG", "BIMATTINH",
            "BIMATGHICHU"};

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Instant BASE = Instant.parse("2026-12-01T00:00:00Z");
    private static final AtomicLong SEQUENCE = new AtomicLong();

    private final JdbcTemplate jdbc;

    public OutboxFixtures(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Khóa mới (dạng mã giữ chỗ), không trùng giữa các test dùng chung topic. */
    public static String newKey() {
        return UUID.randomUUID().toString();
    }

    /** Dòng {@code FlashSaleReserved} {@code PENDING} của mã giữ chỗ {@code key}. */
    public UUID insertReserved(String key) {
        return insertReserved(key, 0);
    }

    /** Như trên, thêm trường đệm dài {@code paddingLength} ký tự để vượt {@code max.request.size} của test. */
    public UUID insertReserved(String key, int paddingLength) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("reservationId", key);
        payload.put("customerId", 501);
        payload.put("itemId", 31);
        payload.put("sessionId", 7);
        payload.put("dishId", 901);
        payload.put("quantity", 1);
        payload.put("recipientName", MARKS[0]);
        payload.put("recipientPhone", MARKS[1]);
        payload.put("deliveryStreet", MARKS[2]);
        payload.put("deliveryWard", MARKS[3]);
        payload.put("deliveryProvince", MARKS[4]);
        payload.put("deliveryNote", MARKS[5]);
        if (paddingLength > 0) {
            payload.put("padding", "x".repeat(paddingLength));
        }
        return insert("FlashSaleReservation", key, "FlashSaleReserved", payload);
    }

    /** Dòng {@code FlashSaleSessionStarted} như 013 đã ghi (khóa là mã phiên). */
    public UUID insertSessionStarted(String key) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", "Flash Sale trưa");
        payload.put("itemCount", 2);
        return insert("FlashSaleSession", key, "FlashSaleSessionStarted", payload);
    }

    private UUID insert(String aggregateType, String key, String eventType, Map<String, Object> fields) {
        UUID id = UUID.randomUUID();
        Instant createdAt = BASE.plusMillis(SEQUENCE.incrementAndGet());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventId", id.toString());
        payload.put("eventType", eventType);
        payload.put("occurredAt", createdAt.toString());
        payload.putAll(fields);
        jdbc.update("""
                INSERT INTO outbox_events (id, aggregate_type, aggregate_id, event_type, topic, payload, status,
                    retry_count, created_at)
                VALUES (?, ?, ?, ?, 'flashsale-events', ?::jsonb, 'PENDING', 0, ?)
                """, id, aggregateType, key, eventType, JSON.writeValueAsString(payload), Timestamp.from(createdAt));
        return id;
    }

    public Map<String, Object> row(UUID id) {
        return jdbc.queryForMap("SELECT status, sent_at, retry_count, last_error FROM outbox_events WHERE id = ?", id);
    }

    public String status(UUID id) {
        return (String) row(id).get("status");
    }

    public int retryCount(UUID id) {
        return ((Number) row(id).get("retry_count")).intValue();
    }

    /** Số dòng chưa {@code SENT}. */
    public int unsent() {
        return jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE status <> 'SENT'", Integer.class);
    }
}
