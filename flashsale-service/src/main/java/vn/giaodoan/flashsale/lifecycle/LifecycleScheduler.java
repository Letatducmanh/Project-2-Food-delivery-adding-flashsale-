package vn.giaodoan.flashsale.lifecycle;

import java.time.Clock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Bộ lập lịch của vòng đời phiên (research.md D191; FR-301, FR-307): gọi {@link LifecycleService#runOnce} với giờ của
 * {@link Clock} dùng chung sau mỗi {@code app.flashsale.lifecycle.interval} (fixedDelay: lượt sau chỉ bắt đầu khi lượt trước
 * xong). Chạy trên luồng riêng của bộ lập lịch Spring nên không chặn luồng xử lý yêu cầu. Tắt bằng
 * {@code app.flashsale.lifecycle.enabled=false} (profile test tắt để test gọi {@code runOnce} trực tiếp). Lỗi bất ngờ của một
 * lượt chỉ ghi nhật ký để luồng lập lịch không chết; nhịp sau thử lại.
 */
@Component
@ConditionalOnProperty(name = "app.flashsale.lifecycle.enabled", havingValue = "true", matchIfMissing = true)
public class LifecycleScheduler {

    private static final Logger log = LoggerFactory.getLogger(LifecycleScheduler.class);

    private final LifecycleService service;
    private final Clock clock;

    LifecycleScheduler(LifecycleService service, Clock clock) {
        this.service = service;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${app.flashsale.lifecycle.interval:5s}")
    public void sweep() {
        try {
            service.runOnce(clock.instant());
        } catch (RuntimeException ex) {
            log.error("Lượt quét phiên lỗi ({}); nhịp sau thử lại", ex.getClass().getSimpleName());
        }
    }
}
