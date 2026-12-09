package vn.giaodoan.order.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/**
 * Khai báo topic {@code order-events} (research.md D131): 3 partition (giữ thứ tự theo khóa = mã đơn, đủ cho 3 bản bên nhận
 * song song), hệ số sao chép 1 (một broker dev). KafkaAdmin tạo khi chưa có, bỏ qua khi đã có. payment-service khai báo
 * cùng cấu hình, để cách tạo không phụ thuộc thứ tự khởi động (broker tự tạo thì chỉ có 1 partition).
 */
@Configuration(proxyBeanMethods = false)
public class KafkaTopicConfig {

    public static final String ORDER_EVENTS = "order-events";

    @Bean
    NewTopic orderEventsTopic() {
        return TopicBuilder.name(ORDER_EVENTS).partitions(3).replicas(1).build();
    }
}
