package vn.giaodoan.flashsale.release;

import java.time.Clock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Bộ lập lịch của job dự phòng hoàn kho (tính năng 015; research.md D237, D240; FR-401): gọi
 * {@link ReservationSweepService#runOnce} sau mỗi {@code app.flashsale.sweep.interval}, tính từ khi lượt trước xong. Tắt
 * bằng {@code app.flashsale.sweep.enabled=false} (profile test tắt để test gọi {@code runOnce} trực tiếp). Lỗi bất ngờ chỉ
 * ghi nhật ký; nhịp sau thử lại.
 */
@Component
@ConditionalOnProperty(name = "app.flashsale.sweep.enabled", havingValue = "true", matchIfMissing = true)
public class ReservationSweepScheduler {

    private static final Logger log = LoggerFactory.getLogger(ReservationSweepScheduler.class);

    private final ReservationSweepService service;
    private final Clock clock;

    ReservationSweepScheduler(ReservationSweepService service, Clock clock) {
        this.service = service;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${app.flashsale.sweep.interval:10s}")
    public void sweep() {
        try {
            service.runOnce(clock.instant());
        } catch (RuntimeException ex) {
            log.error("Lượt quét lượt giữ quá hạn lỗi ({}); nhịp sau thử lại", ex.getClass().getSimpleName());
        }
    }
}
