package vn.giaodoan.restaurant.config;

import io.lettuce.core.ClientOptions;

import org.springframework.boot.data.redis.autoconfigure.LettuceClientOptionsBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Chỉnh client Lettuce do Spring Boot dựng (research.md D45). Khi mất kết nối, lệnh bị từ chối ngay thay vì nằm trong
 * hàng đợi chờ nối lại tới hết thời hạn chờ; đường đọc công khai nhờ đó quay về database ngay. Boot gọi bean này sau khi
 * đã đặt {@code connectTimeout} và {@code TimeoutOptions}, nên hai cài đặt đó được giữ nguyên.
 *
 * <p>Ngoại lệ đã biết (D46, chọn B): khi service chưa từng nối được mà Redis treo, các lượt đọc đồng thời vẫn chờ nối
 * tiếp; không thêm cơ chế "cổng lần đầu" và không thêm connection pool.
 */
@Configuration(proxyBeanMethods = false)
public class RedisClientConfig {

    @Bean
    LettuceClientOptionsBuilderCustomizer rejectCommandsWhileDisconnected() {
        return builder -> builder.disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS);
    }
}
