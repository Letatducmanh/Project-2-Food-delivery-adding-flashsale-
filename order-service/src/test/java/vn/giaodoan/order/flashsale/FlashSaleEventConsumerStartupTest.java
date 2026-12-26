package vn.giaodoan.order.flashsale;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.springframework.test.context.TestPropertySource;

import vn.giaodoan.order.support.OrderIntegrationTest;

/**
 * Kafka và Redis cùng ngừng lúc khởi động (tính năng 015, T017; FR-111, FR-406): bộ nghe bật, service vẫn khởi động và
 * đường đọc đơn vẫn trả {@code 200}. Cả hai trỏ tới cổng không có ai nghe.
 */
@Tag("kafka")
@TestPropertySource(properties = {
        "spring.kafka.listener.auto-startup=true",
        "spring.kafka.bootstrap-servers=localhost:1"})
@Import(FlashSaleEventConsumerStartupTest.NoRedis.class)
@DirtiesContext
class FlashSaleEventConsumerStartupTest extends OrderIntegrationTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class NoRedis {

        @Bean
        DynamicPropertyRegistrar deadRedisProperties() {
            return registry -> {
                registry.add("spring.data.redis.host", () -> "localhost");
                registry.add("spring.data.redis.port", () -> 1);
            };
        }
    }

    @Autowired
    private KafkaListenerEndpointRegistry listeners;

    @Test
    void theServiceStartsAndAnswersWhileKafkaAndRedisAreDown() {
        assertThat(listeners.getListenerContainer(FlashSaleEventListener.LISTENER_ID).isRunning()).isTrue();
        assertThat(get("/orders", asCustomer(501)).status()).isEqualTo(200);
    }
}
