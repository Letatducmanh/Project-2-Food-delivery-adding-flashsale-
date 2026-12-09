package vn.giaodoan.event.consumer.support;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;
import vn.giaodoan.event.consumer.EventConsumerConfiguration;

/**
 * Ứng dụng Spring Boot chỉ dùng trong test của thư viện {@code event-consumer-common} (thư viện không có {@code main}).
 * Tự cấu hình của Boot dựng {@code DataSource}, {@code JdbcTemplate}, bộ quản lý giao dịch và {@code KafkaTemplate}, như ở
 * một service thật dùng thư viện; thư viện được nạp bằng {@code @Import} như ở service thật (tasks.md T017).
 */
@SpringBootApplication
@Import(EventConsumerConfiguration.class)
public class ConsumerTestApplication {
}
