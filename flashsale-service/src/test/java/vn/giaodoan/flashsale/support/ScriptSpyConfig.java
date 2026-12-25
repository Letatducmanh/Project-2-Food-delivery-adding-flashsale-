package vn.giaodoan.flashsale.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.connection.RedisConnectionFactory;

/** Thay {@code StringRedisTemplate} của ngữ cảnh test bằng {@link ScriptSpyRedisTemplate} (tính năng 014). */
@TestConfiguration(proxyBeanMethods = false)
public class ScriptSpyConfig {

    @Bean
    @Primary
    ScriptSpyRedisTemplate stringRedisTemplate(RedisConnectionFactory connectionFactory) {
        return new ScriptSpyRedisTemplate(connectionFactory);
    }
}
