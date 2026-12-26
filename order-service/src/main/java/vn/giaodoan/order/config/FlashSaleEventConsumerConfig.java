package vn.giaodoan.order.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.springframework.boot.kafka.autoconfigure.ConcurrentKafkaListenerContainerFactoryConfigurer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

import vn.giaodoan.event.consumer.ConsumerErrorHandlers;
import vn.giaodoan.order.flashsale.FlashSaleDependencyUnavailableException;

/**
 * Bên nhận {@code flashsale-events} của order-service (tính năng 015; research.md D229, D230;
 * contracts/flashsale-events-consumer.md). Factory riêng, nhóm riêng, topic thông điệp hỏng riêng.
 *
 * <p>Bộ xử lý lỗi của factory này KHÔNG được là bean: Spring Boot gắn {@code CommonErrorHandler} vào factory mặc định bằng
 * {@code getIfUnique()}, nên có hai bean thì bên nhận {@code payment-events} mất bộ xử lý lỗi mà không báo gì.
 */
@Configuration(proxyBeanMethods = false)
public class FlashSaleEventConsumerConfig {

    public static final String FLASHSALE_EVENTS = "flashsale-events";
    public static final String GROUP_ID = "order-service-flashsale";
    public static final String CONTAINER_FACTORY = "flashSaleEventsContainerFactory";
    private static final int PARTITIONS = 3;

    @Bean
    NewTopic flashSaleEventsTopic() {
        return TopicBuilder.name(FLASHSALE_EVENTS).partitions(PARTITIONS).replicas(1).build();
    }

    @Bean
    NewTopic flashSaleEventsDeadLetterTopic() {
        return TopicBuilder.name(ConsumerErrorHandlers.deadLetterTopic(FLASHSALE_EVENTS, GROUP_ID))
                .partitions(PARTITIONS).replicas(1).build();
    }

    @Bean(CONTAINER_FACTORY)
    ConcurrentKafkaListenerContainerFactory<Object, Object> flashSaleEventsContainerFactory(
            ConcurrentKafkaListenerContainerFactoryConfigurer configurer,
            ConsumerFactory<Object, Object> consumerFactory, ConsumerErrorHandlers handlers,
            PaymentEventConsumerConfig.RetryProperties retry, FlashSaleOrderProperties properties) {
        ConcurrentKafkaListenerContainerFactory<Object, Object> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        // Giữ ack-mode, auto-startup và các thiết lập spring.kafka.listener.* của Boot
        configurer.configure(factory, consumerFactory);
        factory.setCommonErrorHandler(flashSaleErrorHandler(handlers, retry, properties));
        factory.setConcurrency(properties.consumer().concurrency());
        factory.getContainerProperties().getKafkaConsumerProperties().setProperty(
                ConsumerConfig.MAX_POLL_RECORDS_CONFIG, Integer.toString(properties.consumer().maxPollRecords()));
        return factory;
    }

    /**
     * Thông điệp hỏng vào topic ngay; phụ thuộc tạm thời thử lại không giới hạn (bên nhận tự dừng khi lượt giữ quá hạn);
     * lỗi khác theo {@code app.consumer.retry.*}.
     */
    DefaultErrorHandler flashSaleErrorHandler(ConsumerErrorHandlers handlers,
            PaymentEventConsumerConfig.RetryProperties retry, FlashSaleOrderProperties properties) {
        DefaultErrorHandler handler = handlers.create(GROUP_ID, retry.interval(), retry.maxAttempts());
        FixedBackOff dependencyBackOff = new FixedBackOff(
                properties.consumer().dependencyRetryInterval().toMillis(), FixedBackOff.UNLIMITED_ATTEMPTS);
        // null: dùng khoảng chờ và số lần mặc định của bộ xử lý
        handler.setBackOffFunction((record, exception) ->
                exception instanceof FlashSaleDependencyUnavailableException ? dependencyBackOff : null);
        return handler;
    }
}
