package vn.giaodoan.order.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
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
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.test.context.TestPropertySource;

import vn.giaodoan.order.support.OutboxFixtures;
import vn.giaodoan.order.support.OutboxKafkaIntegrationTest;

/**
 * Đấu nối bên nhận {@code payment-events} của order-service (tasks.md T019; research.md D152, D155): Kafka 4.3.1 thật,
 * bộ nhận TỰ BẬT (profile test tắt, lớp này bật lại), khung Idempotent Consumer dùng chung. Handler của Phase 1 chỉ là
 * khung: nhận mọi loại và CHƯA đổi dữ liệu đơn (nghiệp vụ ở Phase 2). Từ T044 handler đã xử lý {@code PaymentCompleted} và
 * {@code PaymentFailed} thật (cần {@code paidAt}); các thông điệp ở đây trỏ tới đơn không có trong database nên vẫn không đổi
 * dữ liệu đơn nào.
 *
 * <p>Tên topic, nhóm và mã bộ nghe viết thẳng bằng chuỗi (không tham chiếu hằng của mã chính) để test thấy đỏ ở lúc chạy,
 * không chỉ vì không biên dịch được. Mỗi test dùng {@code eventId} riêng; topic dùng chung trong JVM test nên chỉ so bản
 * ghi theo khóa (mã đơn) do chính test tạo.
 */
@TestPropertySource(properties = {
        "spring.kafka.listener.auto-startup=true",
        "app.consumer.retry.interval=200ms",
        "app.consumer.retry.max-attempts=3"
})
class PaymentEventConsumerWiringTest extends OutboxKafkaIntegrationTest {

    private static final String TOPIC = "payment-events";
    private static final String DLT = "payment-events.order-service.DLT";
    private static final String LISTENER_ID = "order-payment-events";

    @Autowired
    KafkaTemplate<String, String> kafka;

    @Autowired
    KafkaListenerEndpointRegistry registry;

    @Autowired
    KafkaAdmin admin;

    private static String json(UUID eventId, String eventType, String orderId) {
        return "{\"eventId\":\"" + eventId + "\",\"eventType\":\"" + eventType + "\",\"orderId\":" + orderId
                + ",\"occurredAt\":\"2026-12-09T03:15:30Z\",\"paidAt\":\"2026-12-09T03:15:29Z\"}";
    }

    private void send(String key, String value) throws Exception {
        kafka.send(TOPIC, key, value).get(10, TimeUnit.SECONDS);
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

    private Map<String, Integer> orderTableCounts() {
        return Map.of(
                "orders", jdbc.queryForObject("SELECT count(*) FROM orders", Integer.class),
                "order_items", jdbc.queryForObject("SELECT count(*) FROM order_items", Integer.class),
                "order_status_history", jdbc.queryForObject("SELECT count(*) FROM order_status_history", Integer.class),
                "outbox_events", jdbc.queryForObject("SELECT count(*) FROM outbox_events", Integer.class));
    }

    @Test
    void theListenerIsRunningInGroupOrderService() {
        assertThat(registry.getListenerContainer(LISTENER_ID)).isNotNull();
        assertThat(registry.getListenerContainer(LISTENER_ID).isRunning()).isTrue();
        assertThat(registry.getListenerContainer(LISTENER_ID).getGroupId()).isEqualTo("order-service");
    }

    @Test
    void aValidMessageWritesOneProcessedEventRowWithTopicAndType() throws Exception {
        UUID eventId = UUID.randomUUID();

        send(OutboxFixtures.newOrderId(), json(eventId, "PaymentCompleted", "42"));

        assertThat(waitUntil(Duration.ofSeconds(15), () -> processedCount(eventId) == 1)).isTrue();
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT topic, event_type FROM processed_events WHERE event_id = ?", eventId);
        assertThat(row.get("topic")).isEqualTo(TOPIC);
        assertThat(row.get("event_type")).isEqualTo("PaymentCompleted");
    }

    @Test
    void theSameEventIdDeliveredAgainIsNotProcessedTwice() throws Exception {
        UUID eventId = UUID.randomUUID();
        String key = OutboxFixtures.newOrderId();
        String value = json(eventId, "PaymentFailed", "43");

        send(key, value);
        send(key, value);
        send(key, value);
        // Mốc: thông điệp sau cùng cùng khóa (cùng partition) xử lý xong thì ba bản trước đã xong
        UUID marker = UUID.randomUUID();
        send(key, json(marker, "PaymentRefunded", "43"));

        assertThat(waitUntil(Duration.ofSeconds(15), () -> processedCount(marker) == 1)).isTrue();
        assertThat(processedCount(eventId)).isEqualTo(1);
    }

    @Test
    void anUnknownEventTypeIsIgnoredWithoutGoingToTheDeadLetterTopic() throws Exception {
        UUID eventId = UUID.randomUUID();
        String key = OutboxFixtures.newOrderId();

        send(key, json(eventId, "SomethingNobodyKnows", "44"));
        UUID marker = UUID.randomUUID();
        send(key, json(marker, "PaymentCompleted", "44"));

        assertThat(waitUntil(Duration.ofSeconds(15), () -> processedCount(marker) == 1)).isTrue();
        // Loại lạ được đánh dấu đã xử lý (bỏ qua, không phải lỗi) và không vào DLT
        assertThat(processedCount(eventId)).isEqualTo(1);
        assertThat(readDeadLetters(key, Duration.ofSeconds(2))).isEmpty();
    }

    @Test
    void aBrokenMessageGoesToTheDeadLetterTopicAndTheNextMessageIsProcessed() throws Exception {
        String key = OutboxFixtures.newOrderId();
        String broken = "{\"eventId\": \"" + UUID.randomUUID() + "\", hỏng";

        send(key, broken);
        UUID next = UUID.randomUUID();
        send(key, json(next, "PaymentCompleted", "45"));

        assertThat(waitUntil(Duration.ofSeconds(15), () -> processedCount(next) == 1)).isTrue();
        List<ConsumerRecord<String, String>> dead = readDeadLetters(key, Duration.ofSeconds(15));
        assertThat(dead).singleElement().satisfies(record -> {
            assertThat(record.key()).isEqualTo(key);
            assertThat(record.value()).isEqualTo(broken);
        });
    }

    @Test
    void messagesForOrdersThatDoNotExistChangeNoOrderData() throws Exception {
        Map<String, Integer> before = orderTableCounts();
        UUID eventId = UUID.randomUUID();
        String key = OutboxFixtures.newOrderId();

        send(key, json(eventId, "PaymentCompleted", "46"));
        send(key, json(UUID.randomUUID(), "PaymentFailed", "46"));
        UUID marker = UUID.randomUUID();
        send(key, json(marker, "PaymentRefunded", "46"));

        assertThat(waitUntil(Duration.ofSeconds(15), () -> processedCount(marker) == 1)).isTrue();
        assertThat(orderTableCounts()).isEqualTo(before);
    }

    @Test
    void theTopicsExistWithThreePartitions() throws Exception {
        Map<String, TopicDescription> topics = admin.describeTopics(TOPIC, DLT);

        assertThat(topics.get(TOPIC).partitions()).hasSize(3);
        assertThat(topics.get(DLT).partitions()).hasSize(3);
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
