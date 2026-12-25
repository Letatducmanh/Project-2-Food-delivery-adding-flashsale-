package vn.giaodoan.flashsale.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import vn.giaodoan.flashsale.support.KafkaTestSupport.Message;
import vn.giaodoan.flashsale.support.LogCapture;
import vn.giaodoan.flashsale.support.OutboxFixtures;
import vn.giaodoan.flashsale.support.OutboxKafkaIntegrationTest;

/**
 * Lỗi của chính thông điệp và nhật ký của bộ phát (tính năng 014, T075; US3-3, US3-9; FR-113, FR-302, FR-304, FR-308,
 * SC-009). {@code max.request.size=2048} nên dòng có đệm bị Kafka client từ chối bằng {@code RecordTooLargeException}. Quét
 * mọi logger, gồm logger của Spring Kafka.
 */
@TestPropertySource(properties = "spring.kafka.producer.properties.max.request.size=2048")
class OutboxPublisherMessageErrorTest extends OutboxKafkaIntegrationTest {

    /** Câu sửa tay của specs/014-fs-giu-suat/quickstart.md mục 7. */
    private static final String MANUAL_RESET = """
            UPDATE outbox_events SET status = 'PENDING', retry_count = 0
            WHERE id = ? AND status = 'FAILED'""";

    @Autowired
    private OutboxRelay relay;

    @Autowired
    private OutboxRelayRepository repository;

    private OutboxFixtures outbox;
    private LogCapture logs;

    @BeforeEach
    void fixtures() {
        outbox = new OutboxFixtures(jdbc);
        logs = new LogCapture();
    }

    @AfterEach
    void stopCapturing() {
        logs.close();
    }

    private List<Message> messagesFor(String key, int expected, Duration maxWait) {
        return readEvents(maxWait, all -> all.stream().filter(m -> key.equals(m.key())).count() >= expected)
                .stream().filter(m -> key.equals(m.key())).toList();
    }

    @Test
    void aTooLargeMessageFailsAfterTenTriesHoldsItsKeyLetsOthersPassAndCanBeResetByHand() {
        String keyA = OutboxFixtures.newKey();
        String keyB = OutboxFixtures.newKey();
        UUID a1 = outbox.insertReserved(keyA, 4_000);
        UUID a2 = outbox.insertReserved(keyA);
        UUID b1 = outbox.insertReserved(keyB);

        for (int round = 1; round <= 10; round++) {
            relay.runOnce();
            Map<String, Object> row = outbox.row(a1);
            assertThat(outbox.retryCount(a1)).as("retry_count sau lượt %d", round).isEqualTo(round);
            assertThat((String) row.get("last_error")).contains("RecordTooLargeException")
                    .hasSizeLessThanOrEqualTo(500);
            assertThat(row.get("status")).as("status sau lượt %d", round).isEqualTo(round < 10 ? "PENDING" : "FAILED");
            assertThat(outbox.status(b1)).as("khóa khác đi ngay lượt đầu").isEqualTo("SENT");
        }
        relay.runOnce();
        assertThat(outbox.retryCount(a1)).as("FAILED thì không thử nữa").isEqualTo(10);
        assertThat(outbox.status(a2)).as("dòng sau cùng khóa bị giữ").isEqualTo("PENDING");
        assertThat(outbox.retryCount(a2)).isZero();
        assertThat(messagesFor(keyB, 1, Duration.ofSeconds(15))).hasSize(1);

        assertThat(logs.text().lines().filter(line -> line.startsWith("WARN") && line.contains(a1.toString())
                && line.contains("FlashSaleReserved") && line.contains(keyA)
                && line.contains("RecordTooLargeException"))).as("đúng một WARN khi thành FAILED").hasSize(1);
        logs.assertNoPayload();

        jdbc.update("UPDATE outbox_events SET payload = payload - 'padding' WHERE id = ?", a1);
        assertThat(jdbc.update(MANUAL_RESET, a1)).isEqualTo(1);
        relay.runOnce();
        relay.runOnce();
        assertThat(messagesFor(keyA, 2, Duration.ofSeconds(15)))
                .extracting(m -> JSON.readTree(m.value()).get("eventId").asString())
                .containsExactly(a1.toString(), a2.toString());
        assertThat(jdbc.update(MANUAL_RESET, a1)).as("không chạm dòng đã SENT").isZero();
    }

    /** Dòng tổng kết của lượt phát có cả dòng đã phát lẫn dòng lỗi (US3-9, FR-308). */
    @Test
    void aRoundReportsPublishedAndFailedRowsSeparately() {
        outbox.insertReserved(OutboxFixtures.newKey(), 4_000);
        outbox.insertReserved(OutboxFixtures.newKey());
        outbox.insertReserved(OutboxFixtures.newKey());

        relay.runOnce();

        assertThat(logs.text().lines().filter(line -> line.contains("Lượt phát outbox"))).singleElement().asString()
                .startsWith("INFO").endsWith("Lượt phát outbox: 3 dòng được chọn, 2 đã phát, 0 lỗi tạm thời, "
                        + "1 lỗi thông điệp, 0 chưa gửi");
        logs.assertNoPayload();
    }

    @Test
    void aRoundRefusedByTheDatabaseLogsOnlyTheErrorClass() {
        UUID id = outbox.insertReserved(OutboxFixtures.newKey());
        // vi phạm CHECK: PostgreSQL trả kèm "Failing row contains (...)" gồm cả payload
        jdbc.execute("ALTER TABLE outbox_events ADD CONSTRAINT test_reject_sent CHECK (status <> 'SENT') NOT VALID");
        try {
            new OutboxPublisher(relay, repository).publish();
        } finally {
            jdbc.execute("ALTER TABLE outbox_events DROP CONSTRAINT test_reject_sent");
        }

        assertThat(outbox.status(id)).isEqualTo("PENDING");
        assertThat(logs.text()).contains("Lượt phát outbox lỗi").contains("DataIntegrityViolationException")
                .doesNotContain("Failing row");
        logs.assertNoPayload();
    }

    @Test
    void theHeldReportNamesTheKeysAndNothingElse() {
        String key = OutboxFixtures.newKey();
        UUID failed = outbox.insertReserved(key);
        outbox.insertReserved(key);
        jdbc.update("UPDATE outbox_events SET status = 'FAILED', retry_count = 10 WHERE id = ?", failed);

        new OutboxPublisher(relay, repository).reportHeld();

        assertThat(logs.text().lines().filter(line -> line.startsWith("WARN") && line.contains(key)
                && line.contains("1 mã tổng hợp") && line.contains("1 sự kiện PENDING"))).hasSize(1);
        logs.assertNoPayload();
    }
}
