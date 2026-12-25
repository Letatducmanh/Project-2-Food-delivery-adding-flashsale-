package vn.giaodoan.flashsale.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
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
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;
import vn.giaodoan.flashsale.support.KafkaTestSupport;
import vn.giaodoan.flashsale.support.KafkaTestSupport.Message;
import vn.giaodoan.flashsale.support.LogCapture;
import vn.giaodoan.flashsale.support.OutboxFixtures;

/**
 * Kafka ngừng thì không mất sự kiện (tính năng 014, T076; US3-2; FR-303, FR-308, SC-007, SC-009): dòng giữ {@code PENDING},
 * {@code retry_count} không tăng; Kafka trở lại thì phát hết trong 10 giây. {@code max-retries=2} để ba lượt đã đủ thấy lỗi
 * tạm thời KHÔNG được tính. Test mục tiêu của đột biến P1 và P2. Kafka ngừng bằng {@code docker pause} trên container riêng
 * của test.
 */
@TestPropertySource(properties = {"spring.kafka.admin.auto-create=true", "app.outbox.publisher.max-retries=2"})
class OutboxPublisherKafkaDownTest extends FlashSaleIntegrationTest {

    private static final KafkaContainer KAFKA = KafkaTestSupport.pausable();

    @DynamicPropertySource
    static void kafka(DynamicPropertyRegistry registry) {
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    @Autowired
    private OutboxRelay relay;

    private OutboxFixtures outbox;
    private boolean paused;

    @BeforeEach
    void fixtures() {
        outbox = new OutboxFixtures(jdbc);
    }

    @AfterEach
    void resumeKafka() {
        if (paused) {
            KafkaTestSupport.unpause(KAFKA);
            paused = false;
        }
    }

    private void pauseKafka() {
        KafkaTestSupport.pause(KAFKA);
        paused = true;
    }

    private void assertUntouchedPending(UUID id) {
        Map<String, Object> row = outbox.row(id);
        assertThat(row.get("status")).isEqualTo("PENDING");
        assertThat(outbox.retryCount(id)).as("retry_count").isZero();
        assertThat(row.get("last_error")).isNull();
    }

    /** Chạy lượt với nhịp 1 giây như bộ lập lịch, tới khi không còn dòng chưa {@code SENT}; trả thời gian đã mất. */
    private Duration runUntilAllSent() throws InterruptedException {
        long start = System.nanoTime();
        relay.runOnce();
        while (outbox.unsent() > 0 && System.nanoTime() - start < Duration.ofSeconds(30).toNanos()) {
            Thread.sleep(1_000);
            relay.runOnce();
        }
        return Duration.ofNanos(System.nanoTime() - start);
    }

    @Test
    void rowsStayPendingWithoutRetriesAndAreAllPublishedWithinTenSecondsAfterKafkaReturns() throws Exception {
        // lượt đầu khi Kafka còn chạy: client đã có metadata nên lúc ngừng, send trả về ngay và chỉ lỗi khi hết giờ
        UUID before = outbox.insertReserved(OutboxFixtures.newKey());
        runUntilAllSent();
        assertThat(outbox.status(before)).isEqualTo("SENT");

        List<String> keys = new ArrayList<>();
        List<UUID> ids = new ArrayList<>();
        try (LogCapture logs = new LogCapture()) {
            pauseKafka();
            for (int i = 0; i < 5; i++) {
                keys.add(OutboxFixtures.newKey());
                ids.add(outbox.insertReserved(keys.get(i)));
            }
            for (int round = 1; round <= 3; round++) {
                long start = System.nanoTime();
                OutboxRelay.RelayResult result = relay.runOnce();
                Duration took = Duration.ofNanos(System.nanoTime() - start);
                ids.forEach(this::assertUntouchedPending);
                assertThat(result.temporaryFailures()).as("lượt %d", round).isPositive();
                assertThat(took).isLessThan(Duration.ofSeconds(15));
            }
            assertThat(logs.text()).as("có ghi nhận lỗi tạm thời").contains("lỗi tạm thời");
            assertThat(logs.text().lines().filter(line -> line.contains("Lượt phát outbox")))
                    .as("mỗi lượt một dòng tổng kết, đúng số dòng lỗi").hasSize(3)
                    .allSatisfy(line -> assertThat(line).matches(
                            ".*: 5 dòng được chọn, 0 đã phát, [1-5] lỗi tạm thời, 0 lỗi thông điệp, [0-4] chưa gửi"));
            logs.assertNoPayload();
        }

        resumeKafka();
        Duration recovery = runUntilAllSent();

        System.out.println("[014] Kafka trở lại: mọi dòng SENT sau " + recovery.toMillis() + " ms");
        assertThat(ids).extracting(outbox::status).containsOnly("SENT");
        assertThat(recovery).isLessThan(Duration.ofSeconds(10));
        assertThat(KafkaTestSupport.read(KAFKA, "flashsale-events", Duration.ofSeconds(15),
                all -> all.stream().map(Message::key).toList().containsAll(keys)))
                .extracting(Message::key).containsAll(keys);
    }
}
