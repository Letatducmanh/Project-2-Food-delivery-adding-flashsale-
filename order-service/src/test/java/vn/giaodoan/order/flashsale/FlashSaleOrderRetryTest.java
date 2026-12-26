package vn.giaodoan.order.flashsale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.AbstractMessageListenerContainer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.ListenerExecutionFailedException;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.utility.DockerImageName;

import vn.giaodoan.order.support.FlashSaleEventFixtures;
import vn.giaodoan.order.support.KafkaTestSupport;
import vn.giaodoan.order.support.OrderIntegrationTest;

/**
 * Thử lại và phân loại lỗi của bên nhận {@code flashsale-events} (tính năng 015, T014; US1-16, 17; FR-111, FR-403, D230).
 * Kafka và Redis RIÊNG của lớp; số lần thử và khoảng chờ kiểm trên bộ xử lý lỗi thật lấy từ registry.
 */
@Tag("kafka")
@TestPropertySource(properties = {
        "spring.kafka.listener.auto-startup=true",
        "spring.kafka.admin.auto-create=true",
        "app.flashsale-order.consumer.dependency-retry-interval=300ms",
        "app.consumer.retry.interval=100ms",
        "resilience4j.circuitbreaker.configs.default.waitDurationInOpenState=1s"})
@Import(FlashSaleOrderRetryTest.OwnInfrastructure.class)
@DirtiesContext
class FlashSaleOrderRetryTest extends OrderIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");
    private static final String TOPIC = FlashSaleEventFixtures.TOPIC;
    private static final String DLT = "flashsale-events.order-service-flashsale.DLT";
    private static final String CODE_KEY = "order:code-seq:261225";
    private static final String REJECT_CONSTRAINT = "ck_test_reject_marked_name";

    @TestConfiguration(proxyBeanMethods = false)
    static class OwnInfrastructure {

        @Bean(destroyMethod = "stop")
        KafkaContainer ownKafka() {
            return KafkaTestSupport.newContainer();
        }

        @Bean(destroyMethod = "stop")
        GenericContainer<?> ownRedis() {
            GenericContainer<?> redis = new GenericContainer<>(DockerImageName.parse("redis:8"))
                    .withExposedPorts(6379);
            redis.start();
            return redis;
        }

        @Bean
        DynamicPropertyRegistrar ownInfrastructureProperties(KafkaContainer ownKafka, GenericContainer<?> ownRedis) {
            return registry -> {
                registry.add("spring.kafka.bootstrap-servers", ownKafka::getBootstrapServers);
                registry.add("spring.data.redis.host", ownRedis::getHost);
                registry.add("spring.data.redis.port", () -> ownRedis.getMappedPort(6379));
            };
        }
    }

    @Autowired
    private KafkaContainer kafkaContainer;
    @Autowired
    private GenericContainer<?> ownRedis;
    @Autowired
    private KafkaTemplate<String, String> kafka;
    @Autowired
    private KafkaListenerEndpointRegistry listeners;
    @Autowired
    private CircuitBreakerRegistry circuitBreakers;
    @Autowired
    private FlashSaleEventListener listener;

    @BeforeEach
    void setUp() {
        clock.setInstant(NOW);
        ownRedisCli("FLUSHALL");
        circuitBreakers.getAllCircuitBreakers().forEach(CircuitBreaker::reset);
        jdbc.execute("ALTER TABLE orders DROP CONSTRAINT IF EXISTS " + REJECT_CONSTRAINT);
        RESTAURANT.putOpenRestaurant(144, "Quán Cơm Tấm Ba Ghiền", 77, 15_000)
                .putSellableDish(901, 144, "Cơm tấm sườn bì chả", 50_000);
    }

    // ---------------------------------------------------------------- công cụ

    private String ownRedisCli(String... args) {
        String[] command = new String[args.length + 1];
        command[0] = "redis-cli";
        System.arraycopy(args, 0, command, 1, args.length);
        try {
            return ownRedis.execInContainer(command).getStdout().trim();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private void send(FlashSaleEventFixtures event) throws Exception {
        kafka.send(TOPIC, "144", event.json()).get(10, TimeUnit.SECONDS);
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

    private List<KafkaTestSupport.Message> deadLetters(FlashSaleEventFixtures event, Duration maxWait) {
        String id = event.reservationId().toString();
        return KafkaTestSupport.read(kafkaContainer, DLT, maxWait,
                messages -> messages.stream().anyMatch(m -> m.value().contains(id)))
                .stream().filter(m -> m.value().contains(id)).toList();
    }

    private void assertNotDead(FlashSaleEventFixtures event) {
        assertThat(deadLetters(event, Duration.ofSeconds(2))).as("không vào topic thông điệp hỏng").isEmpty();
    }

    // ---------------------------------------------------------------- phụ thuộc tạm thời

    @Test
    void restaurantServiceAnswering503IsRetriedUntilItRecoversAndThereIsExactlyOneOrder() throws Exception {
        RESTAURANT.respondWithStatus(503);
        FlashSaleEventFixtures event = FlashSaleEventFixtures.reserved();
        send(event);

        await("hơn 3 lần gọi", () -> RESTAURANT.requestCount() >= 4);
        assertNotDead(event);
        assertThat(orders()).isZero();
        RESTAURANT.respondWithStatus(0);

        await("đơn", () -> ordersOf(event) == 1);
        assertThat(orders()).isEqualTo(1);
    }

    @Test
    void aHangingRestaurantServiceIsRetriedAndThenSucceeds() throws Exception {
        RESTAURANT.delayMillis(3_000);
        FlashSaleEventFixtures event = FlashSaleEventFixtures.reserved();
        send(event);

        await("2 lần gọi", () -> RESTAURANT.requestCount() >= 2);
        assertThat(orders()).isZero();
        RESTAURANT.delayMillis(0);

        await("đơn", () -> ordersOf(event) == 1);
        assertNotDead(event);
    }

    @Test
    void anOpenCircuitIsATemporaryDependencyFailure() throws Exception {
        circuitBreakers.getAllCircuitBreakers().forEach(CircuitBreaker::reset);
        FlashSaleEventFixtures warmUp = FlashSaleEventFixtures.reserved();
        send(warmUp);
        await("đơn làm nóng", () -> ordersOf(warmUp) == 1);
        assertThat(circuitBreakers.getAllCircuitBreakers()).hasSize(1);
        CircuitBreaker breaker = circuitBreakers.getAllCircuitBreakers().iterator().next();
        breaker.transitionToForcedOpenState();
        int calls = RESTAURANT.requestCount();
        FlashSaleEventFixtures event = FlashSaleEventFixtures.reserved();
        send(event);

        Thread.sleep(2_000);
        assertThat(RESTAURANT.requestCount()).as("mạch mở thì không gọi").isEqualTo(calls);
        assertThat(ordersOf(event)).isZero();
        assertNotDead(event);
        breaker.transitionToClosedState();

        await("đơn", () -> ordersOf(event) == 1);
    }

    @Test
    void aRedisFailureWhenTakingTheOrderCodeIsATemporaryDependencyFailure() throws Exception {
        FlashSaleEventFixtures event = FlashSaleEventFixtures.reserved();
        ownRedis.getDockerClient().pauseContainerCmd(ownRedis.getContainerId()).exec();
        try {
            send(event);
            await("lần thử thứ 4", () -> RESTAURANT.requestCount() >= 4);
            assertThat(orders()).isZero();
            assertNotDead(event);
        } finally {
            ownRedis.getDockerClient().unpauseContainerCmd(ownRedis.getContainerId()).exec();
        }

        await("đơn", () -> ordersOf(event) == 1);
    }

    @Test
    void anOutageOutlastingTheReservationIsSkippedAndTheNextEventIsStillProcessed() throws Exception {
        RESTAURANT.respondWithStatus(503);
        FlashSaleEventFixtures expiring = FlashSaleEventFixtures.reserved().expiresAt(NOW.plusSeconds(60));
        FlashSaleEventFixtures next = FlashSaleEventFixtures.reserved().expiresAt(NOW.plusSeconds(600));
        send(expiring);
        send(next);
        await("đang thử lại", () -> RESTAURANT.requestCount() >= 1);

        clock.advance(Duration.ofSeconds(120));
        RESTAURANT.respondWithStatus(0);

        await("đơn của lượt sau", () -> ordersOf(next) == 1);
        assertThat(ordersOf(expiring)).isZero();
        assertNotDead(expiring);
    }

    // ---------------------------------------------------------------- lỗi khác

    @Test
    void anOtherFailureIsTriedThreeTimesThenGoesToTheDeadLetterTopic() throws Exception {
        RESTAURANT.reset();
        FlashSaleEventFixtures event = FlashSaleEventFixtures.reserved();
        send(event);

        assertThat(deadLetters(event, Duration.ofSeconds(30))).hasSize(1);
        assertThat(RESTAURANT.requestCount()).isEqualTo(3);
        assertThat(orders()).isZero();
    }

    @Test
    void runningOutOfOrderCodesIsAnOtherFailure() throws Exception {
        ownRedisCli("SET", CODE_KEY, "9999");
        FlashSaleEventFixtures event = FlashSaleEventFixtures.reserved();
        send(event);

        assertThat(deadLetters(event, Duration.ofSeconds(30))).hasSize(1);
        assertThat(ownRedisCli("GET", CODE_KEY)).as("đúng 3 lần lấy mã").isEqualTo("10002");
        assertThat(orders()).isZero();
    }

    // ---------------------------------------------------------------- bộ xử lý lỗi thật

    private AbstractMessageListenerContainer<?, ?> container() {
        return (AbstractMessageListenerContainer<?, ?>) listeners.getListenerContainer("order-flashsale-events");
    }

    /** Một lần thử thất bại: {@code true} khi bộ xử lý bỏ cuộc và chuyển bản ghi đi. */
    private boolean givesUp(long offset, RuntimeException failure) {
        DefaultErrorHandler handler = (DefaultErrorHandler) container().getCommonErrorHandler();
        ConsumerRecord<String, String> record = new ConsumerRecord<>(TOPIC, 0, offset, "k", "{}");
        return handler.handleOne(new ListenerExecutionFailedException("lỗi", failure), record,
                mock(Consumer.class), container());
    }

    private static Duration timed(Runnable action) {
        long start = System.nanoTime();
        action.run();
        return Duration.ofNanos(System.nanoTime() - start);
    }

    @Test
    void theRealErrorHandlerRetriesADependencyFailureWithoutLimitAtTheConfiguredInterval() {
        for (int i = 0; i < 10; i++) {
            Duration waited = timed(() -> assertThat(
                    givesUp(1_000_001, new FlashSaleDependencyUnavailableException("x"))).isFalse());
            assertThat(waited).isGreaterThanOrEqualTo(Duration.ofMillis(290));
        }
    }

    @Test
    void theRealErrorHandlerGivesUpOnAnOtherFailureAtTheThirdAttempt() {
        FlashSaleEventFailedException failure = new FlashSaleEventFailedException("x");

        assertThat(givesUp(1_000_002, failure)).isFalse();
        assertThat(timed(() -> assertThat(givesUp(1_000_002, failure)).isFalse()))
                .isBetween(Duration.ofMillis(90), Duration.ofMillis(290));
        assertThat(givesUp(1_000_002, failure)).isTrue();
    }

    @Test
    void aChangeOfFailureKindStartsTheCountAgain() {
        FlashSaleEventFailedException other = new FlashSaleEventFailedException("x");
        FlashSaleDependencyUnavailableException dependency = new FlashSaleDependencyUnavailableException("x");

        assertThat(givesUp(1_000_003, other)).isFalse();
        assertThat(givesUp(1_000_003, other)).isFalse();
        assertThat(givesUp(1_000_003, dependency)).isFalse();
        assertThat(givesUp(1_000_003, other)).isFalse();
        assertThat(givesUp(1_000_003, other)).isFalse();
        assertThat(givesUp(1_000_003, other)).isTrue();
    }

    // ---------------------------------------------------------------- ngoại lệ đã làm sạch

    private void deliverDirectly(FlashSaleEventFixtures event) {
        listener.onMessage(new ConsumerRecord<>(TOPIC, 0, 0, "144", event.json()));
    }

    private static void assertClean(Throwable thrown) {
        assertThat(thrown).hasNoCause();
        assertThat(thrown.getSuppressed()).isEmpty();
        assertThat(thrown.getMessage()).doesNotContain(FlashSaleEventFixtures.MARKS)
                .doesNotContain("Failing row contains");
    }

    @Test
    void theExceptionForADependencyFailureHasNoCause() {
        RESTAURANT.respondWithStatus(503);

        assertThatThrownBy(() -> deliverDirectly(FlashSaleEventFixtures.reserved()))
                .isExactlyInstanceOf(FlashSaleDependencyUnavailableException.class)
                .satisfies(FlashSaleOrderRetryTest::assertClean);
    }

    @Test
    void theExceptionForADatabaseFailureCarriesNoRowContent() {
        jdbc.execute("ALTER TABLE orders ADD CONSTRAINT " + REJECT_CONSTRAINT + " CHECK (recipient_name <> '"
                + FlashSaleEventFixtures.NAME_MARK + "') NOT VALID");
        FlashSaleEventFixtures event = FlashSaleEventFixtures.reserved();
        try {
            assertThatThrownBy(() -> deliverDirectly(event))
                    .isExactlyInstanceOf(FlashSaleEventFailedException.class)
                    .hasMessageContaining(event.reservationId().toString())
                    .hasMessageContaining("23514")
                    .satisfies(FlashSaleOrderRetryTest::assertClean);
        } finally {
            jdbc.execute("ALTER TABLE orders DROP CONSTRAINT " + REJECT_CONSTRAINT);
        }
    }
}
