package vn.giaodoan.payment.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import vn.giaodoan.payment.outbox.OutboxProperties;

/**
 * Bên phát {@code payment-events} của payment-service (tính năng 011, research.md D154): khai báo topic và nạp
 * {@code app.outbox.publisher.*}. 3 partition (giữ thứ tự theo khóa = mã đơn, đủ cho 3 bản bên nhận song song), hệ số sao
 * chép 1 (một broker dev). KafkaAdmin tạo khi chưa có, bỏ qua khi đã có. order-service khai báo cùng cấu hình, để cách tạo
 * không phụ thuộc thứ tự khởi động (broker tự tạo thì chỉ có 1 partition).
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(OutboxProperties.class)
public class KafkaProducerConfig {

    public static final String PAYMENT_EVENTS = "payment-events";

    @Bean
    NewTopic paymentEventsTopic() {
        return TopicBuilder.name(PAYMENT_EVENTS).partitions(3).replicas(1).build();
    }
}
