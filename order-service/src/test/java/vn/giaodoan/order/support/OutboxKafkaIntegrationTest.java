package vn.giaodoan.order.support;

import java.time.Duration;
import java.util.List;
import java.util.function.Predicate;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.kafka.KafkaContainer;

/**
 * Lớp cơ sở cho test của bộ phát outbox với Kafka 4.3.1 dùng chung ({@link KafkaTestSupport#shared()}), thêm vào
 * PostgreSQL và Redis của {@link OrderIntegrationTest}. Bật tạo topic lúc khởi động (KafkaAdmin tạo {@code order-events}
 * 3 partition). Bộ lập lịch vẫn tắt như profile test: test gọi từng lượt trực tiếp để kết quả xác định (research.md D143).
 *
 * <p>Topic dùng chung giữa các lớp test nên chỉ so các thông điệp có khóa (mã đơn) do chính test tạo
 * ({@link OutboxFixtures#newOrderId()} hoặc đơn đặt qua API).
 */
@TestPropertySource(properties = "spring.kafka.admin.auto-create=true")
public abstract class OutboxKafkaIntegrationTest extends OrderIntegrationTest {

    protected static final KafkaContainer KAFKA = KafkaTestSupport.shared();

    @DynamicPropertySource
    static void kafka(DynamicPropertyRegistry registry) {
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    protected List<KafkaTestSupport.Message> readOrderEvents(Duration maxWait,
            Predicate<List<KafkaTestSupport.Message>> done) {
        return KafkaTestSupport.read(KAFKA, "order-events", maxWait, done);
    }
}
