package vn.giaodoan.payment.refund;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import vn.giaodoan.payment.gateway.MockPaymentGateway;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.VnpayFixtures;
import vn.giaodoan.payment.support.VnpayIntegrationTest;

/**
 * {@code RefundRetryScheduler} (research.md D153; FR-215, FR-216; kịch bản 9 của User Story 2): chọn lệnh tới hạn, mỗi
 * lệnh một giao dịch. Test gọi {@code sweep()} trực tiếp; nhịp tự chạy đặt 1 giờ ở profile test.
 */
@TestPropertySource(properties = {"app.payment.refund.batch-size=2", "app.payment.refund.retry-interval=30s"})
class RefundSweeperTest extends VnpayIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-09T09:00:00Z");

    @Autowired
    RefundRetryScheduler scheduler;

    @MockitoSpyBean
    MockPaymentGateway gateway;

    private VnpayFixtures fixtures;

    @BeforeEach
    void setUp() {
        gateway.reset();
        fixtures = new VnpayFixtures(jdbc);
        clock.setInstant(NOW);
    }

    private long refund(String status, int retryCount, Instant requestedAt) {
        return refund(status, retryCount, requestedAt, true);
    }

    private long refund(String status, int retryCount, Instant requestedAt, boolean withSuccessTransaction) {
        long paymentId = fixtures.payment(OrderEvents.newOrderId(), "PAID", NOW);
        if (withSuccessTransaction) {
            fixtures.transaction(paymentId, "SUCCESS");
        }
        return jdbc.queryForObject("""
                INSERT INTO refunds (payment_id, amount, reason, status, vnp_request_id, retry_count, requested_at)
                VALUES (?, ?, 'CUSTOMER_CANCELLED', ?, ?, ?, ?) RETURNING id""", Long.class, paymentId,
                VnpayFixtures.AMOUNT, status, UUID.randomUUID().toString().replace("-", ""), retryCount,
                Timestamp.from(requestedAt));
    }

    private String status(long id) {
        return jdbc.queryForObject("SELECT status FROM refunds WHERE id = ?", String.class, id);
    }

    @Test
    void onlyDuePendingRefundsArePicked() {
        long due = refund("PENDING", 1, NOW.minusSeconds(30));
        long notDue = refund("PENDING", 1, NOW.minusSeconds(29));
        long done = refund("SUCCESS", 1, NOW.minusSeconds(600));
        long failed = refund("FAILED", 5, NOW.minusSeconds(600));

        scheduler.sweep();

        assertThat(status(due)).isEqualTo("SUCCESS");
        assertThat(status(notDue)).isEqualTo("PENDING");
        assertThat(status(done)).isEqualTo("SUCCESS");
        assertThat(status(failed)).isEqualTo("FAILED");
        assertThat(gateway.refundCalls()).isEqualTo(1);
    }

    @Test
    void atMostOneBatchIsProcessedPerRunOldestFirst() {
        long newest = refund("PENDING", 0, NOW.minusSeconds(10));
        long oldest = refund("PENDING", 0, NOW.minusSeconds(30));
        long middle = refund("PENDING", 0, NOW.minusSeconds(20));

        scheduler.sweep();

        assertThat(List.of(status(oldest), status(middle), status(newest)))
                .containsExactly("SUCCESS", "SUCCESS", "PENDING");

        scheduler.sweep();

        assertThat(status(newest)).isEqualTo("SUCCESS");
    }

    @Test
    void oneRefundThatFailsToRunDoesNotBreakTheBatch() {
        // Dữ liệu bất thường: thanh toán PAID không có giao dịch SUCCESS nên không dựng được lệnh gửi cổng
        long broken = refund("PENDING", 0, NOW.minusSeconds(30), false);
        long fine = refund("PENDING", 0, NOW.minusSeconds(20));

        scheduler.sweep();

        assertThat(status(broken)).isEqualTo("PENDING");
        assertThat(status(fine)).isEqualTo("SUCCESS");
    }

    @Test
    void twoSweepsAtTheSameTimeCallTheAdapterOncePerDueRefund() throws Exception {
        gateway.failNextRefunds(100);
        refund("PENDING", 0, NOW.minusSeconds(20));
        refund("PENDING", 0, NOW.minusSeconds(10));
        doAnswer(invocation -> {
            Thread.sleep(300);
            return invocation.callRealMethod();
        }).when(gateway).refund(any());

        CompletableFuture<Void> first = CompletableFuture.runAsync(scheduler::sweep);
        CompletableFuture<Void> second = CompletableFuture.runAsync(scheduler::sweep);
        first.get(30, TimeUnit.SECONDS);
        second.get(30, TimeUnit.SECONDS);

        assertThat(gateway.refundCalls()).isEqualTo(2);
        assertThat(jdbc.queryForList("SELECT retry_count FROM refunds", Integer.class)).containsExactly(1, 1);
    }

    /** Kịch bản 9: tiến trình chết sau khi tạo lệnh mà chưa gọi cổng. */
    @Test
    void aRefundLeftBehindByACrashIsDueAtOnceAndCompletedWithoutANewOne() {
        long left = refund("PENDING", 0, NOW);

        scheduler.sweep();

        assertThat(status(left)).isEqualTo("SUCCESS");
        assertThat(fixtures.count("refunds")).isEqualTo(1);
    }
}
