package vn.giaodoan.flashsale.release;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;

import vn.giaodoan.flashsale.support.FakeOrderServer;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;

/**
 * Job dự phòng đang chờ một order-service treo thì phiên vẫn mở và đóng đúng nhịp (tính năng 015, T061; research.md D240;
 * FR-406). Hai bộ lập lịch THẬT, đồng hồ thật. Giới hạn chờ của lời gọi được nới để một lượt của job treo suốt cả test.
 */
// DirtiesContext: đóng ngữ cảnh sau lớp này để hai bộ lập lịch không tiếp tục chạy trên database dùng chung
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
        "app.flashsale.lifecycle.enabled=true", "app.flashsale.lifecycle.interval=200ms",
        "app.flashsale.sweep.enabled=true", "app.flashsale.sweep.interval=200ms",
        "spring.cloud.openfeign.client.config.order-service.readTimeout=60000",
        "resilience4j.timelimiter.configs.default.timeoutDuration=60s"})
class SweepDoesNotDelayLifecycleTest extends FlashSaleIntegrationTest {

    private static final FakeOrderServer ORDERS = new FakeOrderServer();
    private static final Duration BOUND = Duration.ofMillis(200).plusSeconds(10);

    private final CountDownLatch answer = new CountDownLatch(1);

    @DynamicPropertySource
    static void orderService(DynamicPropertyRegistry registry) {
        registry.add(FakeOrderServer.PROPERTY, ORDERS::baseUrl);
    }

    @AfterEach
    void letTheSweepFinish() {
        answer.countDown();
    }

    @Test
    void aSessionIsOpenedAndClosedWhileTheSweepIsWaiting() throws Exception {
        CountDownLatch asked = new CountDownLatch(1);
        ORDERS.beforeReply(ids -> {
            asked.countDown();
            try {
                answer.await(60, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        dueReservation();
        assertThat(asked.await(10, TimeUnit.SECONDS)).as("job đã hỏi order-service").isTrue();

        Instant start = Instant.now().plusSeconds(2);
        Instant end = start.plusSeconds(3);
        long id = fixtures.insertSession("Phiên tự động", start, end, "SCHEDULED");
        RESTAURANT.putOpenRestaurant(144, "Bún Chả Hàng Mành", 77, 15_000).putSellableDish(901, 144, "Bún chả",
                50_000);
        fixtures.insertItem(id, 901, 144, 77, 10, "APPROVED");

        Instant openedAt = awaitStatus(id, "ACTIVE");
        Instant endedAt = awaitStatus(id, "ENDED");

        assertThat(Duration.between(start, openedAt)).isLessThan(BOUND);
        assertThat(Duration.between(end, endedAt)).isLessThan(BOUND);
        assertThat(ORDERS.requests()).as("lượt quét vẫn đang chờ suốt thời gian đó").hasSize(1);
    }

    /** Một lượt giữ đã quá hạn, để job có việc và phải hỏi order-service. */
    private void dueReservation() {
        Instant past = Instant.now().minusSeconds(600);
        long session = fixtures.insertSession("Phiên cũ", past.minusSeconds(3600), past, "ENDED");
        long item = fixtures.insertApprovedItem(session, 902, 10, 5, null);
        jdbc.update("""
                INSERT INTO flash_sale_reservations (id, item_id, customer_id, unit_price, quantity, status, expires_at,
                    created_at)
                VALUES (?, ?, 501, 30000, 1, 'RESERVED', now() - interval '2 minutes', now() - interval '7 minutes')""",
                UUID.randomUUID(), item);
    }

    private Instant awaitStatus(long sessionId, String expected) throws InterruptedException {
        Instant deadline = Instant.now().plusSeconds(20);
        while (Instant.now().isBefore(deadline)) {
            if (expected.equals(fixtures.sessionStatus(sessionId))) {
                return Instant.now();
            }
            Thread.sleep(25);
        }
        throw new AssertionError("phiên " + sessionId + " không thành " + expected + ", hiện là "
                + fixtures.sessionStatus(sessionId));
    }
}
