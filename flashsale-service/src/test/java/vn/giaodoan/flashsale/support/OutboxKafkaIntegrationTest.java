package vn.giaodoan.flashsale.support;

import java.time.Duration;
import java.util.List;
import java.util.function.Predicate;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.kafka.KafkaContainer;

/**
 * Lớp cơ sở cho test của bộ phát outbox với Kafka 4.3.1 dùng chung ({@link KafkaTestSupport#shared()}), thêm vào
 * PostgreSQL và Redis của {@link FlashSaleIntegrationTest}. Bật tạo topic lúc khởi động (KafkaAdmin tạo {@code flashsale-events}
 * 3 partition). Bộ lập lịch vẫn tắt như profile test: test gọi từng lượt trực tiếp để kết quả xác định (tính năng 014, T072).
 *
 * <p>Topic dùng chung giữa các lớp test nên chỉ so các thông điệp có khóa (mã tổng hợp) do chính test tạo
 * ({@link OutboxFixtures#newKey()} hoặc lượt giữ mua qua API).
 */
@TestPropertySource(properties = "spring.kafka.admin.auto-create=true")
public abstract class OutboxKafkaIntegrationTest extends FlashSaleIntegrationTest {

    protected static final KafkaContainer KAFKA = KafkaTestSupport.shared();

    @DynamicPropertySource
    static void kafka(DynamicPropertyRegistry registry) {
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    protected List<KafkaTestSupport.Message> readEvents(Duration maxWait,
            Predicate<List<KafkaTestSupport.Message>> done) {
        return KafkaTestSupport.read(KAFKA, "flashsale-events", maxWait, done);
    }
}
