package vn.giaodoan.flashsale.redis;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Xóa khóa Redis của một phiên sau khi Admin sửa hoặc hủy nó (research.md D197): database đã commit TRƯỚC, Redis xóa SAU.
 * Xóa {@code fs:session:{id}} và, với mọi đăng ký của phiên (mọi trạng thái), {@code fs:item}, {@code fs:stock},
 * {@code fs:buyers}. Chỉ làm cho phiên {@code SCHEDULED} hoặc {@code CANCELLED} (chưa bán được suất nào) nên xóa không mất
 * thông tin. Lỗi Redis KHÔNG làm yêu cầu của Admin lỗi (database đã đổi): chỉ ghi cảnh báo, lượt quét của bộ lập lịch sửa
 * chỗ lệch.
 */
@Component
public class SessionKeyInvalidator {

    private static final Logger log = LoggerFactory.getLogger(SessionKeyInvalidator.class);

    private final StringRedisTemplate redis;
    private final JdbcTemplate jdbc;

    public SessionKeyInvalidator(StringRedisTemplate redis, JdbcTemplate jdbc) {
        this.redis = redis;
        this.jdbc = jdbc;
    }

    /** Xóa mọi khóa của phiên; không bao giờ ném ngoại lệ. Trả số khóa đã xóa thật (0 nếu không có khóa nào hoặc Redis lỗi). */
    public long invalidate(long sessionId) {
        try {
            List<String> keys = new ArrayList<>();
            keys.add(FlashSaleKeys.session(sessionId));
            List<Long> itemIds = jdbc.queryForList("SELECT id FROM flash_sale_items WHERE session_id = ?", Long.class,
                    sessionId);
            for (long itemId : itemIds) {
                keys.add(FlashSaleKeys.item(itemId));
                keys.add(FlashSaleKeys.stock(itemId));
                keys.add(FlashSaleKeys.buyers(itemId));
            }
            Long deleted = redis.delete(keys);
            return deleted == null ? 0 : deleted;
        } catch (RuntimeException ex) {
            // Chỉ tên lớp ngoại lệ: không đưa thông điệp của Redis hay database ra nhật ký
            log.warn("Không xóa được khóa Redis của phiên {} ({}); lượt quét của bộ lập lịch sẽ sửa chỗ lệch", sessionId,
                    ex.getClass().getSimpleName());
            return 0;
        }
    }
}
