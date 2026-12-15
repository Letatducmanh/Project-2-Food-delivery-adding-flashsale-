package vn.giaodoan.order.config;

import java.time.Duration;

import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Thuộc tính {@code app.order.expiry.*} của bộ hủy đơn quá hạn (tính năng 011, research.md D157; FR-301–FR-305). Giá trị
 * sai làm service không khởi động.
 *
 * @param enabled      bật bộ lập lịch (mặc định bật; profile test tắt, test gọi {@code runOnce} trực tiếp)
 * @param interval     khoảng nghỉ giữa hai lượt quét (mặc định 10 giây); phải dương
 * @param batchSize    số đơn tối đa mỗi lượt CHO MỖI loại ({@code PENDING_PAYMENT} và {@code PENDING_CONFIRMATION}) (mặc
 *                     định 50); phải dương
 * @param paymentGrace ân hạn G chờ thêm sau {@code payment_deadline} rồi mới hủy {@code PAYMENT_TIMEOUT}, để IPN của giao
 *                     dịch thành công sát hạn kịp áp dụng (FR-303, mặc định 30 giây, biến {@code ORDER_PAYMENT_GRACE});
 *                     phải dương. Không áp dụng cho {@code CONFIRMATION_TIMEOUT}
 */
@ConfigurationProperties("app.order.expiry")
@Validated
public record ExpiryProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("10s") @NotNull Duration interval,
        @DefaultValue("50") int batchSize,
        @DefaultValue("30s") @NotNull Duration paymentGrace) {

    public ExpiryProperties {
        if (interval != null && (interval.isNegative() || interval.isZero())) {
            throw new IllegalArgumentException("app.order.expiry.interval phải dương");
        }
        if (batchSize < 1) {
            throw new IllegalArgumentException("app.order.expiry.batch-size phải dương");
        }
        if (paymentGrace != null && (paymentGrace.isNegative() || paymentGrace.isZero())) {
            throw new IllegalArgumentException("app.order.expiry.payment-grace phải dương");
        }
    }
}
