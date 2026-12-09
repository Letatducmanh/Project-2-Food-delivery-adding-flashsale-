package vn.giaodoan.payment.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.MessageListenerContainer;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.OrderEvents.Builder;
import vn.giaodoan.payment.support.PaymentIntegrationTest;

/**
 * Nhận {@code order-events} qua Kafka 4.3.1 thật (US2 kịch bản 4, 9; FR-032; SC-003, SC-005, SC-007; research.md D131,
 * D138): test gửi thông điệp bằng {@link KafkaTemplate} với khóa là mã đơn, như bộ phát của order-service. Mỗi test dùng
 * mã đơn riêng và chỉ so bản ghi của đơn đó, vì topic dùng chung trong JVM test.
 */
class OrderEventsConsumerTest extends PaymentIntegrationTest {

    private static final String TOPIC = "order-events";
    private static final String DLT = "order-events.payment-service.DLT";

    @Autowired
    KafkaTemplate<String, String> kafka;

    @Autowired
    KafkaListenerEndpointRegistry registry;

    @Autowired
    KafkaAdmin admin;

    private void send(long orderId, String value) throws Exception {
        kafka.send(TOPIC, Long.toString(orderId), value).get(10, java.util.concurrent.TimeUnit.SECONDS);
    }

    private void send(long orderId, Builder event) throws Exception {
        send(orderId, event.json());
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

    private String status(long orderId) {
        List<String> statuses = jdbc.queryForList("SELECT status FROM payments WHERE order_id = ?", String.class,
                orderId);
        return statuses.isEmpty() ? null : statuses.get(0);
    }

    private int processedCount(UUID eventId) {
        return jdbc.queryForObject("SELECT count(*) FROM processed_events WHERE event_id = ?", Integer.class, eventId);
    }

    @Test
    void orderCreatedThenOrderCompletedEndsPaidWithinTenSeconds() throws Exception {
        long orderId = OrderEvents.newOrderId();

        send(orderId, OrderEvents.event("OrderCreated", orderId));
        send(orderId, OrderEvents.event("OrderCompleted", orderId));

        assertThat(waitUntil(Duration.ofSeconds(10), () -> "PAID".equals(status(orderId)))).isTrue();
        assertThat(jdbc.queryForObject("SELECT paid_at IS NOT NULL FROM payments WHERE order_id = ?", Boolean.class,
                orderId)).isTrue();
    }

    @Test
    void orderCreatedThenOrderCancelledEndsCancelled() throws Exception {
        long orderId = OrderEvents.newOrderId();

        send(orderId, OrderEvents.event("OrderCreated", orderId));
        send(orderId, OrderEvents.event("OrderCancelled", orderId));

        assertThat(waitUntil(Duration.ofSeconds(10), () -> "CANCELLED".equals(status(orderId)))).isTrue();
    }

    @Test
    void theSameMessageSentTenTimesGivesOneRecordAndOneProcessedEvent() throws Exception {
        long orderId = OrderEvents.newOrderId();
        Builder created = OrderEvents.event("OrderCreated", orderId);
        for (int i = 0; i < 10; i++) {
            send(orderId, created);
        }
        // Mốc: thông điệp sau cùng của cùng đơn (cùng partition) được xử lý thì 10 bản trước đã xử lý xong
        Builder marker = OrderEvents.event("OrderConfirmed", orderId);
        send(orderId, marker);

        assertThat(waitUntil(Duration.ofSeconds(15), () -> processedCount(marker.eventId()) == 1)).isTrue();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM payments WHERE order_id = ?", Integer.class, orderId))
                .isEqualTo(1);
        assertThat(processedCount(created.eventId())).isEqualTo(1);
    }

    @Test
    void aBrokenMessageGoesToTheDeadLetterTopicAndTheNextMessageIsProcessedWithinFiveSeconds() throws Exception {
        long orderId = OrderEvents.newOrderId();
        String key = Long.toString(orderId);
        String broken = "{\"eventId\": \"" + UUID.randomUUID() + "\", hỏng";

        send(orderId, broken);
        long sentValidAt = System.nanoTime();
        send(orderId, OrderEvents.event("OrderCreated", orderId));

        assertThat(waitUntil(Duration.ofSeconds(5), () -> "PENDING".equals(status(orderId)))).isTrue();
        System.out.println("[010] Thông điệp hợp lệ sau thông điệp hỏng được xử lý sau "
                + Duration.ofNanos(System.nanoTime() - sentValidAt).toMillis() + " ms");

        List<ConsumerRecord<String, String>> dead = readDeadLetters(key, Duration.ofSeconds(15));
        assertThat(dead).singleElement().satisfies(record -> {
            assertThat(record.key()).isEqualTo(key);
            assertThat(record.value()).isEqualTo(broken);
        });
    }

    @Test
    void messagesSentWhileTheListenerIsStoppedAreProcessedAfterItStartsAgain() throws Exception {
        MessageListenerContainer container = registry.getListenerContainer(OrderEventListener.LISTENER_ID);
        assertThat(container).isNotNull();
        List<Long> orders = List.of(OrderEvents.newOrderId(), OrderEvents.newOrderId(), OrderEvents.newOrderId());
        container.stop();
        try {
            for (long orderId : orders) {
                send(orderId, OrderEvents.event("OrderCreated", orderId));
            }
            Thread.sleep(2_000);
            assertThat(orders).allSatisfy(orderId -> assertThat(status(orderId)).isNull());
        } finally {
            container.start();
        }

        assertThat(waitUntil(Duration.ofSeconds(30),
                () -> orders.stream().allMatch(orderId -> "PENDING".equals(status(orderId))))).isTrue();
    }

    @Test
    void theTopicsExistWithThreePartitions() {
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
            // Đọc thêm một nhịp để chắc không có bản thứ hai
            for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofSeconds(1))) {
                if (key.equals(record.key())) {
                    found.add(record);
                }
            }
        }
        return found;
    }
}
