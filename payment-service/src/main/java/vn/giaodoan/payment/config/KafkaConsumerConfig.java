package vn.giaodoan.payment.config;

import java.time.Duration;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.listener.CommonErrorHandler;
import vn.giaodoan.event.consumer.ConsumerErrorHandlers;
import vn.giaodoan.event.consumer.EventConsumerConfiguration;

/**
 * Bên nhận {@code order-events} của payment-service (research.md D131, D136–D138).
 *
 * <ul>
 *   <li>Nạp khung Idempotent Consumer dùng chung ({@link EventConsumerConfiguration}).</li>
 *   <li>Khai báo {@code order-events} (3 partition, như order-service, để topic không bị Kafka tự tạo với 1 partition nếu
 *       bên nhận chạy trước) và topic thông điệp hỏng {@code order-events.payment-service.DLT} (3 partition: thông điệp
 *       hỏng vào cùng số partition với thông điệp gốc).</li>
 *   <li>Bộ xử lý lỗi: thử lại theo {@code app.consumer.retry.*}, thông điệp sai vào DLT ngay. Spring Boot gắn bean
 *       {@link CommonErrorHandler} này vào container factory mặc định; khóa và giá trị đọc bằng
 *       {@code StringDeserializer} (application.yml).</li>
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
@Import(EventConsumerConfiguration.class)
@EnableConfigurationProperties(KafkaConsumerConfig.RetryProperties.class)
public class KafkaConsumerConfig {

    public static final String ORDER_EVENTS = "order-events";
    public static final String GROUP_ID = "payment-service";
    public static final int PARTITIONS = 3;

    /**
     * {@code app.consumer.retry.*}: số lần thử tối đa (tính cả lần đầu) và khoảng chờ giữa hai lần.
     */
    @ConfigurationProperties("app.consumer.retry")
    public record RetryProperties(@DefaultValue("1s") Duration interval, @DefaultValue("3") int maxAttempts) {

        public RetryProperties {
            if (interval.isNegative()) {
                throw new IllegalArgumentException("app.consumer.retry.interval không được âm");
            }
            if (maxAttempts < 1) {
                throw new IllegalArgumentException("app.consumer.retry.max-attempts phải ≥ 1");
            }
        }
    }

    @Bean
    NewTopic orderEventsTopic() {
        return TopicBuilder.name(ORDER_EVENTS).partitions(PARTITIONS).replicas(1).build();
    }

    @Bean
    NewTopic orderEventsDeadLetterTopic() {
        return TopicBuilder.name(ConsumerErrorHandlers.deadLetterTopic(ORDER_EVENTS, GROUP_ID)).partitions(PARTITIONS)
                .replicas(1).build();
    }

    @Bean
    CommonErrorHandler orderEventsErrorHandler(ConsumerErrorHandlers handlers, RetryProperties retry) {
        return handlers.create(GROUP_ID, retry.interval(), retry.maxAttempts());
    }
}
