package vn.giaodoan.order.expiry;

import java.time.Clock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Bộ lập lịch của bộ hủy đơn quá hạn (tính năng 011, research.md D157; FR-301, FR-305). Gọi
 * {@link OrderExpiryService#runOnce} với giờ của {@link Clock} dùng chung. Tắt bằng
 * {@code app.order.expiry.enabled=false} (profile test tắt để test gọi {@code runOnce} trực tiếp). Lỗi của một lượt chỉ ghi
 * nhật ký để luồng lập lịch không chết; nhịp sau thử lại.
 */
@Component
@ConditionalOnProperty(name = "app.order.expiry.enabled", havingValue = "true", matchIfMissing = true)
public class OrderExpiryScheduler {

    private static final Logger log = LoggerFactory.getLogger(OrderExpiryScheduler.class);

    private final OrderExpiryService service;
    private final Clock clock;

    OrderExpiryScheduler(OrderExpiryService service, Clock clock) {
        this.service = service;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${app.order.expiry.interval:10s}")
    public void sweep() {
        try {
            service.runOnce(clock.instant());
        } catch (RuntimeException e) {
            log.error("Lượt hủy đơn quá hạn lỗi; nhịp sau thử lại", e);
        }
    }
}
