package vn.giaodoan.payment.support;

import java.time.Duration;
import java.util.List;
import java.util.function.Predicate;

import org.springframework.test.context.TestPropertySource;

/**
 * Lớp cơ sở cho test của bộ phát outbox payment-service với Kafka 4.3.1 dùng chung ({@code PaymentIntegrationTest.KAFKA},
 * <b>không</b> tạo container thứ hai). Bật tạo topic lúc khởi động (KafkaAdmin tạo {@code payment-events} 3 partition) và
 * TẮT bộ lập lịch phát, để test gọi từng lượt {@code OutboxRelay.runOnce()} cho kết quả xác định; test cần bộ lập lịch tự
 * bật lại bằng {@code @TestPropertySource} của chính lớp đó. Trước mỗi test {@code outbox_events} đã được dọn
 * ({@code PaymentIntegrationTest.resetState}).
 *
 * <p>Topic dùng chung giữa các lớp test nên chỉ so các thông điệp có khóa (mã đơn) do chính test tạo
 * ({@link OutboxFixtures#newOrderId()}). Test cần dừng Kafka KHÔNG được dừng container chung: dùng container RIÊNG
 * ({@link KafkaTestSupport#newContainer()}).
 */
@TestPropertySource(properties = {"spring.kafka.admin.auto-create=true", "app.outbox.publisher.enabled=false"})
public abstract class PaymentKafkaIntegrationTest extends PaymentIntegrationTest {

    protected List<KafkaTestSupport.Message> readPaymentEvents(Duration maxWait,
            Predicate<List<KafkaTestSupport.Message>> done) {
        return KafkaTestSupport.read(KAFKA, "payment-events", maxWait, done);
    }
}
