package vn.giaodoan.flashsale.orderevent;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Chuyển trạng thái lượt giữ theo đơn (tính năng 015; research.md D233; FR-121 đến FR-123): mỗi bước là một câu
 * {@code UPDATE} có điều kiện. Điều kiện mã đơn (còn trống, hoặc đúng đơn này) nằm ngay trong câu ghi, nên lượt giữ đã gắn
 * với đơn khác không bao giờ bị ghi đè; {@code RELEASED} và {@code COMPLETED} không nằm trong trạng thái nguồn nào. Không
 * đụng {@code sold_quantity} và Redis. Chạy trong giao dịch của người gọi.
 */
@Component
public class ReservationTransitions {

    /** Trạng thái và mã đơn đang lưu, để ghi nhật ký khi không dòng nào đổi. */
    public record Current(String status, Long orderId) {
    }

    private static final String TO_ORDERED = """
            UPDATE flash_sale_reservations SET status = 'ORDERED', order_id = ?, ordered_at = ?, version = version + 1
            WHERE id = ? AND status = 'RESERVED' AND (order_id IS NULL OR order_id = ?)""";

    private static final String TO_COMPLETED = """
            UPDATE flash_sale_reservations SET status = 'COMPLETED', order_id = ?,
                ordered_at = COALESCE(ordered_at, ?), completed_at = ?, version = version + 1
            WHERE id = ? AND status IN ('RESERVED', 'ORDERED') AND (order_id IS NULL OR order_id = ?)""";

    private static final String CURRENT = "SELECT status, order_id FROM flash_sale_reservations WHERE id = ?";

    private final JdbcTemplate jdbc;

    public ReservationTransitions(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** @return {@code true} nếu lượt giữ vừa chuyển sang {@code ORDERED} */
    public boolean toOrdered(UUID reservationId, long orderId, Instant now) {
        return jdbc.update(TO_ORDERED, orderId, now.atOffset(ZoneOffset.UTC), reservationId, orderId) == 1;
    }

    /** @return {@code true} nếu lượt giữ vừa chuyển sang {@code COMPLETED} */
    public boolean toCompleted(UUID reservationId, long orderId, Instant now) {
        return jdbc.update(TO_COMPLETED, orderId, now.atOffset(ZoneOffset.UTC), now.atOffset(ZoneOffset.UTC),
                reservationId, orderId) == 1;
    }

    public Optional<Current> current(UUID reservationId) {
        List<Current> found = jdbc.query(CURRENT,
                (row, index) -> new Current(row.getString("status"), row.getObject("order_id", Long.class)),
                reservationId);
        return found.stream().findFirst();
    }
}
