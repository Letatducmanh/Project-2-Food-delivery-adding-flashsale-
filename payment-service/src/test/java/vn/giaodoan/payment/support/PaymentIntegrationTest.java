package vn.giaodoan.payment.support;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

/**
 * Lớp cơ sở cho test tích hợp của payment-service: ngữ cảnh Spring thật với PostgreSQL 16 và Kafka 4.3.1 (cùng image với
 * Docker Compose) qua Testcontainers, dùng chung cả JVM test (Ryuk dọn khi thoát); cần Docker đang chạy (research.md D143).
 * Eureka tắt ở profile test. Trước mỗi test xóa {@code payments} và {@code processed_events}.
 *
 * <p>Lớp test cần tạm dừng Kafka KHÔNG được dừng container chung ở đây: phải dùng container Kafka riêng của lớp đó.
 */
@SpringBootTest(properties = "management.server.port=0")
@ActiveProfiles("test")
public abstract class PaymentIntegrationTest {

    /** Phân tích JSON trong test (Jackson 3, gói {@code tools.jackson}). */
    protected static final JsonMapper JSON = JsonMapper.builder().build();

    /** Mỗi context Spring được giữ lại trong bộ đệm có pool riêng: mặc định 100 kết nối của PostgreSQL không đủ. */
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16")
            .withCommand("postgres", "-c", "fsync=off", "-c", "max_connections=400");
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
        // refunds TRƯỚC payments: fk_refunds_payment không có ON DELETE CASCADE (011, research.md D159, D160)
        jdbc.update("DELETE FROM refunds");
        jdbc.update("DELETE FROM payments");
        jdbc.update("DELETE FROM vnpay_ipn_logs");
        jdbc.update("DELETE FROM outbox_events");
        jdbc.update("DELETE FROM processed_events");
    }
}
