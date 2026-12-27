package vn.giaodoan.flashsale.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code app.flashsale.reconcile.*}: job đối soát khi đóng phiên (tính năng 015, research.md D239, D242; FR-301, FR-401).
 * Giá trị sai làm service không khởi động.
 *
 * @param enabled   bật bộ lập lịch của job; profile test tắt
 * @param interval  nhịp chạy; phải dương
 * @param buffer    khoảng đệm sau giờ kết thúc + thời hạn giữ chỗ trước khi đối soát; phải đủ cho đường của job dự phòng
 *                  (xem {@link #requireBufferCoversSweep})
 * @param batchSize số phiên tối đa mỗi trang; phải từ 1
 */
@ConfigurationProperties("app.flashsale.reconcile")
public record ReconciliationProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("30s") Duration interval,
        @DefaultValue("2m") Duration buffer,
        @DefaultValue("10") int batchSize) {

    private static final Duration SWEEP_MARGIN = Duration.ofSeconds(30);

    public ReconciliationProperties {
        if (interval.isNegative() || interval.isZero()) {
            throw new IllegalArgumentException("app.flashsale.reconcile.interval phải dương");
        }
        if (batchSize < 1) {
            throw new IllegalArgumentException("app.flashsale.reconcile.batch-size phải từ 1");
        }
    }

    /**
     * Khoảng đệm phải đủ để lượt giữ không có đơn kịp được job dự phòng hoàn kho: ân hạn, một nhịp của job đó, cộng 30
     * giây. Thời hạn hủy đơn của order-service không kiểm được ở đây.
     */
    public static void requireBufferCoversSweep(Duration buffer, ReservationSweepProperties sweep) {
        Duration floor = sweep.grace().plus(sweep.interval()).plus(SWEEP_MARGIN);
        if (buffer.compareTo(floor) < 0) {
            throw new IllegalArgumentException("app.flashsale.reconcile.buffer phải từ " + floor.toSeconds()
                    + " giây (ân hạn + nhịp của job dự phòng + 30 giây)");
        }
    }
}
