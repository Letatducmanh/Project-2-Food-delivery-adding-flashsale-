package vn.giaodoan.flashsale.config;

import java.time.Duration;

import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Thuộc tính {@code app.outbox.publisher.*} của bộ phát outbox (tính năng 014, research.md D215; sao mẫu order-service). Giá trị sai làm
 * service không khởi động.
 *
 * @param enabled         bật bộ lập lịch phát (mặc định bật; profile test tắt)
 * @param interval        khoảng nghỉ giữa hai lượt quét (mặc định 1 giây); phải dương
 * @param batchSize       số dòng tối đa mỗi lượt (mặc định 50); từ 1 đến 500
 * @param maxRetries      số lần lỗi của chính thông điệp trước khi dòng thành {@code FAILED} (mặc định 10); ≥ 1
 * @param heldLogInterval nhịp ghi cảnh báo tóm tắt các mã tổng hợp bị giữ sau một dòng {@code FAILED} (mặc định 60 giây); phải
 *                        dương
 */
@ConfigurationProperties("app.outbox.publisher")
@Validated
public record OutboxProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("1s") @NotNull Duration interval,
        @DefaultValue("50") int batchSize,
        @DefaultValue("10") int maxRetries,
        @DefaultValue("60s") @NotNull Duration heldLogInterval) {

    public OutboxProperties {
        if (interval != null && (interval.isNegative() || interval.isZero())) {
            throw new IllegalArgumentException("app.outbox.publisher.interval phải dương");
        }
        if (batchSize < 1 || batchSize > 500) {
            throw new IllegalArgumentException("app.outbox.publisher.batch-size phải từ 1 đến 500");
        }
        if (maxRetries < 1) {
            throw new IllegalArgumentException("app.outbox.publisher.max-retries phải ≥ 1");
        }
        if (heldLogInterval != null && (heldLogInterval.isNegative() || heldLogInterval.isZero())) {
            throw new IllegalArgumentException("app.outbox.publisher.held-log-interval phải dương");
        }
    }
}
