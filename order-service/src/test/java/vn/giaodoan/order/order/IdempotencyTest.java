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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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

    /** Gửi thân hợp lệ mặc định (đã sửa bằng {@code change}) với khóa {@code key}. */
    private Response placeChanged(long customer, String key, java.util.function.Consumer<Map<String, Object>> change) {
        Map<String, Object> body = PlaceOrderRequestValidationTest.validBody();
        body.put("expectedTotal", TOTAL);
        body.put("recipientName", "Nguyễn Văn A");
        change.accept(body);
        return postJson("/orders", asCustomer(customer), JSON.writeValueAsString(body), "Idempotency-Key", key);
    }

    @Test
    void theSameKeyAndTheSameBodyReturnTheSameOrderWith200EvenWithAnEmptyCart() {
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
        assertThat(count("SELECT count(*) FROM orders")).isEqualTo(1);
    }

    // ----- Củng cố sau 011, việc 1: cùng khóa nhưng thân khác thì 409 IDEMPOTENCY_KEY_REUSED -----

    @Test
    void theSameKeyWithAnotherExpectedTotalIs409AndMakesNoSecondOrder() {
        seedCart(CUSTOMER);
        String key = UUID.randomUUID().toString();
        Response first = place(key);
        assertThat(first.status()).isEqualTo(201);
        long id = first.json().get("id").asLong();

        Response other = place(CUSTOMER, key, 1, "Nguyễn Văn A");

        assertThat(other.status()).as(other.text()).isEqualTo(409);
        assertThat(other.json().get("code").asString()).isEqualTo("IDEMPOTENCY_KEY_REUSED");
        assertThat(count("SELECT count(*) FROM orders")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM outbox_events WHERE event_type = 'OrderCreated'")).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT recipient_name FROM orders WHERE id = ?", String.class, id))
                .isEqualTo("Nguyễn Văn A");
        assertThat(jdbc.queryForObject("SELECT total_amount FROM orders WHERE id = ?", Long.class, id)).isEqualTo(TOTAL);
        // Gửi lại thân đúng của đơn đầu vẫn nhận đơn cũ
        Response same = place(key);
        assertThat(same.status()).isEqualTo(200);
        assertThat(same.json().get("id").asLong()).isEqualTo(id);
    }

    @Test
    void theSameKeyWithAnotherAddressIs409() {
        seedCart(CUSTOMER);
        String key = UUID.randomUUID().toString();
        assertThat(place(key).status()).isEqualTo(201);

        Response other = placeChanged(CUSTOMER, key, body -> body.put("deliveryStreet", "99 Phố Khác"));

        assertThat(other.status()).as(other.text()).isEqualTo(409);
        assertThat(other.json().get("code").asString()).isEqualTo("IDEMPOTENCY_KEY_REUSED");
        assertThat(count("SELECT count(*) FROM orders")).isEqualTo(1);
    }

    @ParameterizedTest(name = "đổi {0}")
    @CsvSource({"paymentMethod,VNPAY", "recipientName,Người Khác", "recipientPhone,0987654321",
            "deliveryStreet,1 Đường Khác", "deliveryWard,Phường Khác", "deliveryProvince,Đà Nẵng",
            "deliveryNote,Để ở cổng"})
    void changingAnyFieldOfTheFingerprintGives409(String field, String value) {
        seedCart(CUSTOMER);
        String key = UUID.randomUUID().toString();
        assertThat(place(key).status()).isEqualTo(201);

        Response other = placeChanged(CUSTOMER, key, body -> body.put(field, value));

        assertThat(other.status()).as(other.text()).isEqualTo(409);
        assertThat(other.json().get("code").asString()).isEqualTo("IDEMPOTENCY_KEY_REUSED");
        assertThat(count("SELECT count(*) FROM orders")).isEqualTo(1);
    }

    @Test
    void removingTheDeliveryNoteIsAnotherBody() {
        seedCart(CUSTOMER);
        String key = UUID.randomUUID().toString();
        assertThat(place(key).status()).isEqualTo(201);

        Response other = placeChanged(CUSTOMER, key, body -> body.remove("deliveryNote"));

        assertThat(other.status()).as(other.text()).isEqualTo(409);
    }

    @Test
    void extraWhitespaceAndPhoneSeparatorsDoNotChangeTheFingerprint() {
        seedCart(CUSTOMER);
        String key = UUID.randomUUID().toString();
        Response first = place(key);
        assertThat(first.status()).isEqualTo(201);

        Response again = placeChanged(CUSTOMER, key, body -> {
            body.put("recipientName", "   Nguyễn Văn A \t");
            body.put("recipientPhone", "090.123.4567");
            body.put("deliveryStreet", "  12 Lý Thường Kiệt  ");
            body.put("deliveryNote", "  Gọi trước khi tới ");
        });

        assertThat(again.status()).as(again.text()).isEqualTo(200);
        assertThat(again.json().get("id").asLong()).isEqualTo(first.json().get("id").asLong());
    }

    @Test
    void aBlankNoteAndNoNoteAreTheSameBody() {
        seedCart(CUSTOMER);
        String key = UUID.randomUUID().toString();
        Response first = placeChanged(CUSTOMER, key, body -> body.put("deliveryNote", "   "));
        assertThat(first.status()).as(first.text()).isEqualTo(201);

        Response again = placeChanged(CUSTOMER, key, body -> body.remove("deliveryNote"));

        assertThat(again.status()).as(again.text()).isEqualTo(200);
        assertThat(again.json().get("id").asLong()).isEqualTo(first.json().get("id").asLong());
    }

    @Test
    void theFingerprintIsStoredAsSha256HexOfTheNormalizedBody() {
        seedCart(CUSTOMER);
        Response first = place(UUID.randomUUID().toString());
        assertThat(first.status()).isEqualTo(201);

        String stored = jdbc.queryForObject("SELECT request_fingerprint FROM orders WHERE id = ?", String.class,
                first.json().get("id").asLong());

        assertThat(stored).matches("[0-9a-f]{64}");
    }

    @Test
    void twoCustomersWithTheSameKeyAndDifferentBodiesNeverConflict() {
        seedCart(CUSTOMER);
        seedCart(CUSTOMER + 1);
        String key = UUID.randomUUID().toString();
        assertThat(place(CUSTOMER, key, TOTAL, "A").status()).isEqualTo(201);

        Response other = placeChanged(CUSTOMER + 1, key, body -> body.put("recipientName", "B"));

        assertThat(other.status()).as(other.text()).isEqualTo(201);
        assertThat(count("SELECT count(*) FROM orders")).isEqualTo(2);
    }

    @Test
    void anOrderWithoutAFingerprintMatchesAnyBodyEvenAnInvalidOne() {
        seedCart(CUSTOMER);
        String key = UUID.randomUUID().toString();
        Response first = place(key);
        assertThat(first.status()).isEqualTo(201);
        long id = first.json().get("id").asLong();
        jdbc.update("UPDATE orders SET request_fingerprint = NULL WHERE id = ?", id);

        Response otherBody = place(CUSTOMER, key, 1, "Người khác");
        Response invalidBody = postJson("/orders", asCustomer(CUSTOMER), "{}", "Idempotency-Key", key);

        assertThat(otherBody.status()).as(otherBody.text()).isEqualTo(200);
        assertThat(otherBody.json().get("id").asLong()).isEqualTo(id);
        assertThat(invalidBody.status()).as(invalidBody.text()).isEqualTo(200);
        assertThat(invalidBody.json().get("id").asLong()).isEqualTo(id);
        assertThat(count("SELECT count(*) FROM orders")).isEqualTo(1);
    }

    @Test
    void anInvalidBodyWithTheKeyOfAFingerprintedOrderIs400NotTheOldOrder() {
        seedCart(CUSTOMER);
        String key = UUID.randomUUID().toString();
        assertThat(place(key).status()).isEqualTo(201);

        Response invalidBody = postJson("/orders", asCustomer(CUSTOMER), "{}", "Idempotency-Key", key);

        assertThat(invalidBody.status()).as(invalidBody.text()).isEqualTo(400);
        assertThat(invalidBody.json().get("code").asString()).isEqualTo("VALIDATION_ERROR");
        assertThat(count("SELECT count(*) FROM orders")).isEqualTo(1);
    }

    @Test
    void concurrentRequestsWithTheSameKeyAndTwoDifferentBodiesMakeOneOrderAndTheOtherBodyGets409() throws Exception {
        seedCart(CUSTOMER);
        String key = UUID.randomUUID().toString();
        int threads = 10;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Response>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                String name = i % 2 == 0 ? "Người Một" : "Người Hai";
                futures.add(pool.submit(() -> {
                    start.await();
                    return place(CUSTOMER, key, TOTAL, name);
                }));
            }
            start.countDown();
            List<Response> responses = new ArrayList<>();
            for (Future<Response> future : futures) {
                responses.add(future.get(60, TimeUnit.SECONDS));
            }

            assertThat(count("SELECT count(*) FROM orders")).isEqualTo(1);
            String winnerName = jdbc.queryForObject("SELECT recipient_name FROM orders", String.class);
            assertThat(responses).filteredOn(r -> r.status() == 201).hasSize(1);
            for (int i = 0; i < threads; i++) {
                String name = i % 2 == 0 ? "Người Một" : "Người Hai";
                Response response = responses.get(i);
                if (name.equals(winnerName)) {
                    assertThat(response.status()).as(response.text()).isIn(200, 201);
                } else {
                    assertThat(response.status()).as(response.text()).isEqualTo(409);
                    assertThat(response.json().get("code").asString()).isEqualTo("IDEMPOTENCY_KEY_REUSED");
                }
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(count("SELECT count(*) FROM outbox_events WHERE event_type = 'OrderCreated'")).isEqualTo(1);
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
