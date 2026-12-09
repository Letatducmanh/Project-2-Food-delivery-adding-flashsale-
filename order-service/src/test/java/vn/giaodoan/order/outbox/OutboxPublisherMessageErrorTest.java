package vn.giaodoan.order.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.TestPropertySource;
import org.apache.kafka.common.errors.RecordTooLargeException;
import vn.giaodoan.order.support.KafkaTestSupport.Message;
import vn.giaodoan.order.support.OutboxFixtures;
import vn.giaodoan.order.support.OutboxKafkaIntegrationTest;

/**
 * Lỗi do chính thông điệp (US1 kịch bản 6; FR-004, FR-006, FR-009; SC-011; research.md D143): lớp đặt
 * {@code max.request.size=1024}, nên dòng có {@code payload} lớn hơn bị Kafka client từ chối bằng
 * {@link RecordTooLargeException} (không phải lỗi tạm thời). Mỗi lượt tăng {@code retry_count}; tới {@code max-retries} (10)
 * thì {@code FAILED}; các dòng sau của cùng đơn bị giữ, đơn khác vẫn đi; sửa tay theo quickstart.md mục 6 thì đơn đi tiếp
 * đúng thứ tự.
 */
@ExtendWith(OutputCaptureExtension.class)
@TestPropertySource(properties = "spring.kafka.producer.properties.max.request.size=1024")
class OutboxPublisherMessageErrorTest extends OutboxKafkaIntegrationTest {

    /** Câu sửa tay của quickstart.md mục 6, giữ nguyên điều kiện an toàn {@code AND status = 'FAILED'}. */
    private static final String MANUAL_RESET = """
            UPDATE outbox_events
            SET status = 'PENDING', retry_count = 0
            WHERE id = ? AND status = 'FAILED'""";

    @Autowired
    OutboxRelay relay;

    private OutboxFixtures outbox;

    @BeforeEach
    void fixtures() {
        outbox = new OutboxFixtures(jdbc);
    }

    private Map<String, Object> row(UUID id) {
        return jdbc.queryForMap("SELECT status, retry_count, last_error FROM outbox_events WHERE id = ?", id);
    }

    private List<Message> messagesFor(String orderId, int expected, Duration maxWait) {
        return readOrderEvents(maxWait, all -> all.stream().filter(m -> orderId.equals(m.key())).count() >= expected)
                .stream().filter(m -> orderId.equals(m.key())).toList();
    }

    @Test
    void aTooLargeMessageCountsRetriesUntilFailedHoldsLaterEventsOfItsOrderAndCanBeResetByHand(CapturedOutput output) {
        String orderA = OutboxFixtures.newOrderId();
        String orderB = OutboxFixtures.newOrderId();
        UUID a1 = outbox.insert(orderA, "OrderCreated", 2_000);
        UUID a2 = outbox.insert(orderA, "OrderConfirmed");
        UUID b1 = outbox.insert(orderB, "OrderCreated");

        for (int round = 1; round <= 10; round++) {
            relay.runOnce();
            Map<String, Object> a1Row = row(a1);
            assertThat(((Number) a1Row.get("retry_count")).intValue()).as("retry_count của A1 sau lượt " + round)
                    .isEqualTo(round);
            String lastError = (String) a1Row.get("last_error");
            assertThat(lastError).contains("RecordTooLargeException").hasSizeLessThanOrEqualTo(500);
            assertThat(a1Row.get("status")).as("status của A1 sau lượt " + round)
                    .isEqualTo(round < 10 ? "PENDING" : "FAILED");
            assertThat(outbox.status(a2)).isEqualTo("PENDING");
            assertThat(outbox.retryCount(a2)).isZero();
            if (round == 1) {
                assertThat(outbox.status(b1)).as("đơn khác lên topic ngay lượt đầu").isEqualTo("SENT");
            }
        }

        relay.runOnce();
        Map<String, Object> afterEleventh = row(a1);
        assertThat(afterEleventh.get("status")).isEqualTo("FAILED");
        assertThat(((Number) afterEleventh.get("retry_count")).intValue()).isEqualTo(10);
        assertThat(outbox.status(a2)).isEqualTo("PENDING");
        assertThat(outbox.retryCount(a2)).isZero();

        assertThat(messagesFor(orderB, 1, Duration.ofSeconds(15))).hasSize(1);
        assertThat(messagesFor(orderA, 1, Duration.ofSeconds(3))).as("đơn A chưa có gì trên topic").isEmpty();

        // FR-009: một dòng WARN khi A1 thành FAILED, có mã dòng, loại sự kiện và mã đơn
        assertThat(output.getAll().lines()
                .filter(line -> line.contains("WARN") && line.contains(a1.toString())
                        && line.contains("OrderCreated") && line.contains(orderA)))
                .hasSize(1);

        // Sửa tay: thay payload của A1 bằng bản nhỏ (chỉ trong test), rồi chạy đúng câu UPDATE của quickstart.md mục 6
        jdbc.update("UPDATE outbox_events SET payload = payload - 'padding' WHERE id = ?", a1);
        assertThat(jdbc.update(MANUAL_RESET, a1)).isEqualTo(1);

        relay.runOnce();
        assertThat(outbox.status(a1)).isEqualTo("SENT");
        assertThat(outbox.status(a2)).isEqualTo("PENDING");
        relay.runOnce();
        assertThat(outbox.status(a2)).isEqualTo("SENT");

        List<Message> forA = messagesFor(orderA, 2, Duration.ofSeconds(15));
        assertThat(forA).extracting(m -> JSON.readTree(m.value()).get("eventId").asString())
                .containsExactly(a1.toString(), a2.toString());

        // Điều kiện an toàn: câu sửa tay không chạm dòng đã SENT
        assertThat(jdbc.update(MANUAL_RESET, a1)).isZero();
        assertThat(outbox.status(a1)).isEqualTo("SENT");
    }
}
