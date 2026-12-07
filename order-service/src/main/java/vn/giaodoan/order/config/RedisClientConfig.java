package vn.giaodoan.order.config;

import io.lettuce.core.ClientOptions;

import org.springframework.boot.data.redis.autoconfigure.LettuceClientOptionsBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Chỉnh client Lettuce do Spring Boot dựng (như D45 của 006). Khi mất kết nối, lệnh bị từ chối ngay thay vì nằm trong hàng
 * đợi chờ nối lại tới hết thời hạn chờ; thao tác giỏ nhờ đó trả {@code 503 CART_STORE_UNAVAILABLE} ngay. Boot gọi bean
 * này sau khi đã đặt {@code connectTimeout} và {@code TimeoutOptions}, nên hai cài đặt đó được giữ nguyên.
 */
@Configuration(proxyBeanMethods = false)
public class RedisClientConfig {

    @Bean
    LettuceClientOptionsBuilderCustomizer rejectCommandsWhileDisconnected() {
        return builder -> builder.disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS);
    }
}
