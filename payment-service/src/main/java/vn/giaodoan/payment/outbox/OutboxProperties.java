package vn.giaodoan.payment.outbox;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Thuộc tính {@code app.outbox.publisher.*} của bộ phát outbox (tính năng 011, research.md D154; sao mẫu order-service 010). Giá trị sai làm
 * service không khởi động.
 *
 * @param enabled         bật bộ lập lịch phát (mặc định bật; test tắt bằng thuộc tính hệ thống của surefire)
 * @param interval        khoảng nghỉ giữa hai lượt quét (mặc định 1 giây); phải dương
 * @param batchSize       số dòng tối đa mỗi lượt (mặc định 50); từ 1 đến 500
 * @param maxRetries      số lần lỗi của chính thông điệp trước khi dòng thành {@code FAILED} (mặc định 10); ≥ 1
 * @param heldLogInterval nhịp ghi cảnh báo tóm tắt các đơn bị giữ sau một dòng {@code FAILED} (mặc định 60 giây); phải
 *                        dương
 * @param ackWait         giới hạn chờ một xác nhận từ Kafka trong một lượt phát (mặc định 15 giây, FR-112, tasks.md T143);
 *                        phải dương. {@code delivery.timeout.ms} của producer (10 giây) vẫn là chặn trên thật của lần gửi
 */
@ConfigurationProperties("app.outbox.publisher")
public record OutboxProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("1s") Duration interval,
        @DefaultValue("50") int batchSize,
        @DefaultValue("10") int maxRetries,
        @DefaultValue("60s") Duration heldLogInterval,
        @DefaultValue("15s") Duration ackWait) {

    public OutboxProperties {
        if (interval == null || interval.isNegative() || interval.isZero()) {
            throw new IllegalArgumentException("app.outbox.publisher.interval phải dương");
        }
        if (batchSize < 1 || batchSize > 500) {
            throw new IllegalArgumentException("app.outbox.publisher.batch-size phải từ 1 đến 500");
        }
        if (maxRetries < 1) {
            throw new IllegalArgumentException("app.outbox.publisher.max-retries phải ≥ 1");
        }
        if (heldLogInterval == null || heldLogInterval.isNegative() || heldLogInterval.isZero()) {
            throw new IllegalArgumentException("app.outbox.publisher.held-log-interval phải dương");
        }
        if (ackWait == null || ackWait.isNegative() || ackWait.isZero()) {
            throw new IllegalArgumentException("app.outbox.publisher.ack-wait phải dương");
        }
    }
}
