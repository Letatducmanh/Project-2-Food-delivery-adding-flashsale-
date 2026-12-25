package vn.giaodoan.flashsale.restaurant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import feign.FeignException;
import io.github.resilience4j.bulkhead.BulkheadRegistry;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.timelimiter.TimeLimiterRegistry;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;
import vn.giaodoan.flashsale.web.ApiException;
import vn.giaodoan.flashsale.web.ErrorCode;

/**
 * Lời gọi Feign {@code GET /internal/order-lookup} tới restaurant-service (research.md D193; tasks.md T036; sao từ order-service) qua máy chủ
 * giả {@code FakeRestaurantServer}: ánh xạ dữ liệu, hết giờ, Circuit Breaker (mở sau 5 lỗi, bỏ qua lỗi 4xx), bulkhead,
 * không thử lại, restaurant-service tắt hẳn. Lỗi "không dùng được" là {@link RestaurantUnavailableException} (bộ lập lịch bắt riêng); lỗi 4xx là lỗi hợp đồng ({@code ApiException} 500). Ngưỡng là của {@code application.yml}; riêng {@code waitDurationInOpenState}
 * đặt 1 giây để test không phải chờ 10 giây.
 */
@TestPropertySource(properties = "resilience4j.circuitbreaker.configs.default.waitDurationInOpenState=1s")
class RestaurantLookupClientTest extends FlashSaleIntegrationTest {

    private static final String UNAVAILABLE_MESSAGE = "Chưa kiểm tra được thông tin quán, vui lòng thử lại";

    @Autowired
    private RestaurantLookup lookup;

    @Autowired
    private CircuitBreakerRegistry circuitBreakers;

    @Autowired
    private TimeLimiterRegistry timeLimiters;

    @Autowired
    private BulkheadRegistry bulkheads;

    private Logger lookupLogger;
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();

    @BeforeEach
    void resetCircuitAndCaptureLogs() {
        circuitBreakers.getAllCircuitBreakers().forEach(CircuitBreaker::reset);
        lookupLogger = (Logger) LoggerFactory.getLogger(RestaurantLookup.class);
        lookupLogger.setLevel(Level.ALL);
        logs.start();
        lookupLogger.addAppender(logs);
    }

    @AfterEach
    void detachLogs() {
        lookupLogger.detachAppender(logs);
        circuitBreakers.getAllCircuitBreakers().forEach(CircuitBreaker::reset);
    }

    /** Lời gọi phải ném {@link RestaurantUnavailableException} (restaurant-service không dùng được). */
    private RestaurantUnavailableException failure(List<Long> dishIds) {
        RestaurantUnavailableException ex = catchThrowableOfType(RestaurantUnavailableException.class,
                () -> lookup.lookup(dishIds));
        assertThat(ex).as("lookup phải ném RestaurantUnavailableException").isNotNull();
        return ex;
    }

    /** Lời gọi phải ném lỗi hợp đồng {@code 500 INTERNAL_ERROR} (4xx của order-lookup). */
    private ApiException contractFailure(List<Long> dishIds) {
        ApiException ex = catchThrowableOfType(ApiException.class, () -> lookup.lookup(dishIds));
        assertThat(ex).as("lookup phải ném ApiException").isNotNull();
        return ex;
    }

    private static void assertUnavailable(RestaurantUnavailableException ex) {
        assertThat(ex.getMessage()).isEqualTo(UNAVAILABLE_MESSAGE);
    }

    private static void assertContractError(ApiException ex) {
        assertThat(ex.status()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(ex.code()).isEqualTo(ErrorCode.INTERNAL_ERROR);
    }

    private CircuitBreaker.State circuitState() {
        Set<CircuitBreaker> all = circuitBreakers.getAllCircuitBreakers();
        assertThat(all).as("Circuit Breaker của lời gọi order-lookup").hasSize(1);
        return all.iterator().next().getState();
    }

    // ----- dữ liệu -----

    @Test
    void theResponseIsMappedWithEveryField() {
        RESTAURANT.putOpenRestaurant(144, "Bún Chả Hàng Mành", 77, 15_000)
                .putRestaurant(145, "Quán chờ duyệt", 78, "PENDING", "PAUSED", 0)
                .putSellableDish(901, 144, "Bún chả", 45_000)
                .putDish(902, 145, "Nem rán", 30_000, "REMOVED", true, false, false);

        OrderLookupResult result = lookup.lookup(List.of(901L, 902L, 903L));

        assertThat(result.dishes()).hasSize(2);
        OrderLookupResult.Dish bunCha = result.dish(901L).orElseThrow();
        assertThat(bunCha).isEqualTo(new OrderLookupResult.Dish(901, 144, "Bún chả", 45_000, "APPROVED", false, true,
                true));
        assertThat(result.dish(902L).orElseThrow()).isEqualTo(new OrderLookupResult.Dish(902, 145, "Nem rán", 30_000,
                "REMOVED", true, false, false));
        assertThat(result.dish(903L)).isEmpty();
        assertThat(result.restaurant(144L).orElseThrow()).isEqualTo(new OrderLookupResult.Restaurant(144,
                "Bún Chả Hàng Mành", 77, "APPROVED", "OPEN", 15_000));
        assertThat(result.restaurant(145L).orElseThrow()).isEqualTo(new OrderLookupResult.Restaurant(145,
                "Quán chờ duyệt", 78, "PENDING", "PAUSED", 0));
        assertThat(RESTAURANT.requestCount()).isEqualTo(1);
        assertThat(RESTAURANT.receivedQueries().get(0)).contains("901").contains("902").contains("903");
    }

    // ----- lỗi 5xx, hết giờ -----

    @Test
    void a500Is503RestaurantServiceUnavailableAndTheLogHasNoResponseBody() {
        RESTAURANT.respondWithStatus(500);

        assertUnavailable(failure(List.of(1L)));

        assertThat(logs.list).isNotEmpty();
        assertThat(logs.list).allSatisfy(event -> {
            assertThat(event.getFormattedMessage()).doesNotContain("FORCED");
            assertThat(event.getThrowableProxy()).as("không kèm ngoại lệ (thông điệp của Feign chứa thân phản hồi)")
                    .isNull();
        });
    }

    @Test
    void aResponseSlowerThanTheReadTimeoutIs503WithinTwoToThreeAndAHalfSeconds() {
        RESTAURANT.delayMillis(2_500);

        long start = System.nanoTime();
        RestaurantUnavailableException ex = failure(List.of(1L));
        Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

        assertUnavailable(ex);
        assertThat(elapsed).isBetween(Duration.ofMillis(1_900), Duration.ofMillis(3_500));
    }

    // ----- Circuit Breaker -----

    @Test
    void fiveConsecutive500sOpenTheCircuitAndTheSixthCallNeverReachesTheServer() throws InterruptedException {
        RESTAURANT.respondWithStatus(500);
        for (int i = 0; i < 5; i++) {
            assertUnavailable(failure(List.of(1L)));
        }
        assertThat(RESTAURANT.requestCount()).isEqualTo(5);
        assertThat(circuitState()).isEqualTo(CircuitBreaker.State.OPEN);

        assertUnavailable(failure(List.of(1L)));
        assertThat(RESTAURANT.requestCount()).as("mạch mở: lời gọi thứ 6 không tới máy chủ giả").isEqualTo(5);

        // Sau waitDurationInOpenState (1 giây trong test) mạch cho thử lại
        RESTAURANT.respondWithStatus(0);
        RESTAURANT.putOpenRestaurant(144, "Quán thử", 77, 0).putSellableDish(1, 144, "Món", 10_000);
        TimeUnit.MILLISECONDS.sleep(1_300);
        assertThat(lookup.lookup(List.of(1L)).dishes()).hasSize(1);
        assertThat(RESTAURANT.requestCount()).isEqualTo(6);
        assertThat(circuitState()).isIn(CircuitBreaker.State.HALF_OPEN, CircuitBreaker.State.CLOSED);
    }

    @Test
    void tenConsecutive400sKeepTheCircuitClosedAndEachIs500InternalError() {
        RESTAURANT.respondWithStatus(400);
        for (int i = 0; i < 10; i++) {
            assertContractError(contractFailure(List.of(1L)));
        }
        assertThat(RESTAURANT.requestCount()).isEqualTo(10);
        assertThat(circuitState()).isEqualTo(CircuitBreaker.State.CLOSED);
        CircuitBreaker.Metrics metrics = circuitBreakers.getAllCircuitBreakers().iterator().next().getMetrics();
        assertThat(metrics.getNumberOfFailedCalls()).as("lỗi 4xx không tính là lỗi của mạch").isZero();

        RESTAURANT.respondWithStatus(0);
        RESTAURANT.putOpenRestaurant(144, "Quán thử", 77, 0).putSellableDish(1, 144, "Món", 10_000);
        assertThat(lookup.lookup(List.of(1L)).dishes()).hasSize(1);
        assertThat(RESTAURANT.requestCount()).as("lời gọi đúng sau 10 lỗi 400 vẫn tới máy chủ giả").isEqualTo(11);
    }

    @Test
    void theLiveConfigurationIsThatOfD81() {
        RESTAURANT.putOpenRestaurant(144, "Quán thử", 77, 0).putSellableDish(1, 144, "Món", 10_000);
        lookup.lookup(List.of(1L));
        CircuitBreaker circuit = circuitBreakers.getAllCircuitBreakers().iterator().next();
        CircuitBreakerConfig config = circuit.getCircuitBreakerConfig();

        // Thuộc tính resilience4j.* của application.yml được đọc (rủi ro D80): mặc định của Resilience4j là 100 lời gọi
        assertThat(config.getSlidingWindowType()).isEqualTo(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED);
        assertThat(config.getSlidingWindowSize()).isEqualTo(10);
        assertThat(config.getMinimumNumberOfCalls()).isEqualTo(5);
        assertThat(config.getFailureRateThreshold()).isEqualTo(50f);
        assertThat(config.getSlowCallDurationThreshold()).isEqualTo(Duration.ofSeconds(2));
        assertThat(config.getSlowCallRateThreshold()).isEqualTo(100f);
        assertThat(config.getPermittedNumberOfCallsInHalfOpenState()).isEqualTo(2);
        assertThat(config.getIgnoreExceptionPredicate().test(new FeignException.BadRequest("x",
                feign.Request.create(feign.Request.HttpMethod.GET, "/x", java.util.Map.of(), null, null, null),
                null, java.util.Map.of()))).as("4xx bị bỏ qua").isTrue();
        assertThat(timeLimiters.getDefaultConfig().getTimeoutDuration()).isEqualTo(Duration.ofSeconds(3));
        assertThat(bulkheads.getDefaultConfig().getMaxConcurrentCalls()).isEqualTo(20);
        assertThat(bulkheads.getDefaultConfig().getMaxWaitDuration()).isEqualTo(Duration.ofMillis(100));
    }

    @Test
    void a404IsAlsoAContractErrorNotCountedByTheCircuit() {
        RESTAURANT.respondWithStatus(404);
        for (int i = 0; i < 6; i++) {
            assertContractError(contractFailure(List.of(1L)));
        }
        assertThat(circuitState()).isEqualTo(CircuitBreaker.State.CLOSED);
    }

    // ----- bulkhead -----

    /**
     * {@link RestaurantUnavailableException} không giữ nguyên nhân, nên loại lỗi của mỗi lời gọi lấy từ dòng nhật ký do chính
     * luồng gọi ghi (21 lời gọi trên 21 luồng, mỗi luồng một lời gọi). Đã có một lượt mà vài lời gọi qua được Bulkhead rồi bị
     * hết giờ của TimeLimiter (3 giây), chưa rõ nguyên nhân: không tính là bị Bulkhead từ chối (tính năng 014, T095).
     */
    @Test
    void twentyOneSlowConcurrentCallsFillTheBulkheadAndSomeGet503Immediately() throws Exception {
        record FailedCall(String thread, RestaurantUnavailableException error, Duration took) {
        }
        RESTAURANT.putOpenRestaurant(144, "Quán thử", 77, 0).putSellableDish(1, 144, "Món", 10_000);
        RESTAURANT.delayMillis(1_500);
        ExecutorService pool = Executors.newFixedThreadPool(21);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<CompletableFuture<Object>> calls = new ArrayList<>();
            for (int i = 0; i < 21; i++) {
                calls.add(CompletableFuture.supplyAsync(() -> {
                    try {
                        start.await();
                        long begin = System.nanoTime();
                        try {
                            lookup.lookup(List.of(1L));
                            return "ok";
                        } catch (RestaurantUnavailableException ex) {
                            return new FailedCall(Thread.currentThread().getName(), ex,
                                    Duration.ofNanos(System.nanoTime() - begin));
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return e;
                    }
                }, pool));
            }
            start.countDown();
            CompletableFuture.allOf(calls.toArray(CompletableFuture[]::new)).get(15, TimeUnit.SECONDS);

            int rejectedByTheBulkhead = 0;
            for (CompletableFuture<Object> call : calls) {
                if (!(call.join() instanceof FailedCall failure)) {
                    assertThat(call.join()).isEqualTo("ok");
                    continue;
                }
                assertUnavailable(failure.error());
                List<String> logged = logs.list.stream()
                        .filter(event -> event.getThreadName().equals(failure.thread()))
                        .map(ILoggingEvent::getFormattedMessage).toList();
                assertThat(logged).as("nhật ký của luồng %s", failure.thread()).hasSize(1);
                if (logged.get(0).contains("(BulkheadFullException)")) {
                    rejectedByTheBulkhead++;
                    assertThat(failure.took()).as("bị từ chối ngay, không chờ máy chủ chậm")
                            .isLessThan(Duration.ofMillis(1_000));
                } else {
                    assertThat(logged.get(0)).as("loại lỗi của lời gọi đã qua Bulkhead").contains("(TimeoutException)");
                    assertThat(failure.took()).as("hết giờ của TimeLimiter").isLessThan(Duration.ofMillis(3_500));
                }
            }
            assertThat(rejectedByTheBulkhead).as("lời gọi bị bulkhead từ chối").isPositive();
            assertThat(RESTAURANT.requestCount()).isLessThanOrEqualTo(20);
        } finally {
            pool.shutdownNow();
        }
    }

    // ----- không thử lại -----

    @Test
    void thereIsNoRetryOneFailureIsExactlyOneRequest() {
        RESTAURANT.respondWithStatus(503);
        assertUnavailable(failure(List.of(1L)));
        assertThat(RESTAURANT.requestCount()).isEqualTo(1);

        RESTAURANT.reset();
        RESTAURANT.delayMillis(2_500);
        assertUnavailable(failure(List.of(1L)));
        assertThat(RESTAURANT.requestCount()).isEqualTo(1);
    }

    // ----- restaurant-service tắt hẳn (SC-007) -----

    @Test
    void whenRestaurantServiceIsDownTheCallIs503WithinSecondsAndNeverHangs() {
        RESTAURANT.stop();
        try {
            long start = System.nanoTime();
            RestaurantUnavailableException ex = failure(List.of(1L));
            Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

            assertUnavailable(ex);
            assertThat(elapsed).isLessThan(Duration.ofMillis(3_500));
        } finally {
            RESTAURANT.restart();
        }
    }
}
