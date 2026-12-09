package vn.giaodoan.payment.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vn.giaodoan.payment.outbox.OutboxRelayRepository.HeldSummary;

/**
 * Bộ lập lịch của bộ phát outbox (FR-140; research.md D132, D134, D154). Tắt bằng
 * {@code app.outbox.publisher.enabled=false} (test tắt bằng thuộc tính hệ thống của surefire để gọi {@link OutboxRelay#runOnce()} trực tiếp).
 *
 * <p>Lỗi của một lượt (database lỗi, đánh {@code SENT} lỗi) chỉ được ghi nhật ký: lượt rollback, nhịp sau thử lại. Kafka
 * không có lúc khởi động không chặn service: lượt chỉ ghi lỗi tạm thời, dòng vẫn {@code PENDING} (FR-008).
 */
@Component
@ConditionalOnProperty(name = "app.outbox.publisher.enabled", havingValue = "true", matchIfMissing = true)
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    private final OutboxRelay relay;
    private final OutboxRelayRepository repository;

    public OutboxPublisher(OutboxRelay relay, OutboxRelayRepository repository) {
        this.relay = relay;
        this.repository = repository;
    }

    @Scheduled(fixedDelayString = "${app.outbox.publisher.interval:1s}")
    public void publish() {
        try {
            relay.runOnce();
        } catch (RuntimeException e) {
            log.error("Lượt phát outbox lỗi, đã rollback; nhịp sau thử lại", e);
        }
    }

    /** Cảnh báo tóm tắt các đơn bị giữ sau một dòng {@code FAILED} (FR-009). */
    @Scheduled(fixedDelayString = "${app.outbox.publisher.held-log-interval:60s}",
            initialDelayString = "${app.outbox.publisher.held-log-interval:60s}")
    public void reportHeld() {
        try {
            HeldSummary held = repository.countHeld();
            if (held.any()) {
                log.warn("Outbox: {} đơn có sự kiện FAILED, {} sự kiện PENDING sau đó đang bị giữ; ví dụ đơn {}. Sửa tay"
                        + " theo quickstart.md mục 6.", held.failedOrders(), held.heldPendingRows(),
                        held.sampleOrderIds());
            }
        } catch (RuntimeException e) {
            log.error("Không đếm được sự kiện outbox bị giữ", e);
        }
    }
}
