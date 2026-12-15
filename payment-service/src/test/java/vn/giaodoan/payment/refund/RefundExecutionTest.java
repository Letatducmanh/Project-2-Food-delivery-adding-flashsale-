package vn.giaodoan.payment.refund;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.payment.gateway.MockPaymentGateway;
import vn.giaodoan.payment.gateway.PaymentGatewayException;
import vn.giaodoan.payment.gateway.RefundCommand;
import vn.giaodoan.payment.gateway.RefundOutcome;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.VnpayFixtures;
import vn.giaodoan.payment.support.VnpayIntegrationTest;

/**
 * Điểm nối (c): {@code RefundService.execute} (research.md D153; FR-213–FR-216). Cổng là {@link MockPaymentGateway} bọc
 * spy; N = 5 (mặc định).
 */
@ExtendWith(OutputCaptureExtension.class)
class RefundExecutionTest extends VnpayIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-09T09:00:00Z");
    private static final Instant DEADLINE = Instant.parse("2026-12-09T08:10:00Z");

    @Autowired
    RefundService refunds;

    @Autowired
    PlatformTransactionManager transactionManager;

    @MockitoSpyBean
    MockPaymentGateway gateway;

    private VnpayFixtures fixtures;
    private TransactionTemplate transaction;
    private long orderId;
    private long paymentId;
    private String txnRef;
    private long refundId;

    @BeforeEach
    void setUp() {
        gateway.reset();
        fixtures = new VnpayFixtures(jdbc);
        transaction = new TransactionTemplate(transactionManager);
        clock.setInstant(NOW);
        orderId = OrderEvents.newOrderId();
        paymentId = fixtures.payment(orderId, "PAID", DEADLINE);
        txnRef = fixtures.transaction(paymentId, "SUCCESS");
        refundId = transaction.execute(
                status -> refunds.requestRefund(paymentId, RefundService.Reason.RESTAURANT_REJECTED)).getAsLong();
    }

    private Map<String, Object> refund() {
        return jdbc.queryForMap("SELECT * FROM refunds WHERE id = ?", refundId);
    }

    private Map<String, Object> payment() {
        return jdbc.queryForMap("SELECT * FROM payments WHERE id = ?", paymentId);
    }

    private List<Map<String, Object>> outbox() {
        return jdbc.queryForList("SELECT event_type, aggregate_id, payload::text AS payload FROM outbox_events");
    }

    private static Instant instant(Object value) {
        return value == null ? null : ((Timestamp) value).toInstant();
    }

    private int retryCount() {
        return ((Number) refund().get("retry_count")).intValue();
    }

    @Test
    void aSuccessfulRefundMarksTheRefundAndThePaymentAndWritesOnePaymentRefunded() {
        Instant later = NOW.plusSeconds(5);
        clock.setInstant(later);

        refunds.execute(refundId);

        assertThat(refund()).containsEntry("status", "SUCCESS").containsEntry("vnp_response_code", "00")
                .containsEntry("vnp_transaction_no", "MOCKR1");
        assertThat(retryCount()).isEqualTo(1);
        assertThat(instant(refund().get("completed_at"))).isEqualTo(later);
        assertThat(payment()).containsEntry("status", "REFUNDED");
        assertThat(instant(payment().get("refunded_at"))).isEqualTo(later);
        assertThat(instant(payment().get("paid_at"))).isEqualTo(VnpayFixtures.PAID_AT);
        assertThat(outbox()).hasSize(1);
        assertThat(outbox().get(0)).containsEntry("event_type", "PaymentRefunded")
                .containsEntry("aggregate_id", Long.toString(orderId));
        JsonNode payload = JSON.readTree((String) outbox().get(0).get("payload"));
        assertThat(payload.get("refundId").asLong()).isEqualTo(refundId);
        assertThat(payload.get("refundReason").asString()).isEqualTo("RESTAURANT_REJECTED");
        assertThat(Instant.parse(payload.get("refundedAt").asString())).isEqualTo(later);
        assertThat(payload.get("amount").asLong()).isEqualTo(VnpayFixtures.AMOUNT);
        assertThat(payload.get("orderId").asLong()).isEqualTo(orderId);
        assertThat(payload.get("orderCode").asString()).isEqualTo(OrderEvents.orderCode(orderId));
        assertThat(payload.get("customerId").asLong()).isEqualTo(OrderEvents.CUSTOMER_ID);
    }

    @Test
    void theCommandIsBuiltFromTheRefundAndTheSuccessfulTransaction() {
        refunds.execute(refundId);

        ArgumentCaptor<RefundCommand> command = ArgumentCaptor.forClass(RefundCommand.class);
        verify(gateway).refund(command.capture());
        assertThat(command.getValue().requestId()).isEqualTo(refund().get("vnp_request_id"));
        assertThat(command.getValue().txnRef()).isEqualTo(txnRef);
        assertThat(command.getValue().amount()).isEqualTo(VnpayFixtures.AMOUNT);
        assertThat(command.getValue().transactionNo()).isEqualTo("14000001");
        // created_at của giao dịch thanh toán gốc (VnpayFixtures: PAID_AT - 60 s)
        assertThat(command.getValue().transactionDate()).isEqualTo(VnpayFixtures.PAID_AT.minusSeconds(60));
        assertThat(command.getValue().orderCode()).isEqualTo(OrderEvents.orderCode(orderId));
    }

    /** FR-214: lệnh hoàn, thanh toán và outbox cùng một giao dịch; lỗi lúc commit thì không gì đổi. */
    @Test
    void whenTheCommitFailsNothingOfTheSuccessIsKept() {
        jdbc.execute("""
                CREATE OR REPLACE FUNCTION test_fail_outbox() RETURNS trigger AS $$
                BEGIN RAISE EXCEPTION 'loi co y cua test'; END $$ LANGUAGE plpgsql""");
        jdbc.execute("""
                CREATE CONSTRAINT TRIGGER test_fail_outbox_trg AFTER INSERT ON outbox_events
                DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION test_fail_outbox()""");
        try {
            assertThatThrownBy(() -> refunds.execute(refundId)).isInstanceOf(RuntimeException.class);

            assertThat(refund()).containsEntry("status", "PENDING");
            assertThat(retryCount()).isZero();
            assertThat(payment()).containsEntry("status", "PAID");
            assertThat(outbox()).isEmpty();
        } finally {
            jdbc.execute("DROP TRIGGER IF EXISTS test_fail_outbox_trg ON outbox_events");
            jdbc.execute("DROP FUNCTION IF EXISTS test_fail_outbox()");
        }
    }

    @Test
    void aRefusedRefundStaysPendingWithOneAttemptAndTheCode() {
        gateway.failNextRefunds(1);

        refunds.execute(refundId);

        assertThat(refund()).containsEntry("status", "PENDING").containsEntry("vnp_response_code", "99");
        assertThat(retryCount()).isEqualTo(1);
        assertThat((String) refund().get("last_error")).contains("99").hasSizeLessThanOrEqualTo(500);
        assertThat(refund().get("completed_at")).isNull();
        assertThat(payment()).containsEntry("status", "PAID");
        assertThat(outbox()).isEmpty();
    }

    @Test
    void anExceptionFromTheGatewayIsRecordedByClassNameOnly() {
        doThrow(new PaymentGatewayException("thông điệp thô không được lưu")).when(gateway).refund(any());

        refunds.execute(refundId);

        assertThat(refund()).containsEntry("status", "PENDING")
                .containsEntry("last_error", "PaymentGatewayException").containsEntry("vnp_response_code", null);
        assertThat(retryCount()).isEqualTo(1);
    }

    /** Bổ sung dưới T081: phản hồi lỗi không chữ ký vẫn mang mã gốc ({@code PaymentGatewayException.responseCode}). */
    @Test
    void anExceptionCarryingAResponseCodeStoresThatCode() {
        doThrow(PaymentGatewayException.withResponseCode("99")).when(gateway).refund(any());

        refunds.execute(refundId);

        assertThat(refund()).containsEntry("status", "PENDING").containsEntry("vnp_response_code", "99")
                .containsEntry("last_error", "vnp_ResponseCode 99");
        assertThat(retryCount()).isEqualTo(1);
    }

    @Test
    void aResponseCodeThatDoesNotFitTheColumnIsNotStored() {
        doReturn(new RefundOutcome(false, "12345", null, "vnp_ResponseCode 12345")).when(gateway).refund(any());

        refunds.execute(refundId);

        assertThat(refund()).containsEntry("vnp_response_code", null);
        assertThat(retryCount()).isEqualTo(1);
    }

    @Test
    void theFifthFailedAttemptMarksTheRefundFailedAndWarnsAndNoFurtherCallIsMade(CapturedOutput output) {
        gateway.failNextRefunds(100);

        for (int call = 1; call <= 4; call++) {
            refunds.execute(refundId);
            assertThat(refund()).as("lần %d", call).containsEntry("status", "PENDING");
        }
        refunds.execute(refundId);
        refunds.execute(refundId);

        assertThat(refund()).containsEntry("status", "FAILED");
        assertThat(retryCount()).isEqualTo(5);
        assertThat(refund().get("completed_at")).isNull();
        assertThat(refund().get("last_error")).isNotNull();
        assertThat(gateway.refundCalls()).isEqualTo(5);
        assertThat(gateway.receivedRequestIds()).hasSize(5).containsOnly((String) refund().get("vnp_request_id"));
        assertThat(payment()).containsEntry("status", "PAID");
        assertThat(outbox()).isEmpty();
        assertThat(output.getAll().lines()
                .filter(l -> l.contains("WARN") && l.contains(OrderEvents.orderCode(orderId))))
                .as("một dòng WARN có mã đơn").hasSize(1);
    }

    @Test
    void executingASuccessfulRefundAgainDoesNotCallTheGateway() {
        refunds.execute(refundId);

        refunds.execute(refundId);

        verify(gateway, times(1)).refund(any());
        assertThat(outbox()).hasSize(1);
    }

    @Test
    void aRefundLockedByAnotherWorkerIsSkippedSilently() throws Exception {
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Void> holder = CompletableFuture.runAsync(() -> transaction.executeWithoutResult(status -> {
            jdbc.queryForMap("SELECT * FROM refunds WHERE id = ? FOR UPDATE", refundId);
            locked.countDown();
            try {
                release.await(20, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));
        try {
            assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();

            CompletableFuture.runAsync(() -> refunds.execute(refundId)).get(5, TimeUnit.SECONDS);

            verify(gateway, never()).refund(any());
        } finally {
            release.countDown();
            holder.get(10, TimeUnit.SECONDS);
        }
        assertThat(retryCount()).isZero();
    }

    @Test
    void executingAnUnknownRefundDoesNothing() {
        refunds.execute(refundId + 1000);

        verify(gateway, never()).refund(any());
    }
}
