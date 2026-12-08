package vn.giaodoan.event.consumer.support;

import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Ứng dụng Spring Boot chỉ dùng trong test của thư viện {@code event-consumer-common} (thư viện không có {@code main}).
 * Tự cấu hình của Boot dựng {@code DataSource}, {@code JdbcTemplate}, bộ quản lý giao dịch và {@code KafkaTemplate}, như ở
 * một service thật dùng thư viện.
 *
 * <p>Chưa có {@code @Import(EventConsumerConfiguration.class)}: lớp đó được tạo ở tasks.md T017, và T017 bổ sung
 * {@code @Import} vào đây.
 */
@SpringBootApplication
public class ConsumerTestApplication {
}
