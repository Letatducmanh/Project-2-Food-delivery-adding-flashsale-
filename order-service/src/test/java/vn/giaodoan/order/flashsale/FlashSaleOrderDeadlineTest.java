package vn.giaodoan.order.flashsale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import vn.giaodoan.order.support.FlashSaleEventFixtures;
import vn.giaodoan.order.support.OrderIntegrationTest;

/**
 * Hạn giữ chỗ (tính năng 015, T008; US1-7, 8; FR-103, SC-002, D225): quá hạn thì không có đơn, không có
 * {@code OrderCreated}, không lỗi.
 */
class FlashSaleOrderDeadlineTest extends OrderIntegrationTest {

    private static final Instant EXPIRES = Instant.parse("2026-12-25T10:05:00Z");

    @Autowired
    private FlashSaleOrderService service;

    @BeforeEach
    void restaurant() {
        RESTAURANT.putOpenRestaurant(144, "Quán Cơm Tấm Ba Ghiền", 77, 15_000)
                .putSellableDish(901, 144, "Cơm tấm sườn bì chả", 50_000);
    }

    private long count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Long.class);
    }

    private void deliver(FlashSaleEventFixtures event) {
        assertThatCode(() -> service.process(FlashSaleEventFixtures.TOPIC, event.json())).doesNotThrowAnyException();
    }

    private void assertNoOrder() {
        assertThat(count("orders")).as("đơn").isZero();
        assertThat(count("outbox_events")).as("sự kiện đơn").isZero();
    }

    @Test
    void anEventExpiringExactlyNowCreatesNoOrder() {
        clock.setInstant(EXPIRES);

        deliver(FlashSaleEventFixtures.reserved().expiresAt(EXPIRES));

        assertNoOrder();
        assertThat(RESTAURANT.requestCount()).as("quá hạn lúc nhận thì không tra phí").isZero();
    }

    @Test
    void anEventExpiredOneMillisecondAgoCreatesNoOrder() {
        clock.setInstant(EXPIRES.plusMillis(1));

        deliver(FlashSaleEventFixtures.reserved().expiresAt(EXPIRES));

        assertNoOrder();
    }

    @Test
    void anEventWithOneMillisecondLeftCreatesTheOrder() {
        clock.setInstant(EXPIRES.minusMillis(1));

        deliver(FlashSaleEventFixtures.reserved().expiresAt(EXPIRES));

        assertThat(count("orders")).isEqualTo(1);
    }

    @Test
    void theDeadlinePassingDuringTheShippingFeeLookupCreatesNoOrder() throws Exception {
        clock.setInstant(EXPIRES.minusSeconds(1));
        RESTAURANT.delayMillis(700);
        FlashSaleEventFixtures event = FlashSaleEventFixtures.reserved().expiresAt(EXPIRES);
        CompletableFuture<Void> running = CompletableFuture
                .runAsync(() -> service.process(FlashSaleEventFixtures.TOPIC, event.json()));

        long limit = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (RESTAURANT.requestCount() == 0 && System.nanoTime() < limit) {
            Thread.sleep(5);
        }
        assertThat(RESTAURANT.requestCount()).isEqualTo(1);
        clock.advance(Duration.ofSeconds(2));
        running.get(10, TimeUnit.SECONDS);

        assertNoOrder();
    }
}
