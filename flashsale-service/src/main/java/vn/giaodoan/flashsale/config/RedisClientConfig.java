package vn.giaodoan.flashsale.config;

import io.lettuce.core.ClientOptions;

import org.springframework.boot.data.redis.autoconfigure.LettuceClientOptionsBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Chỉnh client Lettuce do Spring Boot dựng (như order-service, research.md D204). Khi mất kết nối, lệnh bị từ chối ngay
 * thay vì nằm trong hàng đợi chờ nối lại: đường công khai nhờ đó chuyển sang {@code itemsAvailable: false} ngay và bộ
 * nạp báo lỗi ngay. Boot gọi bean này sau khi đã đặt {@code connectTimeout} và {@code TimeoutOptions}, nên hai cài đặt
 * đó được giữ nguyên.
 */
@Configuration(proxyBeanMethods = false)
public class RedisClientConfig {

    @Bean
    LettuceClientOptionsBuilderCustomizer rejectCommandsWhileDisconnected() {
        return builder -> builder.disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS);
    }
}
