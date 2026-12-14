package vn.giaodoan.payment.refund;

import java.time.Clock;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vn.giaodoan.payment.config.RefundProperties;

/**
 * Bộ quét lệnh hoàn tới hạn (research.md D153; FR-215). Chỉ chọn mã lệnh (không khóa); việc chống gọi trùng nằm trong
 * {@link RefundService#executeDue}. Mỗi lệnh một giao dịch. Không có đường chạy lại lệnh {@code FAILED} (FR-216).
 */
@Component
public class RefundRetryScheduler {

    private static final Logger log = LoggerFactory.getLogger(RefundRetryScheduler.class);

    private final RefundStore store;
    private final RefundService refunds;
    private final RefundProperties properties;
    private final Clock clock;

    public RefundRetryScheduler(RefundStore store, RefundService refunds, RefundProperties properties, Clock clock) {
        this.store = store;
        this.refunds = refunds;
        this.properties = properties;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${app.payment.refund.sweep-interval:5s}",
            initialDelayString = "${app.payment.refund.sweep-interval:5s}")
    public void sweep() {
        Instant now = clock.instant();
        for (long refundId : store.findDueIds(now, properties.retryInterval(), properties.batchSize())) {
            try {
                refunds.executeDue(refundId, now);
            } catch (RuntimeException e) {
                log.error("Lỗi khi chạy lệnh hoàn {} ({}): bỏ qua, lượt sau thử lại", refundId,
                        e.getClass().getSimpleName());
            }
        }
    }
}
