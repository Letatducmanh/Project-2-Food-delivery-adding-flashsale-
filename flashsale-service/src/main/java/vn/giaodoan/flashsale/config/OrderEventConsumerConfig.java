package vn.giaodoan.flashsale.config;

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
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

import vn.giaodoan.event.consumer.ConsumerErrorHandlers;
import vn.giaodoan.event.consumer.EventConsumerConfiguration;
import vn.giaodoan.flashsale.release.DependencyUnavailableException;

/**
 * Bên nhận {@code order-events} của flashsale-service (tính năng 015; research.md D232;
 * contracts/order-events-delta.md).
 *
 * <ul>
 *   <li>Nạp khung Idempotent Consumer dùng chung ({@link EventConsumerConfiguration}).</li>
 *   <li>Khai báo {@code order-events} (3 partition, như order-service, để topic không bị Kafka tự tạo với 1 partition nếu
 *       bên nhận chạy trước) và topic thông điệp hỏng {@code order-events.flashsale-service.DLT}.</li>
 *   <li>Bộ xử lý lỗi: thử lại theo {@code app.consumer.retry.*}, thông điệp sai vào DLT ngay; riêng Redis hoặc cơ sở dữ
 *       liệu không dùng được ({@link DependencyUnavailableException}) thì chờ
 *       {@code app.flashsale.order-events.dependency-retry-interval} và thử lại không giới hạn (D232, D244). Service chỉ có
 *       một bên nhận nên Spring Boot gắn bean {@link CommonErrorHandler} này vào container factory mặc định.</li>
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
@Import(EventConsumerConfiguration.class)
@EnableConfigurationProperties(OrderEventConsumerConfig.RetryProperties.class)
public class OrderEventConsumerConfig {

    public static final String ORDER_EVENTS = "order-events";
    public static final String GROUP_ID = "flashsale-service";
    private static final int PARTITIONS = 3;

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
    NewTopic orderEventsTopic() {
        return TopicBuilder.name(ORDER_EVENTS).partitions(PARTITIONS).replicas(1).build();
    }

    @Bean
    NewTopic orderEventsDeadLetterTopic() {
        return TopicBuilder.name(ConsumerErrorHandlers.deadLetterTopic(ORDER_EVENTS, GROUP_ID))
                .partitions(PARTITIONS).replicas(1).build();
    }

    @Bean
    public CommonErrorHandler orderEventsErrorHandler(ConsumerErrorHandlers handlers, RetryProperties retry,
            OrderEventRetryProperties dependency) {
        DefaultErrorHandler handler = handlers.create(GROUP_ID, retry.interval(), retry.maxAttempts());
        FixedBackOff dependencyBackOff = new FixedBackOff(dependency.dependencyRetryInterval().toMillis(),
                FixedBackOff.UNLIMITED_ATTEMPTS);
        // null: dùng khoảng chờ và số lần mặc định của bộ xử lý. Đổi loại lỗi thì bộ đếm được tạo lại (mặc định của
        // spring-kafka)
        handler.setBackOffFunction((record, exception) ->
                exception instanceof DependencyUnavailableException ? dependencyBackOff : null);
        return handler;
    }
}
