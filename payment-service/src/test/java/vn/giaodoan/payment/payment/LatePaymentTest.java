package vn.giaodoan.payment.payment;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.core.task.TaskExecutor;
import org.springframework.test.context.bean.override.convention.TestBean;
import vn.giaodoan.payment.gateway.MockPaymentGateway;
import vn.giaodoan.payment.ipn.VnpayIpnService;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.VnpayFixtures;
import vn.giaodoan.payment.support.VnpayIntegrationTest;

/**
 * Tiền về muộn (research.md D151; F3, FR-212): IPN thành công khi {@code payments} đã {@code CANCELLED}/{@code FAILED} thì
 * ghi nhận đã trả rồi hoàn toàn bộ, lý do {@code LATE_PAYMENT}; không phát {@code PaymentCompleted}.
 */
class LatePaymentTest extends VnpayIntegrationTest {

    private static final Instant RECEIVED_AT = Instant.parse("2026-12-09T08:20:00Z");
    private static final Instant DEADLINE = Instant.parse("2026-12-09T08:10:00Z");

    @TestBean(name = "refundTaskExecutor")
    TaskExecutor refundTaskExecutor;

    static TaskExecutor refundTaskExecutor() {
        return new SyncTaskExecutor();
    }

    @Autowired
    VnpayIpnService ipnService;

    @Autowired
    MockPaymentGateway gateway;

    private VnpayFixtures fixtures;

    @BeforeEach
    void setUp() {
        gateway.reset();
        fixtures = new VnpayFixtures(jdbc);
        clock.setInstant(RECEIVED_AT);
    }

    private String pay(String txnRef) {
        return ipnService.process(
                VnpayFixtures.ipn(HASH_SECRET, TMN_CODE, txnRef, VnpayFixtures.AMOUNT, "00", "00")).rspCode();
    }

    private Map<String, Object> payment(long id) {
        return jdbc.queryForMap("SELECT * FROM payments WHERE id = ?", id);
    }

    private List<String> eventTypes() {
        return jdbc.queryForList("SELECT event_type FROM outbox_events", String.class);
    }

    @ParameterizedTest(name = "tiền về khi thanh toán {0}: hoàn ngay sau commit")
    @ValueSource(strings = {"CANCELLED", "FAILED"})
    void lateMoneyIsRecordedThenRefunded(String status) {
        long paymentId = fixtures.payment(OrderEvents.newOrderId(), status, DEADLINE);
        String txnRef = fixtures.transaction(paymentId, "PENDING");

        assertThat(pay(txnRef)).isEqualTo("00");

        assertThat(fixtures.transactionStatus(txnRef)).isEqualTo("SUCCESS");
        assertThat(jdbc.queryForMap("SELECT reason, status FROM refunds WHERE payment_id = ?", paymentId))
                .containsEntry("reason", "LATE_PAYMENT").containsEntry("status", "SUCCESS");
        assertThat(payment(paymentId)).containsEntry("status", "REFUNDED");
        assertThat(((Timestamp) payment(paymentId).get("paid_at")).toInstant()).isEqualTo(VnpayFixtures.PAID_AT);
        assertThat(eventTypes()).containsExactly("PaymentRefunded");
    }

    @ParameterizedTest(name = "tiền về khi thanh toán {0}, cổng từ chối hoàn: giữ PAID, lệnh chờ")
    @ValueSource(strings = {"CANCELLED", "FAILED"})
    void untilTheRefundSucceedsThePaymentStaysPaid(String status) {
        gateway.failNextRefunds(1);
        long paymentId = fixtures.payment(OrderEvents.newOrderId(), status, DEADLINE);
        String txnRef = fixtures.transaction(paymentId, "PENDING");

        assertThat(pay(txnRef)).isEqualTo("00");

        assertThat(payment(paymentId)).containsEntry("status", "PAID");
        assertThat(((Timestamp) payment(paymentId).get("paid_at")).toInstant()).isEqualTo(VnpayFixtures.PAID_AT);
        Map<String, Object> refund = jdbc.queryForMap("SELECT * FROM refunds WHERE payment_id = ?", paymentId);
        assertThat(refund).containsEntry("reason", "LATE_PAYMENT").containsEntry("status", "PENDING");
        assertThat(((Number) refund.get("retry_count")).intValue()).isEqualTo(1);
        assertThat(eventTypes()).isEmpty();
        // IPN giao lại: trùng, không tạo lệnh thứ hai
        assertThat(pay(txnRef)).isEqualTo("02");
        assertThat(fixtures.count("refunds")).isEqualTo(1);
    }
}
