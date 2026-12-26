package vn.giaodoan.flashsale.orderevent;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.kafka.KafkaContainer;

import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;
import vn.giaodoan.flashsale.support.KafkaTestSupport;
import vn.giaodoan.flashsale.support.LogCapture;
import vn.giaodoan.flashsale.support.OrderEventFixtures;
import vn.giaodoan.flashsale.support.OutboxFixtures;

/**
 * Không có dữ liệu đánh dấu trong nhật ký và trong header của topic thông điệp hỏng của bên nhận {@code order-events}
 * (tính năng 015, T041; SC-012, FR-403). Giá trị của thông điệp hỏng giữ nguyên bản (đó là dữ liệu, không phải nhật ký).
 */
@Tag("kafka")
@TestPropertySource(properties = {
        "spring.kafka.listener.auto-startup=true",
        "spring.kafka.admin.auto-create=true",
        "app.consumer.retry.interval=100ms"})
@Import(OrderEventLogLeakTest.OwnKafka.class)
@DirtiesContext
class OrderEventLogLeakTest extends FlashSaleIntegrationTest {

    private static final String TOPIC = OrderEventFixtures.TOPIC;
    private static final String DLT = "order-events.flashsale-service.DLT";
    private static final String REJECT_CONSTRAINT = "ck_test_reject_marked_event_type";
    private static final String MARK = OutboxFixtures.MARKS[0];
    private static final String PHONE_MARK = OutboxFixtures.MARKS[1];

    @TestConfiguration(proxyBeanMethods = false)
    static class OwnKafka {

        @Bean(destroyMethod = "stop")
        KafkaContainer ownKafka() {
            return KafkaTestSupport.newContainer();
        }

        @Bean
        DynamicPropertyRegistrar ownKafkaProperties(KafkaContainer ownKafka) {
            return registry -> registry.add("spring.kafka.bootstrap-servers", ownKafka::getBootstrapServers);
        }
    }

    @Autowired
    private KafkaContainer kafkaContainer;
    @Autowired
    private KafkaTemplate<String, String> kafka;

    private LogCapture logs;

    @BeforeEach
    void capture() {
        logs = new LogCapture();
    }

    @AfterEach
    void release() {
        logs.close();
        jdbc.execute("ALTER TABLE processed_events DROP CONSTRAINT IF EXISTS " + REJECT_CONSTRAINT);
    }

    /** Sự kiện đơn Flash Sale của một lượt giữ không tồn tại, mang thêm trường đánh dấu mà bên nhận không đọc. */
    private OrderEventFixtures marked(String eventType) {
        return OrderEventFixtures.flashSale(eventType, 412, UUID.randomUUID()).with("recipientName", MARK)
                .with("recipientPhone", PHONE_MARK).with("note", OutboxFixtures.MARKS[5]);
    }

    private void send(String value) throws Exception {
        kafka.send(TOPIC, 0, "412", value).get(10, TimeUnit.SECONDS);
    }

    private static void await(String what, BooleanSupplier condition) throws InterruptedException {
        long limit = System.nanoTime() + Duration.ofSeconds(60).toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > limit) {
                throw new AssertionError("Hết giờ chờ: " + what);
            }
            Thread.sleep(50);
        }
    }

    /** Gửi một sự kiện hợp lệ phía sau và chờ dấu của nó: mọi thông điệp trước cùng partition đã được xử lý xong. */
    private void drain() throws Exception {
        OrderEventFixtures last = OrderEventFixtures.normal("OrderConfirmed", 1);
        send(last.json());
        await("sự kiện đánh dấu", () -> jdbc.queryForObject("SELECT count(*) FROM processed_events WHERE event_id = ?",
                Long.class, last.eventId()) == 1);
    }

    private List<ConsumerRecord<String, String>> deadLetterRecords() {
        Properties props = new Properties();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafkaContainer.getBootstrapServers());
        props.put(ConsumerConfig.GROUP_ID_CONFIG, "test-reader-" + UUID.randomUUID());
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        List<ConsumerRecord<String, String>> records = new ArrayList<>();
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(props)) {
            consumer.subscribe(List.of(DLT));
            long deadline = System.nanoTime() + Duration.ofSeconds(3).toNanos();
            while (System.nanoTime() < deadline) {
                consumer.poll(Duration.ofMillis(300)).forEach(records::add);
            }
        }
        return records;
    }

    private void assertNothingLeaked() {
        assertThat(logs.text()).doesNotContain(OutboxFixtures.MARKS);
        for (ConsumerRecord<String, String> record : deadLetterRecords()) {
            for (Header header : record.headers()) {
                String text = header.value() == null ? "" : new String(header.value(), StandardCharsets.UTF_8);
                assertThat(text).as("header %s", header.key()).doesNotContain(OutboxFixtures.MARKS)
                        .doesNotContain("Failing row contains");
            }
        }
    }

    @Test
    void successDuplicateAndWarningsLeakNothing() throws Exception {
        OrderEventFixtures unknown = marked("OrderCreated");

        send(unknown.json());
        send(unknown.json());
        send(marked("OrderCancelled").json());
        drain();

        assertThat(logs.text()).as("nhật ký được bắt").contains("Không có lượt giữ");
        assertNothingLeaked();
    }

    @Test
    void brokenMessagesLeakNothing() throws Exception {
        String truncated = "{\"eventId\":\"" + UUID.randomUUID() + "\",\"recipientName\":\"" + MARK
                + "\",\"recipientPhone\":" + PHONE_MARK;
        String badEventId = marked("OrderCreated").with("eventId", MARK).json();
        String badReservation = marked("OrderCreated").with("reservationId", MARK).json();
        String badOrderId = marked("OrderCreated").with("orderId", MARK).json();
        String badType = marked("OrderCreated").with("orderType", MARK).json();

        send(truncated);
        send(badEventId);
        send(badReservation);
        send(badOrderId);
        send(badType);
        drain();

        assertThat(deadLetterRecords()).extracting(ConsumerRecord::value)
                .contains(truncated, badEventId, badReservation, badOrderId, badType);
        assertNothingLeaked();
    }

    @Test
    void aDatabaseFailureLeaksNothing() throws Exception {
        // Lỗi PostgreSQL in cả dòng bị từ chối, trong đó có cột event_type mang chuỗi đánh dấu
        jdbc.execute("ALTER TABLE processed_events ADD CONSTRAINT " + REJECT_CONSTRAINT + " CHECK (event_type <> '"
                + MARK + "') NOT VALID");
        OrderEventFixtures event = OrderEventFixtures.normal(MARK, 412);

        send(event.json());
        await("vào topic thông điệp hỏng", () -> deadLetterRecords().stream()
                .anyMatch(r -> r.value().equals(event.json())));

        // Đẩy vào topic thành công thì spring-kafka không ghi nhật ký: bằng chứng lỗi đã đi đúng đường là header
        assertThat(deadLetterRecords()).filteredOn(r -> r.value().equals(event.json())).singleElement()
                .satisfies(r -> assertThat(new String(
                        r.headers().lastHeader("kafka_dlt-exception-message").value(), StandardCharsets.UTF_8))
                                .contains(event.eventId().toString()).contains("sqlState=23514"));
        assertNothingLeaked();
    }
}
