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
 * @param confirmTimeout hạn quán xác nhận đơn COD tính từ lúc tạo đơn (FR-026, mặc định 7 phút); phải dương. Ở 008 chỉ
 *                       lưu và hiển thị, chưa chặn xác nhận quá hạn (FR-046)
 * @param codeZone       múi giờ của ngày trong mã đơn {@code DH + yyMMdd + 4 số} (research.md D86, mặc định
 *                       {@code Asia/Ho_Chi_Minh}); phải là mã múi giờ hợp lệ
 */
@ConfigurationProperties("app.order")
@Validated
public record OrderProperties(
        @DefaultValue("7m") @NotNull Duration confirmTimeout,
        @DefaultValue("Asia/Ho_Chi_Minh") @NotNull ZoneId codeZone) {

    public OrderProperties {
        if (confirmTimeout != null && (confirmTimeout.isNegative() || confirmTimeout.isZero())) {
            throw new IllegalArgumentException("app.order.confirm-timeout phải dương");
        }
    }
}
