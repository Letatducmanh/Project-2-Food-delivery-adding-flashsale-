package vn.giaodoan.flashsale.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code app.flashsale.order-events.*} của bên nhận {@code order-events} (tính năng 015, research.md D232, D242).
 *
 * @param dependencyRetryInterval khoảng chờ giữa hai lần thử khi Redis hoặc cơ sở dữ liệu không dùng được; số lần thử
 *                                không giới hạn; phải dương
 */
@ConfigurationProperties("app.flashsale.order-events")
public record OrderEventRetryProperties(@DefaultValue("3s") Duration dependencyRetryInterval) {

    public OrderEventRetryProperties {
        if (dependencyRetryInterval.isNegative() || dependencyRetryInterval.isZero()) {
            throw new IllegalArgumentException("app.flashsale.order-events.dependency-retry-interval phải dương");
        }
    }
}
