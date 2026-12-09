package vn.giaodoan.order.outbox;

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
import vn.giaodoan.order.support.KafkaTestSupport;
import vn.giaodoan.order.support.KafkaTestSupport.Message;
import vn.giaodoan.order.support.OrderIntegrationTest;
import vn.giaodoan.order.support.OutboxFixtures;

/**
 * Kafka tạm ngừng thì sự kiện không mất (US1 kịch bản 3, 4; FR-003, FR-005; SC-002): mất kết nối KHÔNG tăng
 * {@code retry_count}, không đánh {@code SENT}, không đẩy tới {@code FAILED}; Kafka trở lại thì mọi dòng được phát. Kafka
 * ngừng được giả lập bằng {@code docker pause} trên container Kafka RIÊNG của lớp này (không đụng container dùng chung).
 * Là test mục tiêu của đột biến M3 (đánh {@code SENT} không chờ xác nhận) và M4 (coi lỗi tạm thời là lỗi thông điệp).
 */
@TestPropertySource(properties = "spring.kafka.admin.auto-create=true")
class OutboxPublisherKafkaDownTest extends OrderIntegrationTest {

    private static final KafkaContainer OWN_KAFKA = KafkaTestSupport.newContainer();

    @DynamicPropertySource
    static void kafka(DynamicPropertyRegistry registry) {
        registry.add("spring.kafka.bootstrap-servers", OWN_KAFKA::getBootstrapServers);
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

    private Map<String, Object> row(UUID id) {
        return jdbc.queryForMap("SELECT status, retry_count, last_error FROM outbox_events WHERE id = ?", id);
    }

    private void assertUntouchedPending(UUID id) {
        Map<String, Object> row = row(id);
        assertThat(row.get("status")).as("status của " + id).isEqualTo("PENDING");
        assertThat(((Number) row.get("retry_count")).intValue()).as("retry_count của " + id).isZero();
        assertThat(row.get("last_error")).as("last_error của " + id).isNull();
    }

    /** Chạy lượt tới khi không còn dòng PENDING nào, tối đa {@code max}. */
    private void runUntilAllSent(Duration max) {
        long deadline = System.nanoTime() + max.toNanos();
        while (System.nanoTime() < deadline) {
            relay.runOnce();
            Integer pending = jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE status <> 'SENT'",
                    Integer.class);
            if (pending == 0) {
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
            ids.add(outbox.insert(orderId, "OrderCreated"));
        }

        for (int round = 1; round <= 12; round++) {
            long start = System.nanoTime();
            relay.runOnce();
            Duration took = Duration.ofNanos(System.nanoTime() - start);
            assertThat(took).as("thời gian lượt " + round + " khi Kafka ngừng").isLessThan(Duration.ofSeconds(15));
            ids.forEach(this::assertUntouchedPending);
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE status IN ('SENT', 'FAILED')",
                Integer.class)).isZero();

        resumeKafkaNow();
        long resumedAt = System.nanoTime();
        runUntilAllSent(Duration.ofSeconds(30));
        Duration tookToRecover = Duration.ofNanos(System.nanoTime() - resumedAt);

        assertThat(ids).allSatisfy(id -> assertThat(outbox.status(id)).isEqualTo("SENT"));
        assertThat(tookToRecover).isLessThan(Duration.ofSeconds(30));
        Set<String> wanted = Set.copyOf(orders);
        List<Message> messages = KafkaTestSupport.read(OWN_KAFKA, "order-events", Duration.ofSeconds(15),
                all -> all.stream().filter(m -> wanted.contains(m.key())).count() >= 5);
        assertThat(messages.stream().map(Message::key).filter(wanted::contains).collect(Collectors.toSet()))
                .containsExactlyInAnyOrderElementsOf(wanted);
        System.out.println("[010] Kafka trở lại: mọi dòng SENT sau " + tookToRecover.toMillis() + " ms");
    }

    @Test
    void aRowAddedAfterKafkaGoesDownIsNotMarkedSentEvenWhenMetadataIsAlreadyKnown() {
        // Lượt đầu khi Kafka chạy: client đã có metadata, nên khi Kafka ngừng, send trả về ngay và chỉ lỗi khi hết giờ
        UUID before = outbox.insert(OutboxFixtures.newOrderId(), "OrderCreated");
        runUntilAllSent(Duration.ofSeconds(30));
        assertThat(outbox.status(before)).isEqualTo("SENT");

        pauseKafka();
        String orderId = OutboxFixtures.newOrderId();
        UUID after = outbox.insert(orderId, "OrderCreated");
        relay.runOnce();
        relay.runOnce();

        assertUntouchedPending(after);

        resumeKafkaNow();
        runUntilAllSent(Duration.ofSeconds(30));
        assertThat(outbox.status(after)).isEqualTo("SENT");
        assertThat(KafkaTestSupport.read(OWN_KAFKA, "order-events", Duration.ofSeconds(15),
                all -> all.stream().anyMatch(m -> orderId.equals(m.key()))))
                .anyMatch(m -> orderId.equals(m.key()));
    }
}
