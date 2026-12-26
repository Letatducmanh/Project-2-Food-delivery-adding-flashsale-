package vn.giaodoan.flashsale.release;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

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

import vn.giaodoan.flashsale.redis.FlashSaleKeys;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;
import vn.giaodoan.flashsale.support.KafkaTestSupport;
import vn.giaodoan.flashsale.support.LogCapture;
import vn.giaodoan.flashsale.support.OrderEventFixtures;
import vn.giaodoan.flashsale.support.ScriptSpyConfig;
import vn.giaodoan.flashsale.support.ScriptSpyRedisTemplate;

/**
 * Redis ngừng lâu hơn ba lần thử trong lúc hoàn kho (tính năng 015, T053; US2-13; FR-209, SC-004): không gì đổi, không vào
 * topic thông điệp hỏng; Redis trở lại thì hoàn đúng một lần. Kafka riêng của lớp.
 */
@Tag("kafka")
@TestPropertySource(properties = {
        "spring.kafka.admin.auto-create=true",
        "spring.kafka.listener.auto-startup=true",
        "app.flashsale.order-events.dependency-retry-interval=300ms"})
@Import({ReleaseRedisDownTest.OwnKafka.class, ScriptSpyConfig.class})
@DirtiesContext
class ReleaseRedisDownTest extends FlashSaleIntegrationTest {

    private static final String DLT = "order-events.flashsale-service.DLT";
    private static final long ORDER = 412;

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
    @Autowired
    private ScriptSpyRedisTemplate spy;

    private long itemId;

    /** Lượt giữ 3 suất của khách 501 đã có đơn, cùng 2 suất của khách 502 chưa có đơn. */
    private UUID soldItem() {
        itemId = loadedItem(activeSession(), 901, 10, 5, null);
        insert(502, 2, "RESERVED", null);
        UUID id = insert(501, 3, "ORDERED", ORDER);
        jdbc.update("UPDATE flash_sale_items SET sold_quantity = 5 WHERE id = ?", itemId);
        redis.opsForValue().set(FlashSaleKeys.stock(itemId), "5");
        redis.opsForSet().add(FlashSaleKeys.buyers(itemId), "501", "502");
        return id;
    }

    private UUID insert(long customerId, int quantity, String status, Long orderId) {
        UUID id = UUID.randomUUID();
        Instant now = clock.instant();
        jdbc.update("""
                INSERT INTO flash_sale_reservations (id, item_id, customer_id, unit_price, quantity, status, order_id,
                    expires_at, created_at, ordered_at)
                VALUES (?, ?, ?, 30000, ?, ?, ?, ?, ?, ?)""", id, itemId, customerId, quantity, status, orderId,
                now.plusSeconds(300).atOffset(ZoneOffset.UTC), now.atOffset(ZoneOffset.UTC),
                orderId == null ? null : now.atOffset(ZoneOffset.UTC));
        return id;
    }

    private String status(UUID id) {
        return jdbc.queryForObject("SELECT status FROM flash_sale_reservations WHERE id = ?", String.class, id);
    }

    private long processed() {
        return jdbc.queryForObject("SELECT count(*) FROM processed_events", Long.class);
    }

    private List<KafkaTestSupport.Message> deadLetters() {
        return KafkaTestSupport.read(kafkaContainer, DLT, Duration.ofSeconds(3), messages -> false);
    }

    /** Chờ tới khi điều kiện đúng hoặc hết giờ; không ném, để khẳng định phía sau là nơi báo đỏ. */
    private static void waitFor(Duration maxWait, BooleanSupplier condition) throws InterruptedException {
        long limit = System.nanoTime() + maxWait.toNanos();
        while (!condition.getAsBoolean() && System.nanoTime() < limit) {
            Thread.sleep(50);
        }
    }

    @Test
    void redisDownForLongerThanThreeAttemptsLosesNothing() throws Exception {
        UUID id = soldItem();
        OrderEventFixtures event = OrderEventFixtures.flashSale("OrderCancelled", ORDER, id);
        spy.resetCounts();

        try (LogCapture logs = new LogCapture()) {
            pauseRedis();
            kafka.send(OrderEventFixtures.TOPIC, 0, "412", event.json()).get(10, TimeUnit.SECONDS);
            waitFor(Duration.ofSeconds(30), () -> spy.rollbacks() >= 5);

            assertThat(status(id)).as("chưa hoàn khi Redis còn ngừng").isEqualTo("ORDERED");
            assertThat(fixtures.soldQuantity(itemId)).isEqualTo(5);
            assertThat(processed()).isZero();
            assertThat(deadLetters()).isEmpty();
            assertThat(spy.rollbacks()).as("số lần đã thử script").isGreaterThan(3);

            unpauseRedis();
            waitFor(Duration.ofSeconds(30), () -> processed() == 1);

            assertThat(logs.text().lines().filter(line -> line.contains("Đang chờ Redis"))).hasSize(1);
        }

        assertThat(status(id)).isEqualTo("RELEASED");
        assertThat(jdbc.queryForObject("SELECT version FROM flash_sale_reservations WHERE id = ?", Integer.class, id))
                .isEqualTo(1);
        assertThat(fixtures.soldQuantity(itemId)).isEqualTo(2);
        assertThat(redis.opsForValue().get(FlashSaleKeys.stock(itemId))).as("cộng lại đúng một lần").isEqualTo("8");
        assertThat(redis.opsForSet().members(FlashSaleKeys.buyers(itemId))).containsExactly("502");
        assertThat(processed()).isEqualTo(1);
        assertThat(deadLetters()).isEmpty();
    }
}
