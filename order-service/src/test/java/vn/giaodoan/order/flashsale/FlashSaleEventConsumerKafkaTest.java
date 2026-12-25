package vn.giaodoan.order.flashsale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.admin.OffsetSpec;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;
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

import vn.giaodoan.order.support.FlashSaleEventFixtures;
import vn.giaodoan.order.support.KafkaTestSupport;
import vn.giaodoan.order.support.OrderIntegrationTest;

/**
 * Bên nhận {@code flashsale-events} qua Kafka thật (tính năng 015, T017; US1-9, 10, A12; FR-101, FR-103, FR-109, FR-406).
 * Bộ nghe KHÔNG tự chạy: ca đầu tiên gửi dữ liệu vào topic rồi mới bật bộ nghe qua registry, nên topic chắc chắn đã có
 * sẵn sự kiện từ trước khi có bên nhận.
 */
@Tag("kafka")
@TestPropertySource(properties = {
        "spring.kafka.admin.auto-create=true",
        "app.flashsale-order.consumer.dependency-retry-interval=300ms",
        "app.consumer.retry.interval=100ms",
        "resilience4j.circuitbreaker.configs.default.waitDurationInOpenState=1s"})
@Import(FlashSaleEventConsumerKafkaTest.OwnKafka.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@DirtiesContext
class FlashSaleEventConsumerKafkaTest extends OrderIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");
    private static final String TOPIC = FlashSaleEventFixtures.TOPIC;
    private static final String GROUP = "order-service-flashsale";
    private static final String DLT = "flashsale-events.order-service-flashsale.DLT";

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
    private FlashSaleOrderService service;

    @BeforeEach
    void setUp() {
        clock.setInstant(NOW);
        RESTAURANT.putOpenRestaurant(144, "Quán Cơm Tấm Ba Ghiền", 77, 15_000)
                .putSellableDish(901, 144, "Cơm tấm sườn bì chả", 50_000);
    }

    // ---------------------------------------------------------------- công cụ

    private MessageListenerContainer container() {
        return listeners.getListenerContainer(FlashSaleEventListener.LISTENER_ID);
    }

    private void ensureListening() {
        if (!container().isRunning()) {
            container().start();
        }
    }

    private void send(int partition, String value) throws Exception {
        kafka.send(TOPIC, partition, "144", value).get(10, TimeUnit.SECONDS);
    }

    private void send(int partition, FlashSaleEventFixtures event) throws Exception {
        send(partition, event.json());
    }

    private long ordersOf(FlashSaleEventFixtures event) {
        return jdbc.queryForObject("SELECT count(*) FROM orders WHERE flash_sale_reservation_id = ?", Long.class,
                event.reservationId());
    }

    private long orders() {
        return jdbc.queryForObject("SELECT count(*) FROM orders", Long.class);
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
            Map<Integer, Long> result = new java.util.TreeMap<>();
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

    private List<String> deadLetters() {
        return KafkaTestSupport.read(kafkaContainer, DLT, Duration.ofSeconds(3), messages -> false).stream()
                .map(KafkaTestSupport.Message::value).toList();
    }

    private static boolean contains(List<String> values, UUID reservationId) {
        return values.stream().anyMatch(v -> v.contains(reservationId.toString()));
    }

    // ---------------------------------------------------------------- các ca

    @Test
    @Order(1)
    void eventsAlreadyInTheTopicAreReadFromTheStartAndSkippedWithoutBlocking() throws Exception {
        assertThat(container().isRunning()).as("bộ nghe chưa chạy").isFalse();
        List<FlashSaleEventFixtures> old = new ArrayList<>();
        List<FlashSaleEventFixtures> live = new ArrayList<>();
        for (int partition = 0; partition < 3; partition++) {
            send(partition, "{\"eventId\":\"" + UUID.randomUUID() + "\",\"eventType\":\"FlashSaleSessionStarted\","
                    + "\"occurredAt\":\"2026-12-20T10:00:00Z\",\"sessionId\":7}");
            FlashSaleEventFixtures expired = FlashSaleEventFixtures.reserved()
                    .expiresAt(NOW.minusSeconds(3_600));
            old.add(expired);
            send(partition, expired);
            // Một lượt còn hạn đứng SAU các sự kiện cũ: chỉ có đơn khi bộ nghe đã đi qua chúng
            FlashSaleEventFixtures sentinel = FlashSaleEventFixtures.reserved().expiresAt(NOW.plusSeconds(300));
            live.add(sentinel);
            send(partition, sentinel);
        }
        assertThat(offsets(true)).as("nhóm chưa đọc gì").isEmpty();
        assertThat(offsets(false)).containsExactly(Map.entry(0, 3L), Map.entry(1, 3L), Map.entry(2, 3L));

        ensureListening();

        await("đã đọc qua mọi sự kiện cũ", () -> offsets(true).equals(offsets(false)));
        assertThat(orders()).isEqualTo(3);
        for (FlashSaleEventFixtures event : live) {
            assertThat(ordersOf(event)).isEqualTo(1);
        }
        for (FlashSaleEventFixtures event : old) {
            assertThat(ordersOf(event)).isZero();
        }
        assertThat(deadLetters()).isEmpty();
    }

    @Test
    @Order(2)
    void aBrokenMessageGoesToTheDeadLetterTopicAtOnceAndLaterEventsAreStillProcessed() throws Exception {
        ensureListening();
        String notJson = "khong-phai-json-" + UUID.randomUUID();
        String missingField = FlashSaleEventFixtures.reserved().without("salePrice").json();
        FlashSaleEventFixtures good = FlashSaleEventFixtures.reserved();

        send(0, notJson);
        send(0, missingField);
        send(0, good);

        await("đơn của sự kiện sau", () -> ordersOf(good) == 1);
        assertThat(deadLetters()).contains(notJson, missingField);
        verify(service, times(1)).process(TOPIC, notJson);
        verify(service, times(1)).process(TOPIC, missingField);
        assertThat(orders()).isEqualTo(1);
    }

    @Test
    @Order(3)
    void anotherEventForAReservationThatAlreadyHasAnOrderIsNotADeadLetter() throws Exception {
        ensureListening();
        FlashSaleEventFixtures first = FlashSaleEventFixtures.reserved();
        FlashSaleEventFixtures again = first.withNewEventId();
        FlashSaleEventFixtures marker = FlashSaleEventFixtures.reserved();

        send(1, first);
        send(1, again);
        send(1, marker);

        await("đơn của sự kiện sau", () -> ordersOf(marker) == 1);
        assertThat(orders()).isEqualTo(2);
        assertThat(contains(deadLetters(), first.reservationId())).isFalse();
    }

    @Test
    @Order(4)
    void aDependencyFailingMoreThanThreeTimesStillIsNotADeadLetter() throws Exception {
        ensureListening();
        RESTAURANT.respondWithStatus(503);
        FlashSaleEventFixtures event = FlashSaleEventFixtures.reserved();
        send(2, event);

        await("hơn 3 lần thử", () -> org.mockito.Mockito.mockingDetails(service).getInvocations().stream()
                .filter(i -> i.getMethod().getName().equals("process") && i.getArgument(1).equals(event.json()))
                .count() > 4);
        assertThat(contains(deadLetters(), event.reservationId())).isFalse();
        RESTAURANT.respondWithStatus(0);

        await("đơn", () -> ordersOf(event) == 1);
    }

    @Test
    @Order(5)
    void aLaterEventOnTheSamePartitionThatExpiresWhileWaitingIsSkipped() throws Exception {
        ensureListening();
        RESTAURANT.respondWithStatus(503);
        FlashSaleEventFixtures first = FlashSaleEventFixtures.reserved().expiresAt(NOW.plusSeconds(600));
        FlashSaleEventFixtures later = FlashSaleEventFixtures.reserved().expiresAt(NOW.plusSeconds(60));
        send(0, first);
        send(0, later);
        await("lượt đầu đang thử lại", () -> RESTAURANT.requestCount() >= 1);

        clock.advance(Duration.ofSeconds(120));
        RESTAURANT.respondWithStatus(0);

        await("đơn của lượt đầu", () -> ordersOf(first) == 1);
        await("đã đọc qua lượt sau", () -> offsets(true).equals(offsets(false)));
        assertThat(ordersOf(later)).isZero();
        assertThat(contains(deadLetters(), later.reservationId())).isFalse();
    }
}
