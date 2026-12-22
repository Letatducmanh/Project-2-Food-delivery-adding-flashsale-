package vn.giaodoan.flashsale.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * {@link Clock} đổi được trong test (UTC; sao từ order-service). Mặc định chạy theo đồng hồ thật; {@link #setInstant} ghim
 * một thời điểm, {@link #advance} đẩy thời điểm đã ghim tới trước, {@link #reset} trả về đồng hồ thật. Dùng chung trong ngữ
 * cảnh Spring của test nên mọi thao tác đồng bộ.
 */
public final class MutableClock extends Clock {

    private Instant fixed;

    public synchronized void setInstant(Instant instant) {
        this.fixed = instant;
    }

    public synchronized void advance(Duration duration) {
        this.fixed = instant().plus(duration);
    }

    public synchronized void reset() {
        this.fixed = null;
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        throw new UnsupportedOperationException("MutableClock chỉ chạy theo UTC");
    }

    @Override
    public synchronized Instant instant() {
        return fixed != null ? fixed : Instant.now();
    }
}
