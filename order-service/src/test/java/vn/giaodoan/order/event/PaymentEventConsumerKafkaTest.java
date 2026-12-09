package vn.giaodoan.order.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.TestPropertySource;

import vn.giaodoan.order.support.OutboxKafkaIntegrationTest;
import vn.giaodoan.order.support.PaymentOrderFixtures;

/**
 * Bên nhận {@code payment-events} qua Kafka 4.3.1 thật (tasks.md T037; research.md D155; SC-001): đẩy
 * {@code PaymentCompleted} và {@code PaymentFailed} (JSON đúng contracts/payment-events.md) thì trong ≤ 10 giây đơn đổi
 * trạng thái; giao lại không đổi hai lần; thông điệp hỏng vào {@code payment-events.order-service.DLT}. Cùng thuộc tính
 * với {@link PaymentEventConsumerWiringTest} để hai lớp dùng chung một ngữ cảnh Spring (một bộ nghe duy nhất).
 */
@TestPropertySource(properties = {
        "spring.kafka.listener.auto-startup=true",
        "app.consumer.retry.interval=200ms",
        "app.consumer.retry.max-attempts=3"
})
class PaymentEventConsumerKafkaTest extends OutboxKafkaIntegrationTest {

    private static final String TOPIC = "payment-events";
    private static final String DLT = "payment-events.order-service.DLT";
    private static final Instant T0 = Instant.parse("2026-12-09T03:00:00Z");
    private static final Instant PAID_AT = T0.plusSeconds(90);

    @Autowired
    KafkaTemplate<String, String> kafka;

    private PaymentOrderFixtures fixtures;

    @BeforeEach
    void setUp() {
        clock.setInstant(T0.plusSeconds(120));
        fixtures = new PaymentOrderFixtures(jdbc);
    }

    private long insertPending() {
        return fixtures.insert(PaymentOrderFixtures.order().status("PENDING_PAYMENT").createdAt(T0));
    }

    private static String completed(UUID eventId, long orderId) {
        return "{\"eventId\":\"" + eventId + "\",\"eventType\":\"PaymentCompleted\",\"occurredAt\":\""
                + T0.plusSeconds(100) + "\",\"orderId\":" + orderId + ",\"orderCode\":\"DH2612090001\","
                + "\"customerId\":501,\"amount\":105000,\"paymentMethod\":\"VNPAY\",\"paidAt\":\"" + PAID_AT + "\"}";
    }

    private static String failed(UUID eventId, long orderId) {
        return "{\"eventId\":\"" + eventId + "\",\"eventType\":\"PaymentFailed\",\"occurredAt\":\""
                + T0.plusSeconds(100) + "\",\"orderId\":" + orderId + ",\"orderCode\":\"DH2612090002\","
                + "\"customerId\":501,\"amount\":105000,\"paymentMethod\":\"VNPAY\",\"vnpResponseCode\":\"24\"}";
    }

    private void send(long orderId, String value) throws Exception {
        kafka.send(TOPIC, Long.toString(orderId), value).get(10, TimeUnit.SECONDS);
    }

    private String status(long orderId) {
        return jdbc.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, orderId);
    }

    private int processedCount(UUID eventId) {
        return jdbc.queryForObject("SELECT count(*) FROM processed_events WHERE event_id = ?", Integer.class, eventId);
    }

    private static boolean waitUntil(Duration max, BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + max.toNanos();
        while (System.nanoTime() < deadline) {
            if (condition.getAsBoolean()) {
                return true;
            }
            Thread.sleep(100);
        }
        return condition.getAsBoolean();
    }

    @Test
    void paymentCompletedMovesTheOrderToPendingConfirmationWithinTenSeconds() throws Exception {
        long id = insertPending();

        long sentAt = System.nanoTime();
        send(id, completed(UUID.randomUUID(), id));

        assertThat(waitUntil(Duration.ofSeconds(10), () -> "PENDING_CONFIRMATION".equals(status(id)))).isTrue();
        System.out.println("[011] SC-001: PaymentCompleted đổi đơn sau "
                + Duration.ofNanos(System.nanoTime() - sentAt).toMillis() + " ms");
        Map<String, Object> order = jdbc.queryForMap("SELECT payment_status, paid_at, confirm_deadline FROM orders"
                + " WHERE id = ?", id);
        assertThat(order.get("payment_status")).isEqualTo("PAID");
        assertThat(jdbc.queryForObject("SELECT paid_at FROM orders WHERE id = ?", Instant.class, id))
                .isEqualTo(PAID_AT);
        assertThat(jdbc.queryForObject("SELECT confirm_deadline FROM orders WHERE id = ?", Instant.class, id))
                .isEqualTo(T0.plusSeconds(120 + 7 * 60));
    }

    @Test
    void paymentFailedCancelsTheOrderWithinTenSecondsAndWritesOrderCancelled() throws Exception {
        long id = insertPending();

        send(id, failed(UUID.randomUUID(), id));

        assertThat(waitUntil(Duration.ofSeconds(10), () -> "CANCELLED".equals(status(id)))).isTrue();
        assertThat(jdbc.queryForObject("SELECT cancel_reason FROM orders WHERE id = ?", String.class, id))
                .isEqualTo("PAYMENT_FAILED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE aggregate_id = ?"
                + " AND event_type = 'OrderCancelled'", Integer.class, Long.toString(id))).isEqualTo(1);
    }

    @Test
    void theSameMessageDeliveredManyTimesChangesTheOrderOnce() throws Exception {
        long id = insertPending();
        UUID eventId = UUID.randomUUID();
        String value = completed(eventId, id);
        for (int i = 0; i < 5; i++) {
            send(id, value);
        }
        UUID marker = UUID.randomUUID();
        send(id, "{\"eventId\":\"" + marker + "\",\"eventType\":\"PaymentRefunded\",\"orderId\":" + id + "}");

        assertThat(waitUntil(Duration.ofSeconds(15), () -> processedCount(marker) == 1)).isTrue();
        assertThat(processedCount(eventId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT version FROM orders WHERE id = ?", Integer.class, id)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM order_status_history WHERE order_id = ?",
                Integer.class, id)).isEqualTo(2);
    }

    @Test
    void aBrokenPaymentCompletedGoesToTheDeadLetterTopicAndTheOrderIsUntouched() throws Exception {
        long id = insertPending();
        String noPaidAt = "{\"eventId\":\"" + UUID.randomUUID() + "\",\"eventType\":\"PaymentCompleted\","
                + "\"orderId\":" + id + ",\"amount\":105000}";

        send(id, noPaidAt);
        long next = insertPending();
        UUID nextEvent = UUID.randomUUID();
        send(next, completed(nextEvent, next));

        // Thông điệp hợp lệ kế tiếp (khác đơn) vẫn được xử lý
        assertThat(waitUntil(Duration.ofSeconds(15), () -> "PENDING_CONFIRMATION".equals(status(next)))).isTrue();
        List<ConsumerRecord<String, String>> dead = readDeadLetters(Long.toString(id), Duration.ofSeconds(15));
        assertThat(dead).singleElement().satisfies(record -> assertThat(record.value()).isEqualTo(noPaidAt));
        assertThat(status(id)).isEqualTo("PENDING_PAYMENT");
    }

    private List<ConsumerRecord<String, String>> readDeadLetters(String key, Duration maxWait) {
        Properties props = new Properties();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers());
        props.put(ConsumerConfig.GROUP_ID_CONFIG, "test-dlt-reader-" + UUID.randomUUID());
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        List<ConsumerRecord<String, String>> found = new ArrayList<>();
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props)) {
            consumer.subscribe(List.of(DLT));
            long deadline = System.nanoTime() + maxWait.toNanos();
            while (found.isEmpty() && System.nanoTime() < deadline) {
                for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(300))) {
                    if (key.equals(record.key())) {
                        found.add(record);
                    }
                }
            }
            for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofSeconds(1))) {
                if (key.equals(record.key())) {
                    found.add(record);
                }
            }
        }
        return found;
    }
}
