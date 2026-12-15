package vn.giaodoan.payment.refund;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.giaodoan.payment.gateway.MockPaymentGateway;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.VnpayFixtures;
import vn.giaodoan.payment.support.VnpayIntegrationTest;

/** SC-005 (research.md D153): N = 3, T = 30 s, cổng luôn lỗi; đúng ba lần gọi theo lịch {@code requested_at + k × T}. */
@TestPropertySource(properties = {"app.payment.refund.max-attempts=3", "app.payment.refund.retry-interval=30s"})
class RefundRetryScheduleTest extends VnpayIntegrationTest {

    private static final Instant T0 = Instant.parse("2026-12-09T09:00:00Z");

    @Autowired
    RefundService refunds;

    @Autowired
    MockPaymentGateway gateway;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Test
    void theAdapterIsCalledExactlyThreeTimesOnTheLinearSchedule() {
        gateway.reset();
        gateway.failNextRefunds(100);
        clock.setInstant(T0);
        VnpayFixtures fixtures = new VnpayFixtures(jdbc);
        long paymentId = fixtures.payment(OrderEvents.newOrderId(), "PAID", T0.plusSeconds(600));
        fixtures.transaction(paymentId, "SUCCESS");
        long id = new TransactionTemplate(transactionManager).execute(
                status -> refunds.requestRefund(paymentId, RefundService.Reason.CUSTOMER_CANCELLED)).getAsLong();

        refunds.execute(id);
        assertState(id, "PENDING", 1, 1);

        at(id, 29);
        assertState(id, "PENDING", 1, 1);
        at(id, 30);
        assertState(id, "PENDING", 2, 2);
        at(id, 59);
        assertState(id, "PENDING", 2, 2);
        at(id, 60);
        assertState(id, "FAILED", 3, 3);
        at(id, 90);
        assertState(id, "FAILED", 3, 3);

        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo("PAID");
        assertThat(fixtures.count("outbox_events")).isZero();
    }

    /**
     * Lịch là mốc tuyệt đối {@code requested_at + retry_count × T}, không tính từ lần thử trước (phát hiện bởi T128 trên máy
     * thật: hai lần thử liên tiếp cách 25,6 s và 29,2 s khi T = 30 s). Lệnh có {@code retry_count = 1} mà quét rất muộn thì
     * hai lần quét liên tiếp cách nhau 5 s (nhỏ hơn T) đều gọi cổng: các lần còn lại nối nhau theo chu kỳ quét rồi {@code FAILED}.
     */
    @Test
    void aLateRefundIsRetriedOnConsecutiveSweepsBecauseTheScheduleIsAbsolute() {
        gateway.reset();
        gateway.failNextRefunds(100);
        clock.setInstant(T0);
        VnpayFixtures fixtures = new VnpayFixtures(jdbc);
        long paymentId = fixtures.payment(OrderEvents.newOrderId(), "PAID", T0.plusSeconds(600));
        fixtures.transaction(paymentId, "SUCCESS");
        long id = new TransactionTemplate(transactionManager).execute(
                status -> refunds.requestRefund(paymentId, RefundService.Reason.CUSTOMER_CANCELLED)).getAsLong();

        refunds.execute(id);
        assertState(id, "PENDING", 1, 1);

        at(id, 600);
        assertState(id, "PENDING", 2, 2);
        at(id, 605);
        assertState(id, "FAILED", 3, 3);
        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo("PAID");
    }

    private void at(long id, long seconds) {
        Instant now = T0.plusSeconds(seconds);
        clock.setInstant(now);
        refunds.executeDue(id, now);
    }

    private void assertState(long id, String status, int retryCount, int calls) {
        Map<String, Object> row = jdbc.queryForMap("SELECT status, retry_count FROM refunds WHERE id = ?", id);
        assertThat(row.get("status")).isEqualTo(status);
        assertThat(((Number) row.get("retry_count")).intValue()).isEqualTo(retryCount);
        assertThat(gateway.refundCalls()).isEqualTo(calls);
    }
}
