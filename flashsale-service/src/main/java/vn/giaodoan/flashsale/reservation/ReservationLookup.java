package vn.giaodoan.flashsale.reservation;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Lượt giữ chưa hoàn kho của MỘT khách cho MỘT suất bán (tính năng 014; FR-115). Chỉ mục duy nhất
 * {@code uq_flash_sale_reservations_one_per_customer} bảo đảm có tối đa một dòng. Luôn lọc theo khách: kết quả đi thẳng vào
 * {@code details} của {@code 409}, không bao giờ được là lượt giữ của người khác.
 */
@Component
public class ReservationLookup {

    public record Held(UUID reservationId, Instant expiresAt) {
    }

    private static final String FIND = """
            SELECT id, expires_at FROM flash_sale_reservations
            WHERE item_id = ? AND customer_id = ? AND status <> 'RELEASED'""";

    private final JdbcTemplate jdbc;

    public ReservationLookup(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Held> findHeld(long itemId, long customerId) {
        List<Held> found = jdbc.query(FIND, (row, index) -> new Held(row.getObject("id", UUID.class),
                row.getObject("expires_at", OffsetDateTime.class).toInstant()), itemId, customerId);
        return found.stream().findFirst();
    }
}
