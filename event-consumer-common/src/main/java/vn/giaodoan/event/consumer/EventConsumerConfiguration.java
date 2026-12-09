package vn.giaodoan.event.consumer;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaOperations;
import tools.jackson.databind.json.JsonMapper;

/**
 * Cấu hình của thư viện; service dùng bằng {@code @Import(EventConsumerConfiguration.class)} (không dùng tự cấu hình ẩn,
 * research.md D136). Khai báo BA bean riêng: {@link ProcessedEventStore} phải là bean riêng để
 * {@code @Transactional(MANDATORY)} của nó chạy qua proxy (đột biến M2 và ca "gọi ngoài giao dịch" dựa vào đó).
 */
@Configuration(proxyBeanMethods = false)
public class EventConsumerConfiguration {

    @Bean
    ProcessedEventStore processedEventStore(JdbcTemplate jdbc) {
        return new ProcessedEventStore(jdbc);
    }

    /** Dùng {@link JsonMapper} của service nếu có (Boot dựng khi có web), không thì một bản mặc định. */
    @Bean
    IdempotentEventProcessor idempotentEventProcessor(ProcessedEventStore store, ObjectProvider<JsonMapper> mapper) {
        return new IdempotentEventProcessor(store, mapper.getIfAvailable(() -> JsonMapper.builder().build()));
    }

    @Bean
    ConsumerErrorHandlers consumerErrorHandlers(KafkaOperations<?, ?> kafkaTemplate) {
        return new ConsumerErrorHandlers(kafkaTemplate);
    }
}
