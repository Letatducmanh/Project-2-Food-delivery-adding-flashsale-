package vn.giaodoan.flashsale.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import vn.giaodoan.flashsale.outbox.OutboxEvent;

/**
 * Khai báo topic {@code flashsale-events} (tính năng 014, research.md D215; FR-306): 3 partition (giữ thứ tự theo khóa =
 * {@code aggregate_id}), hệ số sao chép 1 (một broker dev). KafkaAdmin tạo khi chưa có, bỏ qua khi đã có. order-service (015)
 * khai báo cùng cấu hình, để cách tạo không phụ thuộc thứ tự khởi động (broker tự tạo thì chỉ có 1 partition).
 */
@Configuration(proxyBeanMethods = false)
public class KafkaTopicConfig {

    @Bean
    NewTopic flashSaleEventsTopic() {
        return TopicBuilder.name(OutboxEvent.SESSION_EVENTS_TOPIC).partitions(3).replicas(1).build();
    }
}
