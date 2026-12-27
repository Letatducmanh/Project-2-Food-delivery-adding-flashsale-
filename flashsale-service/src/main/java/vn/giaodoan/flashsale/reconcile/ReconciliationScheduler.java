package vn.giaodoan.flashsale.reconcile;

import java.time.Clock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Bộ lập lịch của job đối soát (tính năng 015; research.md D240; FR-401): gọi {@link ReconciliationService#runOnce} sau mỗi
 * {@code app.flashsale.reconcile.interval}, tính từ khi lượt trước xong. Tắt bằng {@code app.flashsale.reconcile.enabled=false}
 * (profile test tắt để test gọi {@code runOnce} trực tiếp). Lỗi bất ngờ chỉ ghi nhật ký; nhịp sau thử lại.
 */
@Component
@ConditionalOnProperty(name = "app.flashsale.reconcile.enabled", havingValue = "true", matchIfMissing = true)
public class ReconciliationScheduler {

    private static final Logger log = LoggerFactory.getLogger(ReconciliationScheduler.class);

    private final ReconciliationService service;
    private final Clock clock;

    ReconciliationScheduler(ReconciliationService service, Clock clock) {
        this.service = service;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${app.flashsale.reconcile.interval:30s}")
    public void sweep() {
        try {
            service.runOnce(clock.instant());
        } catch (RuntimeException ex) {
            log.error("Lượt đối soát lỗi ({}); nhịp sau thử lại", ex.getClass().getSimpleName());
        }
    }
}
