package vn.giaodoan.flashsale.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code app.flashsale.sweep.*}: job dự phòng hoàn kho cho lượt giữ quá hạn mà không có đơn (tính năng 015, research.md
 * D242; FR-401). Giá trị sai làm service không khởi động.
 *
 * @param enabled   bật bộ lập lịch của job; profile test tắt
 * @param interval  nhịp chạy; phải dương
 * @param grace     ân hạn sau khi lượt giữ hết hạn; ít nhất 20 giây, để một giao dịch tạo đơn đang dở kịp commit
 * @param batchSize số lượt giữ tối đa mỗi lượt chạy; 1 đến 50, theo giới hạn của đường nội bộ bên order-service
 */
@ConfigurationProperties("app.flashsale.sweep")
public record ReservationSweepProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("10s") Duration interval,
        @DefaultValue("30s") Duration grace,
        @DefaultValue("50") int batchSize) {

    private static final Duration MIN_GRACE = Duration.ofSeconds(20);
    private static final int MAX_BATCH_SIZE = 50;

    public ReservationSweepProperties {
        if (interval.isNegative() || interval.isZero()) {
            throw new IllegalArgumentException("app.flashsale.sweep.interval phải dương");
        }
        if (grace.compareTo(MIN_GRACE) < 0) {
            throw new IllegalArgumentException("app.flashsale.sweep.grace phải từ 20 giây");
        }
        if (batchSize < 1 || batchSize > MAX_BATCH_SIZE) {
            throw new IllegalArgumentException("app.flashsale.sweep.batch-size phải từ 1 đến 50");
        }
    }
}
