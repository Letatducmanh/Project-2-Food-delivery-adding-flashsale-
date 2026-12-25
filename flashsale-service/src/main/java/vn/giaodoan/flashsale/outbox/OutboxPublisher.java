package vn.giaodoan.flashsale.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vn.giaodoan.flashsale.outbox.OutboxRelayRepository.HeldSummary;

/**
 * Bộ lập lịch của bộ phát outbox (tính năng 014, FR-301, FR-305, FR-308; research.md D215; sao mẫu order-service). Tắt bằng
 * {@code app.outbox.publisher.enabled=false} (profile test tắt để test gọi {@link OutboxRelay#runOnce()} trực tiếp).
 *
 * <p>Lỗi của một lượt (database lỗi, đánh {@code SENT} lỗi) chỉ được ghi nhật ký: lượt rollback, nhịp sau thử lại. Kafka
 * không có lúc khởi động không chặn service: lượt chỉ ghi lỗi tạm thời, dòng vẫn {@code PENDING} (FR-305).
 *
 * <p>Chỉ ghi TÊN LỚP của ngoại lệ (FR-113): thông báo của PostgreSQL có thể chứa cả dòng, gồm tên, điện thoại và địa chỉ
 * trong {@code payload}.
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
            log.error("Lượt phát outbox lỗi, đã rollback; nhịp sau thử lại: {}", e.getClass().getSimpleName());
        }
    }

    /** Cảnh báo tóm tắt các mã tổng hợp bị giữ sau một dòng {@code FAILED} (FR-308). */
    @Scheduled(fixedDelayString = "${app.outbox.publisher.held-log-interval:60s}",
            initialDelayString = "${app.outbox.publisher.held-log-interval:60s}")
    public void reportHeld() {
        try {
            HeldSummary held = repository.countHeld();
            if (held.any()) {
                log.warn("Outbox: {} mã tổng hợp có sự kiện FAILED, {} sự kiện PENDING sau đó đang bị giữ; ví dụ {}. Sửa"
                        + " tay theo specs/014-fs-giu-suat/quickstart.md mục 7.", held.failedAggregates(),
                        held.heldPendingRows(), held.sampleAggregateIds());
            }
        } catch (RuntimeException e) {
            log.error("Không đếm được sự kiện outbox bị giữ: {}", e.getClass().getSimpleName());
        }
    }
}
