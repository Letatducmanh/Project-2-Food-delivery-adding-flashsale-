package vn.giaodoan.order.config;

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
 * Bên nhận {@code payment-events} của order-service (tính năng 011, research.md D152, D155; mẫu của payment-service ở
 * {@code KafkaConsumerConfig}).
 *
 * <ul>
 *   <li>Nạp khung Idempotent Consumer dùng chung ({@link EventConsumerConfiguration}).</li>
 *   <li>Khai báo {@code payment-events} (3 partition, như payment-service, để topic không bị Kafka tự tạo với 1 partition
 *       nếu bên nhận chạy trước) và topic thông điệp hỏng {@code payment-events.order-service.DLT}.</li>
 *   <li>Bộ xử lý lỗi: thử lại theo {@code app.consumer.retry.*}, thông điệp sai vào DLT ngay. Spring Boot gắn bean
 *       {@link CommonErrorHandler} này vào container factory mặc định.</li>
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
@Import(EventConsumerConfiguration.class)
@EnableConfigurationProperties(PaymentEventConsumerConfig.RetryProperties.class)
public class PaymentEventConsumerConfig {

    public static final String PAYMENT_EVENTS = "payment-events";
    public static final String GROUP_ID = "order-service";
    public static final int PARTITIONS = 3;

    /** {@code app.consumer.retry.*}: số lần thử tối đa (tính cả lần đầu) và khoảng chờ giữa hai lần. */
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
    NewTopic paymentEventsTopic() {
        return TopicBuilder.name(PAYMENT_EVENTS).partitions(PARTITIONS).replicas(1).build();
    }

    @Bean
    NewTopic paymentEventsDeadLetterTopic() {
        return TopicBuilder.name(ConsumerErrorHandlers.deadLetterTopic(PAYMENT_EVENTS, GROUP_ID))
                .partitions(PARTITIONS).replicas(1).build();
    }

    @Bean
    CommonErrorHandler paymentEventsErrorHandler(ConsumerErrorHandlers handlers, RetryProperties retry) {
        return handlers.create(GROUP_ID, retry.interval(), retry.maxAttempts());
    }
}
