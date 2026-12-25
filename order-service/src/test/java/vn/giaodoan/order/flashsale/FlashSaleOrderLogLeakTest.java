package vn.giaodoan.order.flashsale;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.AlterConfigOp;
import org.apache.kafka.clients.admin.ConfigEntry;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.config.ConfigResource;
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

import vn.giaodoan.order.support.FlashSaleEventFixtures;
import vn.giaodoan.order.support.KafkaTestSupport;
import vn.giaodoan.order.support.LogCapture;
import vn.giaodoan.order.support.OrderIntegrationTest;

/**
 * Không có tên, điện thoại, địa chỉ người nhận trong nhật ký và trong header của topic thông điệp hỏng (tính năng 015,
 * T020; SC-012, FR-403). Người nhận của mọi sự kiện là chuỗi đánh dấu. Giá trị của thông điệp hỏng giữ nguyên bản (đó là
 * dữ liệu, không phải nhật ký).
 */
@Tag("kafka")
@TestPropertySource(properties = {
        "spring.kafka.listener.auto-startup=true",
        "spring.kafka.admin.auto-create=true",
        "app.flashsale-order.consumer.dependency-retry-interval=300ms",
        "app.consumer.retry.interval=100ms",
        "resilience4j.circuitbreaker.configs.default.waitDurationInOpenState=1s"})
@Import(FlashSaleOrderLogLeakTest.OwnKafka.class)
@DirtiesContext
class FlashSaleOrderLogLeakTest extends OrderIntegrationTest {

    private static final String TOPIC = FlashSaleEventFixtures.TOPIC;
    private static final String DLT = "flashsale-events.order-service-flashsale.DLT";
    private static final String REJECT_CONSTRAINT = "ck_test_reject_marked_name";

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
    void setUp() {
        clock.setInstant(Instant.parse("2026-12-25T10:00:00Z"));
        RESTAURANT.putOpenRestaurant(144, "Quán Cơm Tấm Ba Ghiền", 77, 15_000)
                .putSellableDish(901, 144, "Cơm tấm sườn bì chả", 50_000);
        logs = new LogCapture();
    }

    @AfterEach
    void tearDown() {
        logs.close();
        jdbc.execute("ALTER TABLE orders DROP CONSTRAINT IF EXISTS " + REJECT_CONSTRAINT);
    }

    private void send(String value) throws Exception {
        kafka.send(TOPIC, 0, "144", value).get(10, TimeUnit.SECONDS);
    }

    private long orders() {
        return jdbc.queryForObject("SELECT count(*) FROM orders", Long.class);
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

    /** Gửi một sự kiện hợp lệ phía sau và chờ đơn của nó: mọi thông điệp trước đã được xử lý xong. */
    private void drain() throws Exception {
        FlashSaleEventFixtures marker = FlashSaleEventFixtures.reserved();
        send(marker.json());
        await("đơn đánh dấu", () -> jdbc.queryForObject(
                "SELECT count(*) FROM orders WHERE flash_sale_reservation_id = ?", Long.class,
                marker.reservationId()) == 1);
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
        assertThat(logs.text()).doesNotContain(FlashSaleEventFixtures.MARKS);
        for (ConsumerRecord<String, String> record : deadLetterRecords()) {
            assertThat(record.key()).doesNotContain(FlashSaleEventFixtures.MARKS);
            for (Header header : record.headers()) {
                String text = header.value() == null ? "" : new String(header.value(), StandardCharsets.UTF_8);
                assertThat(text).as("header %s", header.key()).doesNotContain(FlashSaleEventFixtures.MARKS)
                        .doesNotContain("Failing row contains");
            }
        }
    }

    @Test
    void successDuplicateAndExpiredLeakNothing() throws Exception {
        FlashSaleEventFixtures event = FlashSaleEventFixtures.reserved();

        send(event.json());
        send(event.json());
        send(event.withNewEventId().json());
        send(FlashSaleEventFixtures.reserved().expiresAt(Instant.parse("2026-12-25T09:00:00Z")).json());
        drain();

        assertThat(orders()).isEqualTo(2);
        assertThat(logs.text()).as("nhật ký được bắt").contains("quá hạn");
        assertNothingLeaked();
    }

    @Test
    void brokenMessagesLeakNothing() throws Exception {
        String truncated = "{\"eventId\":\"" + UUID.randomUUID() + "\",\"recipientName\":\""
                + FlashSaleEventFixtures.NAME_MARK + "\",\"recipientPhone\":" + FlashSaleEventFixtures.PHONE_MARK;
        String badPhone = FlashSaleEventFixtures.reserved()
                .with("recipientPhone", FlashSaleEventFixtures.PHONE_MARK + "0000000").json();
        String badEventId = FlashSaleEventFixtures.reserved().with("eventId", FlashSaleEventFixtures.NAME_MARK).json();

        send(truncated);
        send(badPhone);
        send(badEventId);
        drain();

        assertThat(deadLetterRecords()).extracting(ConsumerRecord::value).contains(truncated, badPhone, badEventId);
        assertNothingLeaked();
    }

    @Test
    void aDatabaseFailureLeaksNothing() throws Exception {
        jdbc.execute("ALTER TABLE orders ADD CONSTRAINT " + REJECT_CONSTRAINT + " CHECK (recipient_name <> '"
                + FlashSaleEventFixtures.NAME_MARK + "') NOT VALID");
        FlashSaleEventFixtures event = FlashSaleEventFixtures.reserved();

        send(event.json());
        await("vào topic thông điệp hỏng", () -> deadLetterRecords().stream()
                .anyMatch(r -> r.value().contains(event.reservationId().toString())));

        assertThat(orders()).isZero();
        // Đẩy vào topic thành công thì spring-kafka không ghi nhật ký: bằng chứng lỗi đã đi đúng đường là header
        assertThat(deadLetterRecords()).filteredOn(r -> r.value().contains(event.reservationId().toString()))
                .singleElement()
                .satisfies(r -> assertThat(new String(
                        r.headers().lastHeader("kafka_dlt-exception-message").value(), StandardCharsets.UTF_8))
                                .contains(event.reservationId().toString()).contains("sqlState=23514"));
        assertNothingLeaked();
    }

    @Test
    void aFeignFailureLeaksNothing() throws Exception {
        RESTAURANT.respondWithStatus(503);
        send(FlashSaleEventFixtures.reserved().json());
        await("đã gọi 3 lần", () -> RESTAURANT.requestCount() >= 3);
        RESTAURANT.respondWithStatus(0);
        drain();

        assertThat(logs.text()).contains("order-lookup không dùng được");
        assertNothingLeaked();
    }

    /** Giới hạn cỡ thông điệp của topic thông điệp hỏng: 10 byte thì mọi lần gửi đều bị broker từ chối. */
    private void deadLetterTopicAccepts(boolean anything) throws Exception {
        AlterConfigOp op = anything
                ? new AlterConfigOp(new ConfigEntry("max.message.bytes", ""), AlterConfigOp.OpType.DELETE)
                : new AlterConfigOp(new ConfigEntry("max.message.bytes", "10"), AlterConfigOp.OpType.SET);
        try (Admin admin = Admin.create(
                Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, kafkaContainer.getBootstrapServers()))) {
            admin.incrementalAlterConfigs(Map.of(new ConfigResource(ConfigResource.Type.TOPIC, DLT), List.of(op)))
                    .all().get(10, TimeUnit.SECONDS);
        }
    }

    @Test
    void aFailedSendToTheDeadLetterTopicLeaksNothing() throws Exception {
        drain();
        String broken = FlashSaleEventFixtures.reserved().without("salePrice").json();
        deadLetterTopicAccepts(false);
        try {
            send(broken);
            await("gửi vào topic thông điệp hỏng thất bại", () -> logs.text().contains("Dead-letter publication"));
        } finally {
            deadLetterTopicAccepts(true);
        }
        drain();

        assertNothingLeaked();
    }
}
