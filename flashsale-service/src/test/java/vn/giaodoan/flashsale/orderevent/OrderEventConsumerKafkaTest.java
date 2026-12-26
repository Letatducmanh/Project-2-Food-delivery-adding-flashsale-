package vn.giaodoan.flashsale.orderevent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.admin.OffsetSpec;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.MessageListenerContainer;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.kafka.KafkaContainer;

import vn.giaodoan.event.consumer.IdempotentEventProcessor;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;
import vn.giaodoan.flashsale.support.KafkaTestSupport;
import vn.giaodoan.flashsale.support.OrderEventFixtures;

/**
 * Bên nhận {@code order-events} qua Kafka thật (tính năng 015, T038; FR-109, FR-120, FR-406). Bộ nghe KHÔNG tự chạy: ca đầu
 * tiên gửi dữ liệu vào topic rồi mới bật bộ nghe qua registry, nên topic chắc chắn đã có sự kiện từ trước khi có bên nhận.
 */
@Tag("kafka")
@TestPropertySource(properties = {
        "spring.kafka.admin.auto-create=true",
        "app.consumer.retry.interval=100ms"})
@Import(OrderEventConsumerKafkaTest.OwnKafka.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@DirtiesContext
class OrderEventConsumerKafkaTest extends FlashSaleIntegrationTest {

    private static final String TOPIC = OrderEventFixtures.TOPIC;
    private static final String GROUP = "flashsale-service";
    private static final String DLT = "order-events.flashsale-service.DLT";

    @TestConfiguration(proxyBeanMethods = false)
    static class OwnKafka {

        @Bean(destroyMethod = "stop")
        KafkaContainer ownKafka() throws Exception {
            KafkaContainer container = KafkaTestSupport.newContainer();
            try (Admin admin = admin(container)) {
                admin.createTopics(List.of(new NewTopic(TOPIC, 3, (short) 1))).all().get(30, TimeUnit.SECONDS);
            }
            return container;
        }

        @Bean
        DynamicPropertyRegistrar ownKafkaProperties(KafkaContainer ownKafka) {
            return registry -> registry.add("spring.kafka.bootstrap-servers", ownKafka::getBootstrapServers);
        }
    }

    private static Admin admin(KafkaContainer container) {
        return Admin.create(Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, container.getBootstrapServers()));
    }

    @Autowired
    private KafkaContainer kafkaContainer;
    @Autowired
    private KafkaTemplate<String, String> kafka;
    @Autowired
    private KafkaListenerEndpointRegistry listeners;

    @MockitoSpyBean
    private IdempotentEventProcessor processor;
    @MockitoSpyBean
    private OrderEventHandler handler;

    private long itemId;
    private long customer;

    @BeforeEach
    void oneItem() {
        itemId = fixtures.insertApprovedItem(activeSession().id(), 901, 100, 1, null);
        customer = 500;
    }

    // ---------------------------------------------------------------- công cụ

    private MessageListenerContainer container() {
        return listeners.getListenerContainer(OrderEventListener.LISTENER_ID);
    }

    private void ensureListening() {
        if (!container().isRunning()) {
            container().start();
        }
    }

    private void send(int partition, String value) throws Exception {
        kafka.send(TOPIC, partition, "412", value).get(10, TimeUnit.SECONDS);
    }

    private UUID reserved() {
        UUID id = UUID.randomUUID();
        Instant now = clock.instant();
        jdbc.update("""
                INSERT INTO flash_sale_reservations (id, item_id, customer_id, unit_price, quantity, status, expires_at,
                    created_at)
                VALUES (?, ?, ?, 30000, 1, 'RESERVED', ?, ?)""", id, itemId, ++customer,
                now.plusSeconds(300).atOffset(ZoneOffset.UTC), now.atOffset(ZoneOffset.UTC));
        return id;
    }

    private String status(UUID id) {
        return jdbc.queryForObject("SELECT status FROM flash_sale_reservations WHERE id = ?", String.class, id);
    }

    private int version(UUID id) {
        return jdbc.queryForObject("SELECT version FROM flash_sale_reservations WHERE id = ?", Integer.class, id);
    }

    private static void await(String what, BooleanSupplier condition) throws InterruptedException {
        long limit = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > limit) {
                throw new AssertionError("Hết giờ chờ: " + what);
            }
            Thread.sleep(50);
        }
    }

    /** Vị trí cuối của từng partition, hoặc vị trí nhóm đã xác nhận đọc. */
    private Map<Integer, Long> offsets(boolean committed) {
        try (Admin admin = admin(kafkaContainer)) {
            Map<Integer, Long> result = new TreeMap<>();
            if (committed) {
                Map<TopicPartition, OffsetAndMetadata> read = admin.listConsumerGroupOffsets(GROUP)
                        .partitionsToOffsetAndMetadata().get(10, TimeUnit.SECONDS);
                read.forEach((partition, offset) -> {
                    if (partition.topic().equals(TOPIC) && offset != null) {
                        result.put(partition.partition(), offset.offset());
                    }
                });
            } else {
                Map<TopicPartition, OffsetSpec> latest = new java.util.HashMap<>();
                for (int i = 0; i < 3; i++) {
                    latest.put(new TopicPartition(TOPIC, i), OffsetSpec.latest());
                }
                admin.listOffsets(latest).all().get(10, TimeUnit.SECONDS)
                        .forEach((partition, info) -> result.put(partition.partition(), info.offset()));
            }
            return result;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private List<ConsumerRecord<String, String>> deadLetters() {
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

    // ---------------------------------------------------------------- các ca

    @Test
    @Order(1)
    void eventsAlreadyInTheTopicAreReadFromTheStart() throws Exception {
        assertThat(container().isRunning()).as("bộ nghe chưa chạy").isFalse();
        List<UUID> reservations = new ArrayList<>();
        for (int partition = 0; partition < 3; partition++) {
            UUID id = reserved();
            reservations.add(id);
            send(partition, OrderEventFixtures.flashSale("OrderCreated", 400 + partition, id).json());
        }
        assertThat(offsets(true)).as("nhóm chưa đọc gì").isEmpty();
        assertThat(offsets(false)).containsExactly(Map.entry(0, 1L), Map.entry(1, 1L), Map.entry(2, 1L));

        ensureListening();

        await("đã đọc qua mọi sự kiện", () -> offsets(true).equals(offsets(false)));
        for (UUID id : reservations) {
            assertThat(status(id)).isEqualTo("ORDERED");
        }
        assertThat(deadLetters()).isEmpty();
    }

    @Test
    @Order(2)
    void theSameEventDeliveredAgainIsNotProcessedTwice() throws Exception {
        ensureListening();
        UUID id = reserved();
        OrderEventFixtures event = OrderEventFixtures.flashSale("OrderCreated", 500, id);
        UUID marker = reserved();

        send(1, event.json());
        send(1, event.json());
        send(1, OrderEventFixtures.flashSale("OrderCreated", 501, marker).json());

        await("sự kiện sau", () -> status(marker).equals("ORDERED"));
        verify(handler, times(1)).handle(argThat(e -> e.eventId().equals(event.eventId())));
        assertThat(version(id)).isEqualTo(1);
    }

    @Test
    @Order(3)
    void aBrokenMessageGoesToTheDeadLetterTopicAtOnceAndLaterEventsAreStillProcessed() throws Exception {
        ensureListening();
        UUID id = reserved();
        String notJson = "khong-phai-json-" + UUID.randomUUID();
        String missingOrderId = OrderEventFixtures.flashSale("OrderCreated", 600, id).without("orderId").json();

        send(0, notJson);
        send(0, missingOrderId);
        send(0, OrderEventFixtures.flashSale("OrderCreated", 600, id).json());

        await("sự kiện sau", () -> status(id).equals("ORDERED"));
        assertThat(deadLetters()).extracting(ConsumerRecord::value).contains(notJson, missingOrderId);
        verify(processor, times(1)).process(eq(TOPIC), eq(notJson), any());
        verify(processor, times(1)).process(eq(TOPIC), eq(missingOrderId), any());
    }

    @Test
    @Order(4)
    void anyOtherErrorIsTriedThreeTimesThenGoesToTheDeadLetterTopic() throws Exception {
        ensureListening();
        UUID failing = reserved();
        OrderEventFixtures event = OrderEventFixtures.flashSale("OrderCreated", 700, failing);
        doThrow(new IllegalStateException("chi-tiet-loi-goc")).when(handler)
                .handle(argThat(e -> e != null && e.eventId().equals(event.eventId())));
        UUID marker = reserved();

        send(2, event.json());
        send(2, OrderEventFixtures.flashSale("OrderCreated", 701, marker).json());

        await("sự kiện sau", () -> status(marker).equals("ORDERED"));
        verify(processor, times(3)).process(eq(TOPIC), eq(event.json()), any());
        assertThat(status(failing)).isEqualTo("RESERVED");
        assertThat(deadLetters()).filteredOn(r -> r.value().equals(event.json())).singleElement()
                .satisfies(r -> assertThat(new String(
                        r.headers().lastHeader("kafka_dlt-exception-message").value(), StandardCharsets.UTF_8))
                                .contains(failing.toString()).contains("lỗi=IllegalStateException")
                                .doesNotContain("chi-tiet-loi-goc"));
    }
}
