package vn.giaodoan.order.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.support.LoggingProducerListener;
import org.springframework.kafka.support.ProducerListener;

/**
 * Nhật ký lỗi gửi của Spring Kafka không in khóa và nội dung thông điệp (tính năng 015, research.md D231; FR-403): bean
 * mặc định của Spring Boot in nội dung mỗi khi gửi lỗi, mà từ 015 bản ghi vào topic thông điệp hỏng của
 * {@code flashsale-events} có tên, điện thoại và địa chỉ người nhận. Chỉ đổi nhật ký, không đổi hành vi gửi.
 */
@Configuration(proxyBeanMethods = false)
public class KafkaProducerConfig {

    @Bean
    ProducerListener<Object, Object> kafkaProducerListener() {
        LoggingProducerListener<Object, Object> listener = new LoggingProducerListener<>();
        listener.setIncludeContents(false);
        return listener;
    }
}
