package vn.giaodoan.flashsale.support;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Dữ liệu mẫu cho test tích hợp, ghi thẳng bằng JDBC (không đi qua API): phiên ở mọi trạng thái, đăng ký ở mọi trạng thái,
 * và đọc dòng outbox. Mọi thời gian là {@link Instant} UTC.
 */
public final class FlashSaleFixtures {

    private final JdbcTemplate jdbc;

    public FlashSaleFixtures(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Tạo phiên; {@code status} là một trong SCHEDULED, ACTIVE, ENDED, CANCELLED (CANCELLED tự gắn lý do). Trả mã phiên. */
    public long insertSession(String name, Instant startAt, Instant endAt, String status) {
        String cancelReason = "CANCELLED".equals(status) ? "Hủy trong test" : null;
        return jdbc.queryForObject("""
                INSERT INTO flash_sale_sessions (name, start_at, end_at, status, cancel_reason, created_by)
                VALUES (?, ?, ?, ?, ?, 1) RETURNING id""", Long.class, name, java.sql.Timestamp.from(startAt),
                java.sql.Timestamp.from(endAt), status, cancelReason);
    }

    /**
     * Tạo đăng ký ở trạng thái {@code status} (PENDING, APPROVED, REJECTED, REMOVED; REJECTED và REMOVED tự gắn lý do).
     * Giá gốc 50000, giá sale 30000, hạn mức 1. Trả mã đăng ký.
     */
    public long insertItem(long sessionId, long dishId, long restaurantId, long merchantId, int totalQuantity,
            String status) {
        String reviewNote = "REJECTED".equals(status) || "REMOVED".equals(status) ? "Lý do trong test" : null;
        return jdbc.queryForObject("""
                INSERT INTO flash_sale_items (session_id, restaurant_id, restaurant_name, merchant_id, dish_id, dish_name,
                    original_price, sale_price, total_quantity, max_per_customer, status, review_note)
                VALUES (?, ?, ?, ?, ?, ?, 50000, 30000, ?, 1, ?, ?) RETURNING id""", Long.class, sessionId, restaurantId,
                "Quán " + restaurantId, merchantId, dishId, "Món " + dishId, totalQuantity, status, reviewNote);
    }

    /**
     * Đăng ký {@code APPROVED} cho đường mua (tính năng 014): giá gốc 50000, giá sale 30000, hạn mức tùy chọn,
     * {@code dishImageUrl} có thể {@code null}. Trả mã đăng ký.
     */
    public long insertApprovedItem(long sessionId, long dishId, int totalQuantity, int maxPerCustomer,
            String dishImageUrl) {
        return jdbc.queryForObject("""
                INSERT INTO flash_sale_items (session_id, restaurant_id, restaurant_name, merchant_id, dish_id, dish_name,
                    dish_image_url, original_price, sale_price, total_quantity, max_per_customer, status)
                VALUES (?, 144, 'Quán 144', 77, ?, ?, ?, 50000, 30000, ?, ?, 'APPROVED') RETURNING id""", Long.class,
                sessionId, dishId, "Món " + dishId, dishImageUrl, totalQuantity, maxPerCustomer);
    }

    /** Số lượt giữ (mọi trạng thái) của một đăng ký. */
    public int reservationCount(long itemId) {
        return jdbc.queryForObject("SELECT count(*) FROM flash_sale_reservations WHERE item_id = ?", Integer.class,
                itemId);
    }

    public int soldQuantity(long itemId) {
        return jdbc.queryForObject("SELECT sold_quantity FROM flash_sale_items WHERE id = ?", Integer.class, itemId);
    }

    public int itemVersion(long itemId) {
        return jdbc.queryForObject("SELECT version FROM flash_sale_items WHERE id = ?", Integer.class, itemId);
    }

    /** Các dòng outbox theo thứ tự tạo (cột chính, không gồm payload). */
    public List<Map<String, Object>> outboxRows() {
        return jdbc.queryForList("""
                SELECT id, aggregate_type, aggregate_id, event_type, topic, status, retry_count, created_at, payload::text AS payload
                FROM outbox_events ORDER BY created_at, id""");
    }

    public int outboxCount() {
        return jdbc.queryForObject("SELECT count(*) FROM outbox_events", Integer.class);
    }

    public String sessionStatus(long sessionId) {
        return jdbc.queryForObject("SELECT status FROM flash_sale_sessions WHERE id = ?", String.class, sessionId);
    }

    public int sessionVersion(long sessionId) {
        return jdbc.queryForObject("SELECT version FROM flash_sale_sessions WHERE id = ?", Integer.class, sessionId);
    }
}
