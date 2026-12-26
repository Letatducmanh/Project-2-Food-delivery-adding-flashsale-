package vn.giaodoan.flashsale.release;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import vn.giaodoan.flashsale.redis.FlashSaleKeys;
import vn.giaodoan.flashsale.redis.FlashSaleScripts;

/**
 * Hoàn kho của một lượt giữ (tính năng 015; research.md D234; FR-201 đến FR-205). Chạy trong giao dịch của người gọi, theo
 * đúng thứ tự: khóa dòng món, khóa lượt giữ (cùng thứ tự với đường mua), đổi trạng thái bằng một câu {@code UPDATE} có điều
 * kiện, giảm {@code sold_quantity}, rồi mới chạy script Redis. Redis là việc cuối cùng trước commit: script lỗi thì cả giao
 * dịch hoàn tác và làm lại từ đầu; chỉ giao dịch đổi được trạng thái mới tới được Redis, nên suất được hoàn đúng một lần.
 */
@Component
public class ReservationReleaser {

    private static final Logger log = LoggerFactory.getLogger(ReservationReleaser.class);

    private static final String ITEM_OF = "SELECT item_id FROM flash_sale_reservations WHERE id = ?";

    private static final String LOCK_ITEM = "SELECT id FROM flash_sale_items WHERE id = ? FOR NO KEY UPDATE";

    private static final String LOCK_RESERVATION = """
            SELECT status, order_id, quantity, customer_id FROM flash_sale_reservations WHERE id = ? FOR UPDATE""";

    private static final String RELEASE_CANCELLED = """
            UPDATE flash_sale_reservations SET status = 'RELEASED', order_id = ?, released_at = ?, release_reason = ?,
                version = version + 1
            WHERE id = ? AND status IN ('RESERVED', 'ORDERED') AND (order_id IS NULL OR order_id = ?)""";

    private static final String GIVE_BACK = """
            UPDATE flash_sale_items SET sold_quantity = sold_quantity - ?, updated_at = ? WHERE id = ?""";

    private static final long NOT_BUYER = 0;
    private static final long STOCK_GONE = 2;

    private record Held(String status, Long orderId, int quantity, long customerId) {
    }

    private final JdbcTemplate jdbc;
    private final StringRedisTemplate redis;

    public ReservationReleaser(JdbcTemplate jdbc, StringRedisTemplate redis) {
        this.jdbc = jdbc;
        this.redis = redis;
    }

    /**
     * Hoàn kho vì đơn bị hủy.
     *
     * @return {@code true} nếu lượt giữ vừa chuyển sang {@code RELEASED}; {@code false} nếu không đổi gì
     * @throws DependencyUnavailableException Redis không dùng được: giao dịch phải hoàn tác để làm lại
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean releaseForCancelledOrder(UUID reservationId, long orderId, String cancelReason, Instant now) {
        List<Long> item = jdbc.queryForList(ITEM_OF, Long.class, reservationId);
        if (item.isEmpty()) {
            log.warn("Không có lượt giữ để hoàn kho: reservationId={}, orderId={}", reservationId, orderId);
            return false;
        }
        long itemId = item.getFirst();
        jdbc.queryForList(LOCK_ITEM, Long.class, itemId);
        Held held = jdbc.queryForObject(LOCK_RESERVATION,
                (row, index) -> new Held(row.getString("status"), row.getObject("order_id", Long.class),
                        row.getInt("quantity"), row.getLong("customer_id")),
                reservationId);
        OffsetDateTime at = now.atOffset(ZoneOffset.UTC);
        String releaseReason = "PAYMENT_TIMEOUT".equals(cancelReason) ? "PAYMENT_TIMEOUT" : "ORDER_CANCELLED";
        int changed = jdbc.update(RELEASE_CANCELLED, orderId, at, releaseReason, reservationId, orderId);
        if (changed == 0) {
            explainNoChange(reservationId, held, orderId);
            return false;
        }
        jdbc.update(GIVE_BACK, held.quantity(), at, itemId);
        giveBackToRedis(reservationId, itemId, held);
        return true;
    }

    /** Bảng ghi nhật ký của D233: nhận lại sự kiện hủy của đúng đơn đã hoàn thì im lặng, còn lại cảnh báo. */
    private static void explainNoChange(UUID reservationId, Held held, long orderId) {
        boolean alreadyReleased = "RELEASED".equals(held.status()) && held.orderId() != null
                && held.orderId() == orderId;
        if (!alreadyReleased) {
            log.warn("Không hoàn kho: reservationId={}, trạng thái={}, mã đơn đang gắn={}, mã đơn của sự kiện={}",
                    reservationId, held.status(), held.orderId(), orderId);
        }
    }

    private void giveBackToRedis(UUID reservationId, long itemId, Held held) {
        Long outcome;
        try {
            outcome = redis.execute(FlashSaleScripts.ROLLBACK,
                    List.of(FlashSaleKeys.stock(itemId), FlashSaleKeys.buyers(itemId)),
                    Integer.toString(held.quantity()), Long.toString(held.customerId()));
        } catch (DataAccessException ex) {
            if (DependencyFailureClassifier.isRedisUnavailable(ex)) {
                throw new DependencyUnavailableException("Redis không dùng được khi hoàn kho: reservationId="
                        + reservationId + ", " + ex.getClass().getSimpleName());
            }
            throw ex;
        }
        if (outcome != null && outcome == NOT_BUYER) {
            log.warn("Redis không còn ghi khách đã mua, không cộng lại suất: reservationId={}, itemId={}",
                    reservationId, itemId);
        } else if (outcome != null && outcome == STOCK_GONE) {
            log.warn("Redis đã mất số suất còn lại, không tạo lại: reservationId={}, itemId={}", reservationId, itemId);
        }
    }
}
