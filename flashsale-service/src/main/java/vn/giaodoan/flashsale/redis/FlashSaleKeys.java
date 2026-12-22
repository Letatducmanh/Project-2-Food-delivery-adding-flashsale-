package vn.giaodoan.flashsale.redis;

import java.time.Duration;
import java.time.Instant;

/**
 * Tên khóa Redis của flashsale-service (contracts/redis-keys.md, research.md D195). Mọi khóa có tiền tố {@code fs:}.
 * {@code fs:buyers} không do 013 tạo nhưng vẫn bị xóa khi phiên bị làm mới.
 */
public final class FlashSaleKeys {

    private FlashSaleKeys() {
    }

    public static String session(long sessionId) {
        return "fs:session:" + sessionId;
    }

    public static String item(long itemId) {
        return "fs:item:" + itemId;
    }

    public static String stock(long itemId) {
        return "fs:stock:" + itemId;
    }

    public static String buyers(long itemId) {
        return "fs:buyers:" + itemId;
    }

    /** Thời điểm hết hạn tuyệt đối (mili giây epoch) của khóa: giờ kết thúc cộng {@code ttlAfterEnd}. */
    public static long expireAtMillis(Instant endAt, Duration ttlAfterEnd) {
        return endAt.plus(ttlAfterEnd).toEpochMilli();
    }
}
