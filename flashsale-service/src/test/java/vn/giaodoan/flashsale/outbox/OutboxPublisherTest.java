package vn.giaodoan.flashsale.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.flashsale.support.KafkaTestSupport.Message;
import vn.giaodoan.flashsale.support.LogCapture;
import vn.giaodoan.flashsale.support.OutboxFixtures;
import vn.giaodoan.flashsale.support.OutboxKafkaIntegrationTest;

/**
 * Một lượt phát với Kafka 4.3.1 thật (tính năng 014, T074; US3-1, US3-4, US3-5, US3-8; FR-301, FR-304, FR-307): khóa =
 * {@code aggregate_id}, giá trị tương đương {@code payload} (so cây JSON vì JSONB chuẩn hóa thứ tự khóa), {@code SENT} kèm
 * {@code sent_at}, phát lại khi đánh {@code SENT} lỗi, đúng thứ tự trong cùng khóa.
 */
class OutboxPublisherTest extends OutboxKafkaIntegrationTest {

    @Autowired
    private OutboxRelay relay;

    private OutboxFixtures outbox;

    @BeforeEach
    void fixtures() {
        outbox = new OutboxFixtures(jdbc);
    }

    @AfterEach
    void clearHook() {
        relay.setMarkSentHook(null);
    }

    private List<Message> messagesFor(String key, int expected) {
        return readEvents(Duration.ofSeconds(15),
                all -> all.stream().filter(m -> key.equals(m.key())).count() >= expected)
                .stream().filter(m -> key.equals(m.key())).toList();
    }

    private void assertPublished(String key, UUID id) {
        assertThat(messagesFor(key, 1)).singleElement().satisfies(message -> {
            JsonNode value = JSON.readTree(message.value());
            assertThat(value).isEqualTo(JSON.readTree(jdbc.queryForObject(
                    "SELECT payload::text FROM outbox_events WHERE id = ?", String.class, id)));
            assertThat(value.get("eventId").asString()).isEqualTo(id.toString());
        });
        Map<String, Object> row = outbox.row(id);
        assertThat(row.get("status")).isEqualTo("SENT");
        assertThat(row.get("sent_at")).isNotNull();
        assertThat(outbox.retryCount(id)).isZero();
        assertThat(row.get("last_error")).isNull();
    }

    @Test
    void aPendingRowIsPublishedWithItsAggregateIdAsKeyThenMarkedSent() {
        String key = OutboxFixtures.newKey();
        UUID id = outbox.insertReserved(key);

        assertThat(relay.runOnce().sent()).isEqualTo(1);

        assertPublished(key, id);
    }

    /** Dòng tổng kết của lượt phát (US3-9, FR-308); số dòng lỗi khác 0 ở {@link OutboxPublisherMessageErrorTest}. */
    @Test
    void aRoundReportsHowManyRowsWerePublished() {
        for (int i = 0; i < 3; i++) {
            outbox.insertReserved(OutboxFixtures.newKey());
        }
        try (LogCapture logs = new LogCapture()) {
            assertThat(relay.runOnce().sent()).isEqualTo(3);

            assertThat(logs.text().lines().filter(line -> line.contains("Lượt phát outbox"))).singleElement().asString()
                    .startsWith("INFO").endsWith("Lượt phát outbox: 3 dòng được chọn, 3 đã phát, 0 lỗi tạm thời, "
                            + "0 lỗi thông điệp, 0 chưa gửi");
            logs.assertNoPayload();
        }
    }

    @Test
    void anOldSessionStartedRowIsPublishedLikeAnyOther() {
        String key = OutboxFixtures.newKey();
        UUID id = outbox.insertSessionStarted(key);

        assertThat(relay.runOnce().sent()).isEqualTo(1);

        assertPublished(key, id);
    }

    @Test
    void rowsOfOneKeyArePublishedOnePerRoundInCreationOrderOnOnePartition() {
        String key = OutboxFixtures.newKey();
        List<UUID> ids = List.of(outbox.insertReserved(key), outbox.insertReserved(key), outbox.insertReserved(key));

        relay.runOnce();
        assertThat(ids).extracting(outbox::status).containsExactly("SENT", "PENDING", "PENDING");
        relay.runOnce();
        assertThat(ids).extracting(outbox::status).containsExactly("SENT", "SENT", "PENDING");
        relay.runOnce();
        assertThat(ids).extracting(outbox::status).containsOnly("SENT");

        List<Message> messages = messagesFor(key, 3);
        assertThat(messages).extracting(m -> JSON.readTree(m.value()).get("eventId").asString())
                .containsExactlyElementsOf(ids.stream().map(UUID::toString).toList());
        assertThat(messages).extracting(Message::partition).containsOnly(messages.get(0).partition());
    }

    @Test
    void oneRoundTakesAtMostTheBatchSizeOldestFirst() {
        List<UUID> ids = IntStream.range(0, 55).mapToObj(i -> outbox.insertReserved(OutboxFixtures.newKey())).toList();

        assertThat(relay.runOnce().sent()).isEqualTo(50);

        assertThat(ids.subList(0, 50)).extracting(outbox::status).containsOnly("SENT");
        assertThat(ids.subList(50, 55)).extracting(outbox::status).containsOnly("PENDING");
    }

    @Test
    void whenMarkingSentFailsTheRoundRollsBackAndTheNextRoundPublishesAgain() {
        String key = OutboxFixtures.newKey();
        UUID id = outbox.insertReserved(key);
        AtomicBoolean failOnce = new AtomicBoolean(true);
        relay.setMarkSentHook(eventId -> {
            if (failOnce.getAndSet(false)) {
                throw new IllegalStateException("đánh SENT lỗi (chèn trong test)");
            }
        });

        assertThatThrownBy(relay::runOnce).isInstanceOf(IllegalStateException.class);
        assertThat(outbox.status(id)).isEqualTo("PENDING");

        relay.runOnce();

        assertThat(outbox.status(id)).isEqualTo("SENT");
        // giao ít nhất một lần: Kafka đã nhận ở lượt đầu nên có hai bản của cùng sự kiện
        assertThat(messagesFor(key, 2)).hasSize(2)
                .allSatisfy(m -> assertThat(JSON.readTree(m.value()).get("eventId").asString())
                        .isEqualTo(id.toString()));
    }
}
