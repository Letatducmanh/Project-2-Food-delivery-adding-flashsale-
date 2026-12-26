package vn.giaodoan.flashsale.reservation;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Tình trạng lượt giữ của chính khách (tính năng 015; FR-125; research.md D241; contracts/reservation-status-api.md). Truy
 * vấn lọc theo mã giữ chỗ VÀ mã khách, nên lượt của khách khác không phân biệt được với lượt không tồn tại. Chỉ đọc cơ sở
 * dữ liệu, không gọi Redis.
 */
@Component
public class ReservationStatusReader {

    /** Thân {@code 200}: luôn đủ năm khóa, kể cả khi giá trị là {@code null}. */
    public record ReservationStatus(UUID reservationId, String status, Instant expiresAt, Long orderId,
            String releaseReason) {
    }

    private static final String FIND = """
            SELECT id, status, expires_at, order_id, release_reason
            FROM flash_sale_reservations WHERE id = ? AND customer_id = ?""";

    private final JdbcTemplate jdbc;

    public ReservationStatusReader(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** @param reservationId mã nguyên văn từ đường dẫn; sai dạng được coi như không tồn tại */
    public Optional<ReservationStatus> find(String reservationId, long customerId) {
        UUID id;
        try {
            id = UUID.fromString(reservationId);
        } catch (IllegalArgumentException notAUuid) {
            return Optional.empty();
        }
        // UUID.fromString chấp nhận dạng rút gọn như "1-1-1-1-1"; chỉ nhận dạng chuẩn
        if (!id.toString().equalsIgnoreCase(reservationId)) {
            return Optional.empty();
        }
        List<ReservationStatus> found = jdbc.query(FIND,
                (row, index) -> new ReservationStatus(row.getObject("id", UUID.class), row.getString("status"),
                        row.getObject("expires_at", OffsetDateTime.class).toInstant(),
                        row.getObject("order_id", Long.class), row.getString("release_reason")),
                id, customerId);
        return found.stream().findFirst();
    }
}
