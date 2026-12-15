package vn.giaodoan.order.config;

import java.time.Duration;
import java.time.ZoneId;

import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Thuộc tính {@code app.order.*}. Giá trị sai làm service không khởi động.
 *
 * @param confirmTimeout hạn quán xác nhận Y tính từ lúc tạo đơn COD hoặc lúc đơn VNPAY được trả (FR-026, FR-161, mặc
 *                       định 7 phút, biến {@code ORDER_CONFIRM_TIMEOUT}); phải dương. Quá hạn thì bộ lập lịch hủy
 *                       (Phase 4); cho tới đó chỉ lưu và hiển thị
 * @param paymentTimeout hạn thanh toán X của đơn VNPAY tính từ lúc tạo đơn (FR-101, mặc định 10 phút, biến
 *                       {@code ORDER_PAYMENT_TIMEOUT}); phải dương
 * @param codeZone       múi giờ của ngày trong mã đơn {@code DH + yyMMdd + 4 số} (research.md D86, mặc định
 *                       {@code Asia/Ho_Chi_Minh}); phải là mã múi giờ hợp lệ
 */
@ConfigurationProperties("app.order")
@Validated
public record OrderProperties(
        @DefaultValue("7m") @NotNull Duration confirmTimeout,
        @DefaultValue("10m") @NotNull Duration paymentTimeout,
        @DefaultValue("Asia/Ho_Chi_Minh") @NotNull ZoneId codeZone) {

    public OrderProperties {
        if (confirmTimeout != null && (confirmTimeout.isNegative() || confirmTimeout.isZero())) {
            throw new IllegalArgumentException("app.order.confirm-timeout phải dương");
        }
        if (paymentTimeout != null && (paymentTimeout.isNegative() || paymentTimeout.isZero())) {
            throw new IllegalArgumentException("app.order.payment-timeout phải dương");
        }
    }
}
