package vn.giaodoan.payment.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.kafka.KafkaContainer;
import vn.giaodoan.payment.support.KafkaTestSupport;
import vn.giaodoan.payment.support.OutboxFixtures;
import vn.giaodoan.payment.support.PaymentIntegrationTest;

/**
 * Hành vi của {@code app.outbox.publisher.ack-wait} (FR-112, tasks.md T143): khi Kafka ngừng sau lúc client đã có metadata,
 * lần gửi chỉ báo lỗi sau {@code delivery.timeout.ms} (10 giây). Đặt {@code ack-wait} 2 giây thì lượt phát phải thôi chờ
 * sau khoảng đó, coi là lỗi tạm thời, và dòng giữ nguyên {@code PENDING} không tăng {@code retry_count}. Nếu giới hạn bị
 * đặt cứng 15 giây thì lượt kéo dài tới mốc 10 giây của Kafka và test này đỏ. Dùng container Kafka riêng (bị tạm dừng).
 */
@TestPropertySource(properties = {"app.outbox.publisher.enabled=false", "app.outbox.publisher.ack-wait=2s",
        "spring.kafka.admin.auto-create=true"})
class PaymentOutboxAckWaitTest extends PaymentIntegrationTest {

    private static final KafkaContainer OWN_KAFKA = KafkaTestSupport.newContainer();

    @DynamicPropertySource
    static void ownKafka(DynamicPropertyRegistry registry) {
        registry.add("spring.kafka.producer.bootstrap-servers", OWN_KAFKA::getBootstrapServers);
    }

    @Autowired
    OutboxRelay relay;

    private OutboxFixtures outbox;
    private boolean paused;

    @BeforeEach
    void fixtures() {
        outbox = new OutboxFixtures(jdbc);
    }

    @AfterEach
    void resumeKafka() {
        if (paused) {
            KafkaTestSupport.unpause(OWN_KAFKA);
            paused = false;
        }
    }

    @Test
    void aShortAckWaitEndsTheRoundEarlyAndLeavesTheRowPendingWithoutRetries() {
        // Lượt đầu khi Kafka chạy: client có metadata, nên khi Kafka ngừng send trả về ngay và chỉ lỗi khi hết giờ giao
        UUID before = outbox.insert(OutboxFixtures.newOrderId(), "PaymentCompleted");
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (System.nanoTime() < deadline && !"SENT".equals(outbox.status(before))) {
            relay.runOnce();
        }
        assertThat(outbox.status(before)).isEqualTo("SENT");

        KafkaTestSupport.pause(OWN_KAFKA);
        paused = true;
        UUID after = outbox.insert(OutboxFixtures.newOrderId(), "PaymentCompleted");

        long start = System.nanoTime();
        relay.runOnce();
        Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

        assertThat(elapsed).as("lượt phát khi Kafka ngừng, ack-wait 2 giây")
                .isGreaterThanOrEqualTo(Duration.ofMillis(1500)).isLessThan(Duration.ofSeconds(6));
        Map<String, Object> row = jdbc.queryForMap("SELECT status, retry_count, last_error FROM outbox_events WHERE id = ?",
                after);
        assertThat(row.get("status")).isEqualTo("PENDING");
        assertThat(((Number) row.get("retry_count")).intValue()).isZero();
        assertThat(row.get("last_error")).isNull();
    }
}
