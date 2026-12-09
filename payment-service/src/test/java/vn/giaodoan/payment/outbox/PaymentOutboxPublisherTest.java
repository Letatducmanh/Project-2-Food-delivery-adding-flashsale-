package vn.giaodoan.payment.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.payment.support.KafkaTestSupport.Message;
import vn.giaodoan.payment.support.OutboxFixtures;
import vn.giaodoan.payment.support.PaymentKafkaIntegrationTest;

/**
 * Bộ phát outbox của payment-service với Kafka 4.3.1 thật (research.md D154, FR-140, FR-142; sao mẫu 19 test 010), gọi trực
 * tiếp {@link OutboxRelay#runOnce()}: khóa thông điệp = mã đơn, giá trị tương đương {@code payload}, {@code SENT} kèm
 * {@code sent_at}, mỗi lượt một sự kiện mỗi đơn, thứ tự trong đơn, dòng {@code FAILED} giữ các sự kiện sau của cùng đơn (lỗi
 * của chính thông điệp: lớp đặt {@code max.request.size=1024}), phát lại khi đánh {@code SENT} lỗi, hai bản chạy song song
 * không gửi trùng. Phần Kafka ngừng nằm ở {@code PaymentOutboxPublisherKafkaDownTest} (container Kafka RIÊNG).
 */
@TestPropertySource(properties = "spring.kafka.producer.properties.max.request.size=1024")
class PaymentOutboxPublisherTest extends PaymentKafkaIntegrationTest {

    /** Câu sửa tay của quickstart.md, giữ nguyên điều kiện an toàn {@code AND status = 'FAILED'}. */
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

    @AfterEach
    void clearHook() {
        relay.setMarkSentHook(null);
    }

    private List<Message> messagesFor(String orderId, int expected) {
        return messagesFor(orderId, expected, Duration.ofSeconds(15));
    }

    private List<Message> messagesFor(String orderId, int expected, Duration maxWait) {
        return readPaymentEvents(maxWait, all -> all.stream().filter(m -> orderId.equals(m.key())).count() >= expected)
                .stream().filter(m -> orderId.equals(m.key())).toList();
    }

    private String payloadOf(UUID id) {
        return jdbc.queryForObject("SELECT payload::text FROM outbox_events WHERE id = ?", String.class, id);
    }

    private Map<String, Object> row(UUID id) {
        return jdbc.queryForMap("SELECT status, retry_count, last_error FROM outbox_events WHERE id = ?", id);
    }

    @Test
    void aPendingRowIsPublishedToPaymentEventsWithTheOrderIdAsKeyThenMarkedSent() {
        String orderId = OutboxFixtures.newOrderId();
        UUID id = outbox.insert(orderId, "PaymentCompleted");

        OutboxRelay.RelayResult result = relay.runOnce();

        assertThat(result.sent()).isEqualTo(1);
        assertThat(messagesFor(orderId, 1)).singleElement().satisfies(message -> {
            assertThat(message.key()).isEqualTo(orderId);
            JsonNode value = JSON.readTree(message.value());
            assertThat(value).isEqualTo(JSON.readTree(payloadOf(id)));
            assertThat(value.get("eventId").asString()).isEqualTo(id.toString());
        });
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT status, sent_at, retry_count, last_error FROM outbox_events WHERE id = ?", id);
        assertThat(row.get("status")).isEqualTo("SENT");
        assertThat(row.get("sent_at")).isNotNull();
        assertThat(((Number) row.get("retry_count")).intValue()).isZero();
        assertThat(row.get("last_error")).isNull();
    }

    @Test
    void theTopicHasThreePartitions() throws Exception {
        try (var admin = org.apache.kafka.clients.admin.AdminClient.create(
                Map.<String, Object>of("bootstrap.servers", KAFKA.getBootstrapServers()))) {
            var description = admin.describeTopics(List.of("payment-events")).allTopicNames().get(30, TimeUnit.SECONDS);
            assertThat(description.get("payment-events").partitions()).hasSize(3);
        }
    }

    @Test
    void eventsOfOneOrderArePublishedOnePerRoundInCreationOrderOnOnePartition() {
        String orderId = OutboxFixtures.newOrderId();
        UUID completed = outbox.insert(orderId, "PaymentCompleted");
        UUID refunded = outbox.insert(orderId, "PaymentRefunded");

        relay.runOnce();
        assertThat(List.of(outbox.status(completed), outbox.status(refunded))).containsExactly("SENT", "PENDING");
        relay.runOnce();
        assertThat(outbox.status(refunded)).isEqualTo("SENT");

        List<Message> messages = messagesFor(orderId, 2);
        assertThat(messages).extracting(m -> JSON.readTree(m.value()).get("eventType").asString())
                .containsExactly("PaymentCompleted", "PaymentRefunded");
        assertThat(messages).extracting(Message::partition).containsOnly(messages.get(0).partition());
    }

    @Test
    void oneRoundTakesOneRowPerOrderAndAtMostTheBatchSize() {
        List<String> orders = IntStream.range(0, 55).mapToObj(i -> OutboxFixtures.newOrderId()).toList();
        List<UUID> firsts = new ArrayList<>();
        for (String orderId : orders) {
            firsts.add(outbox.insert(orderId, "PaymentCompleted"));
        }
        UUID secondOfFirstOrder = outbox.insert(orders.get(0), "PaymentRefunded");

        OutboxRelay.RelayResult result = relay.runOnce();

        assertThat(result.sent()).isEqualTo(50);
        assertThat(firsts.subList(0, 50)).allSatisfy(id -> assertThat(outbox.status(id)).isEqualTo("SENT"));
        assertThat(firsts.subList(50, 55)).allSatisfy(id -> assertThat(outbox.status(id)).isEqualTo("PENDING"));
        assertThat(outbox.status(secondOfFirstOrder)).isEqualTo("PENDING");
    }

    @Test
    void whenMarkingSentFailsTheRoundRollsBackAndTheNextRoundPublishesAgain() {
        String orderId = OutboxFixtures.newOrderId();
        UUID id = outbox.insert(orderId, "PaymentCompleted");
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
        // Giao ít nhất một lần: Kafka đã nhận ở lượt đầu, nên trên topic có hai bản của cùng sự kiện
        assertThat(messagesFor(orderId, 2)).hasSize(2)
                .allSatisfy(m -> assertThat(JSON.readTree(m.value()).get("eventId").asString())
                        .isEqualTo(id.toString()));
    }

    @Test
    void aTooLargeMessageCountsRetriesUntilFailedHoldsLaterEventsOfItsOrderAndCanBeResetByHand() {
        String orderA = OutboxFixtures.newOrderId();
        String orderB = OutboxFixtures.newOrderId();
        UUID a1 = outbox.insert(orderA, "PaymentCompleted", 2_000);
        UUID a2 = outbox.insert(orderA, "PaymentRefunded");
        UUID b1 = outbox.insert(orderB, "PaymentCompleted");

        for (int round = 1; round <= 10; round++) {
            relay.runOnce();
            Map<String, Object> a1Row = row(a1);
            assertThat(((Number) a1Row.get("retry_count")).intValue()).as("retry_count của A1 sau lượt " + round)
                    .isEqualTo(round);
            assertThat((String) a1Row.get("last_error")).contains("RecordTooLargeException")
                    .hasSizeLessThanOrEqualTo(500);
            assertThat(a1Row.get("status")).as("status của A1 sau lượt " + round)
                    .isEqualTo(round < 10 ? "PENDING" : "FAILED");
            assertThat(outbox.status(a2)).isEqualTo("PENDING");
            assertThat(outbox.retryCount(a2)).isZero();
            if (round == 1) {
                assertThat(outbox.status(b1)).as("đơn khác lên topic ngay lượt đầu").isEqualTo("SENT");
            }
        }

        // Lượt thứ 11: dòng FAILED giữ sự kiện sau của cùng đơn
        relay.runOnce();
        assertThat(outbox.status(a1)).isEqualTo("FAILED");
        assertThat(outbox.retryCount(a1)).isEqualTo(10);
        assertThat(outbox.status(a2)).isEqualTo("PENDING");
        assertThat(outbox.retryCount(a2)).isZero();
        assertThat(messagesFor(orderB, 1)).hasSize(1);
        assertThat(messagesFor(orderA, 1, Duration.ofSeconds(3))).as("đơn A chưa có gì trên topic").isEmpty();

        // Sửa tay: thay payload của A1 bằng bản nhỏ (chỉ trong test), rồi chạy câu UPDATE sửa tay
        jdbc.update("UPDATE outbox_events SET payload = payload - 'padding' WHERE id = ?", a1);
        assertThat(jdbc.update(MANUAL_RESET, a1)).isEqualTo(1);

        relay.runOnce();
        assertThat(outbox.status(a1)).isEqualTo("SENT");
        assertThat(outbox.status(a2)).isEqualTo("PENDING");
        relay.runOnce();
        assertThat(outbox.status(a2)).isEqualTo("SENT");

        assertThat(messagesFor(orderA, 2)).extracting(m -> JSON.readTree(m.value()).get("eventId").asString())
                .containsExactly(a1.toString(), a2.toString());
        // Điều kiện an toàn: câu sửa tay không chạm dòng đã SENT
        assertThat(jdbc.update(MANUAL_RESET, a1)).isZero();
    }

    @Test
    void twoPublishersRunningTogetherPublishEveryEventExactlyOnce() throws Exception {
        int orderCount = 60;
        // Mồi: producer đã có metadata, cho thời gian đo không tính lần nối đầu
        outbox.insert(OutboxFixtures.newOrderId(), "PaymentCompleted");
        assertThat(relay.runOnce().sent()).isEqualTo(1);
        jdbc.update("DELETE FROM outbox_events");

        Set<String> orders = new HashSet<>();
        Set<String> eventIds = new HashSet<>();
        for (int i = 0; i < orderCount; i++) {
            String orderId = OutboxFixtures.newOrderId();
            orders.add(orderId);
            eventIds.add(outbox.insert(orderId, "PaymentCompleted").toString());
        }

        List<Integer> sentPerThread = Collections.synchronizedList(new ArrayList<>());
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<?>> workers = new ArrayList<>();
            for (int t = 0; t < 2; t++) {
                workers.add(pool.submit(() -> {
                    start.await();
                    int sent = 0;
                    long deadline = System.nanoTime() + Duration.ofSeconds(60).toNanos();
                    while (pending() > 0 && System.nanoTime() < deadline) {
                        sent += relay.runOnce().sent();
                    }
                    sentPerThread.add(sent);
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> worker : workers) {
                worker.get(90, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(pending()).isZero();
        assertThat(sentPerThread.stream().mapToInt(Integer::intValue).sum()).isEqualTo(orderCount);
        List<Message> messages = readPaymentEvents(Duration.ofSeconds(20),
                all -> all.stream().filter(m -> orders.contains(m.key())).map(Message::value).distinct()
                        .count() >= orderCount)
                .stream().filter(m -> orders.contains(m.key())).toList();
        Map<String, Long> copies = messages.stream().collect(Collectors.groupingBy(
                m -> JSON.readTree(m.value()).get("eventId").asString(), Collectors.counting()));
        assertThat(copies.keySet()).containsExactlyInAnyOrderElementsOf(eventIds);
        assertThat(copies.values()).allSatisfy(n -> assertThat(n).isEqualTo(1L));
        assertThat(messages).hasSize(orderCount);
    }

    private int pending() {
        return jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE status = 'PENDING'", Integer.class);
    }
}
