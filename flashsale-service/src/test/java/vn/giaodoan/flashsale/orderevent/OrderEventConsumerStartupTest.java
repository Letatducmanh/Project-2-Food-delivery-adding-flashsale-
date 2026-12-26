package vn.giaodoan.flashsale.orderevent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import org.junit.jupiter.api.BeforeEach;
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

import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;

/**
 * Kafka và Redis cùng ngừng lúc khởi động (tính năng 015, T038; FR-109, FR-406): bộ nghe bật, service vẫn khởi động và
 * đường đọc phiên của Admin vẫn trả {@code 200}. Cả hai trỏ tới cổng không có ai nghe.
 */
@Tag("kafka")
@TestPropertySource(properties = {
        "spring.kafka.listener.auto-startup=true",
        "spring.kafka.bootstrap-servers=localhost:1"})
@Import(OrderEventConsumerStartupTest.NoRedis.class)
@DirtiesContext
class OrderEventConsumerStartupTest extends FlashSaleIntegrationTest {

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

    /** Không gọi bản của lớp cơ sở: nó xóa Redis, mà ngữ cảnh này không có Redis. */
    @Override
    @BeforeEach
    protected void resetState() {
        clock.reset();
    }

    @Test
    void theServiceStartsAndAnswersWhileKafkaAndRedisAreDown() throws Exception {
        assertThat(listeners.getListenerContainer(OrderEventListener.LISTENER_ID).isRunning()).isTrue();
        assertThat(mvc.perform(asAdmin(get("/admin/sessions"))).andReturn().getResponse().getStatus()).isEqualTo(200);
    }
}
