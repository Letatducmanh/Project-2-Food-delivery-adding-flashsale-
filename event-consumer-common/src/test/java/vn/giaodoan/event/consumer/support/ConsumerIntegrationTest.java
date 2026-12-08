package vn.giaodoan.event.consumer.support;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Lớp cơ sở cho test tích hợp của thư viện: {@link ConsumerTestApplication} với PostgreSQL 16 và Kafka 4.3.1 thật qua
 * Testcontainers, dùng chung cả JVM test (Ryuk dọn khi thoát); cần Docker đang chạy (research.md D143).
 *
 * <p>Bảng {@code processed_events} (chép nguyên văn từ V1) và bảng hiệu ứng thử {@code test_effects} được tạo bằng script
 * khởi tạo của container ({@code processed-events.sql}), chạy đúng một lần khi container khởi động. Không dùng
 * {@code spring.sql.init}: script đó chạy lại ở mỗi ngữ cảnh Spring mới trên cùng container dùng chung, và câu
 * {@code CREATE TABLE} chép nguyên văn (không có {@code IF NOT EXISTS}) sẽ lỗi ở ngữ cảnh thứ hai.
 *
 * <p>Trước mỗi test xóa {@code processed_events} và {@code test_effects}.
 */
@SpringBootTest(classes = ConsumerTestApplication.class)
public abstract class ConsumerIntegrationTest {

    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer("postgres:16").withInitScript("processed-events.sql");
    protected static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.3.1");

    static {
        POSTGRES.start();
        KAFKA.start();
    }

    @DynamicPropertySource
    static void infrastructure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    @Autowired
    protected JdbcTemplate jdbc;

    @BeforeEach
    protected void resetState() {
        jdbc.update("DELETE FROM processed_events");
        jdbc.update("DELETE FROM test_effects");
    }
}
