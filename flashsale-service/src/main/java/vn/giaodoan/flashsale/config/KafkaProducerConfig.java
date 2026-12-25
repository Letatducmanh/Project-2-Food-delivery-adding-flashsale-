package vn.giaodoan.flashsale.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.support.LoggingProducerListener;
import org.springframework.kafka.support.ProducerListener;

/**
 * Nhật ký lỗi gửi của Spring Kafka không in khóa và nội dung thông điệp (tính năng 014, research.md D215; FR-113, FR-308):
 * bean mặc định của Spring Boot in 100 ký tự đầu của payload mỗi khi gửi lỗi, kể cả lúc Kafka ngừng, mà payload của
 * {@code FlashSaleReserved} có tên, điện thoại và địa chỉ người nhận.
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
