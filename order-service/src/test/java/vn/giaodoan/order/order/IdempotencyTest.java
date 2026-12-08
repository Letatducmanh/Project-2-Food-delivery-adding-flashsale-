package vn.giaodoan.order.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockingDetails;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import vn.giaodoan.order.support.OrderIntegrationTest;

/**
 * Chống đặt trùng bằng {@code Idempotency-Key} (research.md D87, SC-003): nhiều nhất một đơn mỗi (khách, khóa), kể cả
 * khi nhiều yêu cầu cùng khóa chạy đồng thời; yêu cầu chờ quá 3 giây nhận {@code 409 ORDER_REQUEST_IN_PROGRESS}.
 */
class IdempotencyTest extends OrderIntegrationTest {

    private static final long CUSTOMER = 501;
    private static final long REST_A = 144;
    private static final long TOTAL = 2 * 45_000 + 15_000;

    /**
     * Spy để giữ giao dịch đầu ở lần ghi mốc lịch sử (sau khi đã chèn đơn, trước khi xác nhận). Kho Spring Data là proxy
     * JDK nên không gọi được {@code callRealMethod()}: câu trả lời mặc định của spy chuyển lời gọi tới kho thật.
     */
    @MockitoSpyBean
    OrderStatusHistoryRepository historyRepository;

    @BeforeEach
    void seed() {
        RESTAURANT.putOpenRestaurant(REST_A, "Bún Chả Hàng Mành", 77, 15_000)
                .putSellableDish(901, REST_A, "Bún chả", 45_000);
    }

    private void seedCart(long customer) {
        Response response = postJson("/cart/items", asCustomer(customer), "{\"dishId\":901,\"quantity\":2}");
        assertThat(response.status()).as(response.text()).isEqualTo(200);
    }

    private Response place(long customer, String key, long expectedTotal, String recipientName) {
        Map<String, Object> body = PlaceOrderRequestValidationTest.validBody();
        body.put("expectedTotal", expectedTotal);
        body.put("recipientName", recipientName);
        return postJson("/orders", asCustomer(customer), JSON.writeValueAsString(body), "Idempotency-Key", key);
    }

    private Response place(String key) {
        return place(CUSTOMER, key, TOTAL, "Nguyễn Văn A");
    }

    private int count(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }

    @Test
    void theSameKeyReturnsTheSameOrderWith200EvenWithAnEmptyCartOrAnotherBody() {
        seedCart(CUSTOMER);
        String key = UUID.randomUUID().toString();

        Response first = place(key);
        assertThat(first.status()).as(first.text()).isEqualTo(201);
        long id = first.json().get("id").asLong();
        assertThat(redis("EXISTS", "cart:" + CUSTOMER)).isEqualTo("0");

        Response again = place(key);
        assertThat(again.status()).isEqualTo(200);
        assertThat(again.json().get("id").asLong()).isEqualTo(id);
        assertThat(again.header("Location")).isNull();

        Response otherBody = place(CUSTOMER, key, 1, "Người khác");
        assertThat(otherBody.status()).isEqualTo(200);
        assertThat(otherBody.json().get("id").asLong()).isEqualTo(id);
        assertThat(otherBody.json().get("recipient").get("name").asString()).isEqualTo("Nguyễn Văn A");

        Response invalidBody = postJson("/orders", asCustomer(CUSTOMER), "{}", "Idempotency-Key", key);
        assertThat(invalidBody.status()).isEqualTo(200);
        assertThat(count("SELECT count(*) FROM orders")).isEqualTo(1);
    }

    @Test
    void tenSequentialRequestsMakeOneOrder() {
        seedCart(CUSTOMER);
        String key = UUID.randomUUID().toString();

        Set<Long> ids = ConcurrentHashMap.newKeySet();
        for (int i = 0; i < 10; i++) {
            Response response = place(key);
            assertThat(response.status()).isIn(200, 201);
            ids.add(response.json().get("id").asLong());
        }

        assertThat(ids).hasSize(1);
        assertThat(count("SELECT count(*) FROM orders")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM outbox_events")).isEqualTo(1);
    }

    @Test
    void tenConcurrentRequestsWithTheSameKeyMakeExactlyOneOrder() throws Exception {
        seedCart(CUSTOMER);
        String key = UUID.randomUUID().toString();
        int threads = 10;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Response>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return place(key);
                }));
            }
            start.countDown();
            List<Response> responses = new ArrayList<>();
            for (Future<Response> future : futures) {
                responses.add(future.get(60, TimeUnit.SECONDS));
            }

            assertThat(responses).allSatisfy(r -> assertThat(r.status()).as(r.text()).isIn(200, 201));
            assertThat(responses).filteredOn(r -> r.status() == 201).hasSize(1);
            assertThat(responses.stream().map(r -> r.json().get("id").asLong()).distinct()).hasSize(1);
        } finally {
            pool.shutdownNow();
        }
        assertThat(count("SELECT count(*) FROM orders")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM outbox_events WHERE event_type = 'OrderCreated'")).isEqualTo(1);
    }

    @Test
    void twoCustomersWithTheSameKeyStringGetTwoOrders() {
        seedCart(CUSTOMER);
        seedCart(CUSTOMER + 1);

        Response first = place(CUSTOMER, "shared-key-123", TOTAL, "A");
        Response second = place(CUSTOMER + 1, "shared-key-123", TOTAL, "B");

        assertThat(first.status()).isEqualTo(201);
        assertThat(second.status()).isEqualTo(201);
        assertThat(first.json().get("id").asLong()).isNotEqualTo(second.json().get("id").asLong());
        assertThat(count("SELECT count(*) FROM orders")).isEqualTo(2);
    }

    @Test
    void aMalformedKeyIs400() {
        seedCart(CUSTOMER);

        Response response = place("bad key");

        assertThat(response.status()).isEqualTo(400);
        assertThat(response.json().get("errors").get(0).get("field").asString()).isEqualTo("Idempotency-Key");
        assertThat(count("SELECT count(*) FROM orders")).isZero();
    }

    @Test
    void aRequestWaitingMoreThanThreeSecondsOnTheFirstIsInProgressAndALaterOneGetsTheOrder() throws Exception {
        seedCart(CUSTOMER);
        String key = UUID.randomUUID().toString();
        CountDownLatch firstInsideTransaction = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicBoolean blockNext = new AtomicBoolean(true);
        doAnswer(invocation -> {
            if (blockNext.getAndSet(false)) {
                firstInsideTransaction.countDown();
                assertThat(release.await(30, TimeUnit.SECONDS)).isTrue();
            }
            return mockingDetails(historyRepository).getMockCreationSettings().getDefaultAnswer().answer(invocation);
        }).when(historyRepository).save(any());

        CompletableFuture<Response> first = CompletableFuture.supplyAsync(() -> place(key));
        try {
            assertThat(firstInsideTransaction.await(30, TimeUnit.SECONDS)).isTrue();

            long started = System.nanoTime();
            Response second = place(key);
            Duration waited = Duration.ofNanos(System.nanoTime() - started);

            assertThat(second.status()).as(second.text()).isEqualTo(409);
            assertThat(second.json().get("code").asString()).isEqualTo("ORDER_REQUEST_IN_PROGRESS");
            assertThat(second.json().get("message").asString())
                    .isEqualTo("Đơn hàng đang được xử lý, vui lòng thử lại sau giây lát");
            assertThat(waited).isGreaterThanOrEqualTo(Duration.ofMillis(2900));
        } finally {
            release.countDown();
        }

        Response firstResponse = first.get(30, TimeUnit.SECONDS);
        assertThat(firstResponse.status()).as(firstResponse.text()).isEqualTo(201);
        Response third = place(key);
        assertThat(third.status()).isEqualTo(200);
        assertThat(third.json().get("id").asLong()).isEqualTo(firstResponse.json().get("id").asLong());
        assertThat(count("SELECT count(*) FROM orders")).isEqualTo(1);
    }
}
