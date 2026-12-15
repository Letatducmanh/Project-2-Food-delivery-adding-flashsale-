package vn.giaodoan.payment.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.kafka.KafkaContainer;
import vn.giaodoan.payment.support.KafkaTestSupport;
import vn.giaodoan.payment.support.KafkaTestSupport.Message;
import vn.giaodoan.payment.support.OutboxFixtures;
import vn.giaodoan.payment.support.PaymentIntegrationTest;

/**
 * Kafka tạm ngừng thì sự kiện không mất (FR-140, SC-002 của 010): mất kết nối KHÔNG tăng {@code retry_count}, không đánh
 * {@code SENT}, không đẩy tới {@code FAILED}; Kafka trở lại thì mọi dòng được phát. Kafka ngừng được giả lập bằng
 * {@code docker pause} trên container Kafka RIÊNG của lớp này; container {@code PaymentIntegrationTest.KAFKA} dùng chung
 * không bao giờ bị tạm dừng. Chỉ bộ tạo thông điệp (producer) trỏ tới container riêng ({@code spring.kafka.producer.*}); bên
 * nhận {@code order-events} vẫn đọc container chung.
 */
@TestPropertySource(properties = {"app.outbox.publisher.enabled=false", "spring.kafka.admin.auto-create=true"})
class PaymentOutboxPublisherKafkaDownTest extends PaymentIntegrationTest {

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

    private void pauseKafka() {
        KafkaTestSupport.pause(OWN_KAFKA);
        paused = true;
    }

    private void resumeKafkaNow() {
        KafkaTestSupport.unpause(OWN_KAFKA);
        paused = false;
    }

    private void assertUntouchedPending(UUID id) {
        Map<String, Object> row = jdbc.queryForMap("SELECT status, retry_count, last_error FROM outbox_events WHERE id = ?",
                id);
        assertThat(row.get("status")).as("status của " + id).isEqualTo("PENDING");
        assertThat(((Number) row.get("retry_count")).intValue()).as("retry_count của " + id).isZero();
        assertThat(row.get("last_error")).as("last_error của " + id).isNull();
    }

    private void runUntilAllSent(Duration max) {
        long deadline = System.nanoTime() + max.toNanos();
        while (System.nanoTime() < deadline) {
            relay.runOnce();
            Integer notSent = jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE status <> 'SENT'",
                    Integer.class);
            if (notSent == 0) {
                return;
            }
        }
    }

    @Test
    void whileKafkaIsDownRowsStayPendingWithoutRetriesAndAreAllPublishedWhenItComesBack() {
        pauseKafka();
        List<String> orders = new ArrayList<>();
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            String orderId = OutboxFixtures.newOrderId();
            orders.add(orderId);
            ids.add(outbox.insert(orderId, "PaymentCompleted"));
        }

        for (int round = 1; round <= 8; round++) {
            long start = System.nanoTime();
            relay.runOnce();
            assertThat(Duration.ofNanos(System.nanoTime() - start)).as("thời gian lượt " + round + " khi Kafka ngừng")
                    .isLessThan(Duration.ofSeconds(15));
            ids.forEach(this::assertUntouchedPending);
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE status IN ('SENT', 'FAILED')",
                Integer.class)).isZero();

        resumeKafkaNow();
        runUntilAllSent(Duration.ofSeconds(30));

        assertThat(ids).allSatisfy(id -> assertThat(outbox.status(id)).isEqualTo("SENT"));
        Set<String> wanted = Set.copyOf(orders);
        List<Message> messages = KafkaTestSupport.read(OWN_KAFKA, "payment-events", Duration.ofSeconds(15),
                all -> all.stream().filter(m -> wanted.contains(m.key())).count() >= 5);
        assertThat(messages.stream().map(Message::key).filter(wanted::contains).collect(Collectors.toSet()))
                .containsExactlyInAnyOrderElementsOf(wanted);
    }

    @Test
    void aRowAddedAfterKafkaGoesDownIsNotMarkedSentEvenWhenMetadataIsAlreadyKnown() {
        // Lượt đầu khi Kafka chạy: client đã có metadata, nên khi Kafka ngừng send trả về ngay và chỉ lỗi khi hết giờ
        UUID before = outbox.insert(OutboxFixtures.newOrderId(), "PaymentCompleted");
        runUntilAllSent(Duration.ofSeconds(30));
        assertThat(outbox.status(before)).isEqualTo("SENT");

        pauseKafka();
        String orderId = OutboxFixtures.newOrderId();
        UUID after = outbox.insert(orderId, "PaymentCompleted");
        relay.runOnce();
        relay.runOnce();

        assertUntouchedPending(after);

        resumeKafkaNow();
        runUntilAllSent(Duration.ofSeconds(30));
        assertThat(outbox.status(after)).isEqualTo("SENT");
        assertThat(KafkaTestSupport.read(OWN_KAFKA, "payment-events", Duration.ofSeconds(15),
                all -> all.stream().anyMatch(m -> orderId.equals(m.key())))).anyMatch(m -> orderId.equals(m.key()));
    }
}
