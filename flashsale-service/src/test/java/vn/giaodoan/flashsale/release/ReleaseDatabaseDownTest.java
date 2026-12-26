package vn.giaodoan.flashsale.release;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.AbstractMessageListenerContainer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.RetryListener;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.kafka.KafkaContainer;

import vn.giaodoan.flashsale.orderevent.OrderEventListener;
import vn.giaodoan.flashsale.redis.FlashSaleKeys;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;
import vn.giaodoan.flashsale.support.KafkaTestSupport;
import vn.giaodoan.flashsale.support.OrderEventFixtures;
import vn.giaodoan.flashsale.support.TcpRelay;

/**
 * Cơ sở dữ liệu của service ngừng lâu hơn ba lần thử (tính năng 015, T054; FR-209; research.md D244): sự kiện không vào
 * topic thông điệp hỏng, mở lại thì được xử lý đúng một lần. Service nối PostgreSQL qua {@link TcpRelay}; lúc đang chặn, test
 * đọc bằng kết nối trực tiếp. Kafka riêng của lớp.
 */
@Tag("kafka")
@TestPropertySource(properties = {
        "spring.kafka.admin.auto-create=true",
        "spring.kafka.listener.auto-startup=true",
        "app.flashsale.order-events.dependency-retry-interval=300ms"})
@Import(ReleaseDatabaseDownTest.OwnInfrastructure.class)
@DirtiesContext
class ReleaseDatabaseDownTest extends FlashSaleIntegrationTest {

    private static final String DLT = "order-events.flashsale-service.DLT";
    /** Ba lần thử của "lỗi khác" mất khoảng 11 giây: ba lần chờ kết nối 3 giây và hai lần nghỉ 1 giây. */
    private static final Duration OUTAGE = Duration.ofSeconds(15);

    @TestConfiguration(proxyBeanMethods = false)
    static class OwnInfrastructure {

        @Bean(destroyMethod = "stop")
        KafkaContainer ownKafka() {
            return KafkaTestSupport.newContainer();
        }

        @Bean(destroyMethod = "close")
        TcpRelay databaseRelay() throws IOException {
            URI database = database();
            return new TcpRelay(database.getHost(), database.getPort());
        }

        @Bean
        DynamicPropertyRegistrar ownInfrastructureProperties(KafkaContainer ownKafka, TcpRelay databaseRelay) {
            URI database = database();
            String relayed = postgresJdbcUrl().replace(database.getHost() + ":" + database.getPort(),
                    "127.0.0.1:" + databaseRelay.port());
            return registry -> {
                registry.add("spring.kafka.bootstrap-servers", ownKafka::getBootstrapServers);
                registry.add("spring.datasource.url", () -> relayed);
            };
        }

        private static URI database() {
            return URI.create(postgresJdbcUrl().substring("jdbc:".length()));
        }
    }

    @Autowired
    private KafkaContainer kafkaContainer;
    @Autowired
    private KafkaTemplate<String, String> kafka;
    @Autowired
    private TcpRelay databaseRelay;
    @Autowired
    private Environment environment;
    @Autowired
    private KafkaListenerEndpointRegistry listeners;

    /** Giá trị của bản ghi ở mỗi lần thử thất bại, do bộ xử lý lỗi thật báo. */
    private final List<String> failedDeliveries = new CopyOnWriteArrayList<>();

    private long itemId;

    @AfterEach
    void databaseBack() {
        databaseRelay.unblock();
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

    /**
     * Đếm ở bộ xử lý lỗi: khi không mở được giao dịch thì {@code IdempotentEventProcessor} không bao giờ được gọi tới, nên
     * không đếm được bằng spy trên bean đó.
     */
    private void countFailedDeliveries() {
        AbstractMessageListenerContainer<?, ?> container = (AbstractMessageListenerContainer<?, ?>) listeners
                .getListenerContainer(OrderEventListener.LISTENER_ID);
        RetryListener counter = (record, exception, attempt) -> failedDeliveries.add((String) record.value());
        ((DefaultErrorHandler) container.getCommonErrorHandler()).setRetryListeners(counter);
    }

    private long attempts(UUID reservationId) {
        return failedDeliveries.stream().filter(value -> value.contains(reservationId.toString())).count();
    }

    private void send(int partition, OrderEventFixtures event) throws Exception {
        kafka.send(OrderEventFixtures.TOPIC, partition, "412", event.json()).get(10, TimeUnit.SECONDS);
    }

    private List<KafkaTestSupport.Message> deadLetters() {
        return KafkaTestSupport.read(kafkaContainer, DLT, Duration.ofSeconds(3), messages -> false);
    }

    private static void waitFor(Duration maxWait, BooleanSupplier condition) throws InterruptedException {
        long limit = System.nanoTime() + maxWait.toNanos();
        while (!condition.getAsBoolean() && System.nanoTime() < limit) {
            Thread.sleep(50);
        }
    }

    @Test
    void anOutageLongerThanThreeAttemptsLosesNoEvent() throws Exception {
        itemId = loadedItem(activeSession(), 901, 10, 5, null);
        UUID waitingForItsOrder = insert(502, 2, "RESERVED", null);
        UUID cancelled = insert(501, 3, "ORDERED", 412L);
        jdbc.update("UPDATE flash_sale_items SET sold_quantity = 5 WHERE id = ?", itemId);
        redis.opsForValue().set(FlashSaleKeys.stock(itemId), "5");
        redis.opsForSet().add(FlashSaleKeys.buyers(itemId), "501", "502");
        JdbcTemplate direct = new JdbcTemplate(new DriverManagerDataSource(postgresJdbcUrl(),
                environment.getRequiredProperty("spring.datasource.username"),
                environment.getRequiredProperty("spring.datasource.password")));

        countFailedDeliveries();

        databaseRelay.block();
        long blockedAt = System.nanoTime();
        send(0, OrderEventFixtures.flashSale("OrderCancelled", 412, cancelled));
        send(1, OrderEventFixtures.flashSale("OrderCreated", 413, waitingForItsOrder));
        waitFor(OUTAGE, () -> false);

        assertThat(deadLetters()).isEmpty();
        waitFor(Duration.ofSeconds(30), () -> attempts(cancelled) > 3 && attempts(waitingForItsOrder) > 3);
        assertThat(attempts(cancelled)).as("số lần thử OrderCancelled").isGreaterThan(3);
        assertThat(attempts(waitingForItsOrder)).as("số lần thử OrderCreated").isGreaterThan(3);
        assertThat(direct.queryForList("SELECT status FROM flash_sale_reservations ORDER BY customer_id",
                String.class)).containsExactly("ORDERED", "RESERVED");
        assertThat(direct.queryForObject("SELECT count(*) FROM processed_events", Long.class)).isZero();
        assertThat(Duration.ofNanos(System.nanoTime() - blockedAt)).isGreaterThanOrEqualTo(OUTAGE);

        databaseRelay.unblock();
        waitFor(Duration.ofSeconds(60),
                () -> direct.queryForObject("SELECT count(*) FROM processed_events", Long.class) == 2);

        assertThat(direct.queryForList(
                "SELECT status || ' ' || order_id || ' ' || version FROM flash_sale_reservations ORDER BY customer_id",
                String.class)).containsExactly("RELEASED 412 1", "ORDERED 413 1");
        assertThat(direct.queryForObject("SELECT sold_quantity FROM flash_sale_items WHERE id = ?", Integer.class,
                itemId)).isEqualTo(2);
        assertThat(redis.opsForValue().get(FlashSaleKeys.stock(itemId))).isEqualTo("8");
        assertThat(redis.opsForSet().members(FlashSaleKeys.buyers(itemId))).containsExactly("502");
        assertThat(direct.queryForObject("SELECT count(*) FROM processed_events", Long.class)).isEqualTo(2);
        assertThat(deadLetters()).isEmpty();
    }
}
