package vn.giaodoan.event.consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.test.context.TestPropertySource;
import vn.giaodoan.event.consumer.support.ConsumerIntegrationTest;

/**
 * Bộ xử lý lỗi của bên nhận (FR-022, SC-007; research.md D138) qua Kafka thật: một {@code @KafkaListener} thử trên topic
 * thử, nhóm {@code g}, dùng {@link ConsumerErrorHandlers} với 3 lần thử cách 1 giây. Thông điệp hỏng vào
 * {@code <topic>.g.DLT} ngay lần đầu; lỗi tạm thời được thử lại; thông điệp hỏng không chặn thông điệp sau.
 */
@TestPropertySource(properties = {
    "spring.kafka.consumer.auto-offset-reset=earliest",
    "spring.kafka.listener.ack-mode=record"})
// @SpringBootTest(classes = ...) ở lớp cơ sở làm Spring bỏ qua cấu hình lồng, nên phải nạp tường minh
@Import(ConsumerErrorHandlersTest.ListenerConfig.class)
class ConsumerErrorHandlersTest extends ConsumerIntegrationTest {

    static final String TOPIC = "consumer-test";
    static final String GROUP = "g";
    static final String DLT = TOPIC + "." + GROUP + ".DLT";

    /** Số lần lỗi tạm thời đã hẹn cho từng {@code eventId} trước khi thành công; âm = luôn lỗi. */
    static final Map<UUID, Integer> PLANNED_FAILURES = new ConcurrentHashMap<>();
    /** Số lần bộ xử lý nghiệp vụ được gọi cho từng {@code eventId}. */
    static final Map<UUID, AtomicInteger> ATTEMPTS = new ConcurrentHashMap<>();

    @TestConfiguration(proxyBeanMethods = false)
    static class ListenerConfig {

        @Bean
        NewTopic consumerTestTopic() {
            return TopicBuilder.name(TOPIC).partitions(1).replicas(1).build();
        }

        @Bean
        NewTopic consumerTestDeadLetterTopic() {
            return TopicBuilder.name(DLT).partitions(1).replicas(1).build();
        }

        /** Boot gắn bean {@link CommonErrorHandler} vào container factory mặc định. */
        @Bean
        CommonErrorHandler consumerErrorHandler(ConsumerErrorHandlers handlers) {
            return handlers.create(GROUP, Duration.ofSeconds(1), 3);
        }

        @Bean
        TestListener testListener(IdempotentEventProcessor processor, JdbcTemplate jdbc) {
            return new TestListener(processor, jdbc);
        }
    }

    static class TestListener {

        private final IdempotentEventProcessor processor;
        private final JdbcTemplate jdbc;

        TestListener(IdempotentEventProcessor processor, JdbcTemplate jdbc) {
            this.processor = processor;
            this.jdbc = jdbc;
        }

        @KafkaListener(topics = TOPIC, groupId = GROUP)
        public void on(ConsumerRecord<String, String> record) {
            processor.process(record.topic(), record.value(), event -> {
                int attempt = ATTEMPTS.computeIfAbsent(event.eventId(), id -> new AtomicInteger()).incrementAndGet();
                int planned = PLANNED_FAILURES.getOrDefault(event.eventId(), 0);
                if (planned < 0 || attempt <= planned) {
                    throw new IllegalStateException("lỗi tạm thời thử, lần " + attempt);
                }
                jdbc.update("INSERT INTO test_effects (event_id) VALUES (?)", event.eventId());
            });
        }
    }

    @Autowired
    KafkaTemplate<String, String> kafka;

    private static String message(UUID eventId) {
        return "{\"eventId\":\"" + eventId + "\",\"eventType\":\"OrderCreated\",\"orderId\":41}";
    }

    private void send(String key, String value) throws Exception {
        kafka.send(TOPIC, key, value).get();
    }

    private int effects(UUID eventId) {
        return jdbc.queryForObject("SELECT count(*) FROM test_effects WHERE event_id = ?", Integer.class, eventId);
    }

    /** Đọc topic thông điệp hỏng từ đầu bằng một nhóm mới, trong tối đa {@code wait}; trả các bản có khóa cho trước. */
    private static List<ConsumerRecord<String, String>> deadLetters(String key, Duration wait) {
        Properties props = new Properties();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers());
        props.put(ConsumerConfig.GROUP_ID_CONFIG, "dlt-reader-" + UUID.randomUUID());
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        List<ConsumerRecord<String, String>> found = new ArrayList<>();
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props)) {
            consumer.subscribe(List.of(DLT));
            long deadline = System.nanoTime() + wait.toNanos();
            while (found.isEmpty() && System.nanoTime() < deadline) {
                for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(500))) {
                    if (key.equals(record.key())) {
                        found.add(record);
                    }
                }
            }
        }
        return found;
    }

    private static String header(ConsumerRecord<String, String> record, String name) {
        Header header = record.headers().lastHeader(name);
        return header == null ? null : new String(header.value(), StandardCharsets.UTF_8);
    }

    @Test
    void anInvalidEnvelopeGoesToTheDeadLetterTopicOnTheFirstAttemptWithKeyAndValueKept() throws Exception {
        String key = "poison-" + UUID.randomUUID();
        String value = "{json hỏng";

        send(key, value);

        List<ConsumerRecord<String, String>> dead = deadLetters(key, Duration.ofSeconds(20));
        assertThat(dead).singleElement().satisfies(record -> {
            assertThat(record.value()).isEqualTo(value);
            assertThat(record.partition()).isZero();
            String exceptionClasses = header(record, KafkaHeaders.DLT_EXCEPTION_FQCN) + " "
                    + header(record, KafkaHeaders.DLT_EXCEPTION_CAUSE_FQCN);
            assertThat(exceptionClasses).contains(InvalidEventException.class.getName());
            assertThat(header(record, KafkaHeaders.DLT_ORIGINAL_TOPIC)).isEqualTo(TOPIC);
            // Không thử lại: nếu bị thử lại, bản thông điệp hỏng ra đời ít nhất 2 lần chờ 1 giây sau bản gốc.
            // Header thời điểm gốc là số long 8 byte (big-endian), không phải chuỗi
            long original = ByteBuffer.wrap(record.headers().lastHeader(KafkaHeaders.DLT_ORIGINAL_TIMESTAMP).value())
                    .getLong();
            assertThat(record.timestamp() - original).isLessThan(1_500);
        });
    }

    @Test
    void aTransientFailureTwiceThenSuccessIsHandledAndNotDeadLettered() throws Exception {
        UUID eventId = UUID.randomUUID();
        PLANNED_FAILURES.put(eventId, 2);

        send("41", message(eventId));

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> assertThat(effects(eventId)).isEqualTo(1));
        assertThat(ATTEMPTS.get(eventId)).hasValue(3);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM processed_events WHERE event_id = ?", Integer.class,
                eventId)).isEqualTo(1);
        assertThat(deadLetters("41", Duration.ofSeconds(3))).noneMatch(r -> r.value().contains(eventId.toString()));
    }

    @Test
    void aFailureThatNeverRecoversIsTriedExactlyThreeTimesThenDeadLettered() throws Exception {
        UUID eventId = UUID.randomUUID();
        PLANNED_FAILURES.put(eventId, -1);
        String key = "always-" + eventId;

        send(key, message(eventId));

        List<ConsumerRecord<String, String>> dead = deadLetters(key, Duration.ofSeconds(20));
        assertThat(dead).singleElement().satisfies(record -> assertThat(record.value()).isEqualTo(message(eventId)));
        assertThat(ATTEMPTS.get(eventId)).hasValue(3);
        assertThat(effects(eventId)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM processed_events WHERE event_id = ?", Integer.class,
                eventId)).isZero();
    }

    @Test
    void aValidMessageRightAfterAPoisonMessageIsHandledWithinFiveSeconds() throws Exception {
        UUID eventId = UUID.randomUUID();

        send("poison-" + eventId, "{\"eventType\":\"OrderCreated\"}");
        long sentAt = System.nanoTime();
        send("41", message(eventId));

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertThat(effects(eventId)).isEqualTo(1));
        assertThat(Duration.ofNanos(System.nanoTime() - sentAt)).isLessThan(Duration.ofSeconds(5));
    }
}
