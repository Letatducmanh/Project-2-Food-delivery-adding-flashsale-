package vn.giaodoan.payment.reconcile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.core.task.TaskExecutor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import vn.giaodoan.payment.gateway.MockPaymentGateway;
import vn.giaodoan.payment.gateway.PaymentGatewayException;
import vn.giaodoan.payment.gateway.TransactionStatusResult;
import vn.giaodoan.payment.gateway.TransactionStatusResult.Status;
import vn.giaodoan.payment.ipn.VnpayIpnService;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.VnpayFixtures;
import vn.giaodoan.payment.support.VnpayIntegrationTest;

/**
 * Đối soát giao dịch VNPay còn {@code PENDING} khi IPN thất lạc (củng cố sau 011, việc 2 của mục 7.3
 * {@code docs/cat-giam-pham-vi.md}). Kết quả đi qua đúng {@code PaymentResultService.apply} như IPN. Test gọi
 * {@code runOnce()} trực tiếp (bộ lập lịch tắt ở surefire); cổng là {@link MockPaymentGateway} được theo dõi, mặc định chế
 * độ truy vấn {@code unknown}.
 */
@TestPropertySource(properties = "app.payment.reconcile.batch-size=3")
class PaymentReconcileServiceTest extends VnpayIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-09T09:00:00Z");
    /** Hạn thanh toán đã qua 6 phút: quá hạn cộng ân hạn 5 phút. */
    private static final Instant DUE = NOW.minus(Duration.ofMinutes(6));
    private static final long AMOUNT = VnpayFixtures.AMOUNT;
    private static final Instant PAY_DATE = Instant.parse("2026-12-09T08:50:00Z");

    @TestBean(name = "refundTaskExecutor")
    TaskExecutor refundTaskExecutor;

    static TaskExecutor refundTaskExecutor() {
        return new SyncTaskExecutor();
    }

    @Autowired
    PaymentReconcileService service;

    @Autowired
    VnpayIpnService ipn;

    @MockitoSpyBean
    MockPaymentGateway gateway;

    private VnpayFixtures fixtures;
    private ListAppender<ILoggingEvent> logs;
    private Logger serviceLogger;

    @BeforeEach
    void setUp() {
        gateway.reset();
        fixtures = new VnpayFixtures(jdbc);
        clock.setInstant(NOW);
        logs = new ListAppender<>();
        logs.start();
        serviceLogger = (Logger) LoggerFactory.getLogger(PaymentReconcileService.class);
        serviceLogger.addAppender(logs);
    }

    @AfterEach
    void detachAppender() {
        serviceLogger.detachAppender(logs);
    }

    private record Pending(long paymentId, String txnRef) {
    }

    private Pending pending(String paymentStatus, Instant expiresAt) {
        return pending("VNPAY", paymentStatus, expiresAt);
    }

    private Pending pending(String method, String paymentStatus, Instant expiresAt) {
        long paymentId = fixtures.payment(OrderEvents.newOrderId(), OrderEvents.CUSTOMER_ID, method, paymentStatus, expiresAt);
        String txnRef = fixtures.transaction(paymentId, "PENDING", expiresAt.minusSeconds(600));
        return new Pending(paymentId, txnRef);
    }

    private static TransactionStatusResult paid(long amount) {
        return new TransactionStatusResult(Status.PAID, "00", "00", "14012345", "NCB", amount, PAY_DATE);
    }

    private static TransactionStatusResult failed() {
        return new TransactionStatusResult(Status.FAILED, "00", "02", null, null, AMOUNT, null);
    }

    private void answer(Pending pending, TransactionStatusResult result) {
        doReturn(result).when(gateway).queryTransaction(argThat(lookup -> lookup != null
                && lookup.txnRef().equals(pending.txnRef())));
    }

    private int attempts(Pending pending) {
        return jdbc.queryForObject("SELECT reconcile_attempts FROM payment_transactions WHERE txn_ref = ?", Integer.class,
                pending.txnRef());
    }

    private int events(String type) {
        return jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE event_type = ?", Integer.class, type);
    }

    private void assertUntouched(Pending pending) {
        assertThat(fixtures.paymentStatus(pending.paymentId())).isEqualTo("PENDING");
        assertThat(fixtures.transactionStatus(pending.txnRef())).isEqualTo("PENDING");
        assertThat(fixtures.count("outbox_events")).isZero();
    }

    // ---- kết quả rõ ràng ----

    @Test
    void aClearSuccessMakesTheTransactionSuccessAndWritesExactlyOnePaymentCompleted() {
        Pending pending = pending("PENDING", DUE);
        answer(pending, paid(AMOUNT));

        service.runOnce();

        assertThat(fixtures.transactionStatus(pending.txnRef())).isEqualTo("SUCCESS");
        assertThat(fixtures.paymentStatus(pending.paymentId())).isEqualTo("PAID");
        assertThat(events("PaymentCompleted")).isEqualTo(1);
        assertThat(events("PaymentFailed")).isZero();
        assertThat(jdbc.queryForObject("SELECT paid_at FROM payments WHERE id = ?", Timestamp.class, pending.paymentId())
                .toInstant()).isEqualTo(PAY_DATE);
        assertThat(jdbc.queryForObject("SELECT vnp_transaction_no FROM payment_transactions WHERE txn_ref = ?",
                String.class, pending.txnRef())).isEqualTo("14012345");
    }

    @Test
    void aClearFailureMakesTheTransactionAndThePaymentFailedAndWritesOnePaymentFailed() {
        Pending pending = pending("PENDING", DUE);
        answer(pending, failed());

        service.runOnce();

        assertThat(fixtures.transactionStatus(pending.txnRef())).isEqualTo("FAILED");
        assertThat(fixtures.paymentStatus(pending.paymentId())).isEqualTo("FAILED");
        assertThat(events("PaymentFailed")).isEqualTo(1);
        assertThat(events("PaymentCompleted")).isZero();
    }

    // ---- kết quả không xác định: luôn giữ PENDING ----

    static Stream<Arguments> unclearResults() {
        return Stream.of(
                Arguments.of("UNKNOWN", new TransactionStatusResult(Status.UNKNOWN, "99", null, null, null, null, null)),
                Arguments.of("PENDING", new TransactionStatusResult(Status.PENDING, "00", "01", null, null, AMOUNT, null)),
                Arguments.of("NOT_FOUND", new TransactionStatusResult(Status.NOT_FOUND, "91", null, null, null, null, null)),
                Arguments.of("FAILED nhưng không phải mã 02", new TransactionStatusResult(Status.FAILED, "00", "07", null,
                        null, AMOUNT, null)),
                Arguments.of("FAILED mã phản hồi 99", new TransactionStatusResult(Status.FAILED, "99", "02", null, null,
                        AMOUNT, null)),
                Arguments.of("PAID lệch số tiền", paid(AMOUNT + 1)),
                Arguments.of("PAID không có số tiền",
                new TransactionStatusResult(Status.PAID, "00", "00", "14012345", "NCB", null, PAY_DATE)),
                Arguments.of("PAID nhưng vnp_ResponseCode không phải 00",
                        new TransactionStatusResult(Status.PAID, "99", "00", "14012345", "NCB", AMOUNT, PAY_DATE)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unclearResults")
    void anUnclearResultKeepsTheTransactionPendingAndWritesNoEvent(String name, TransactionStatusResult result) {
        Pending pending = pending("PENDING", DUE);
        answer(pending, result);

        service.runOnce();

        assertUntouched(pending);
        assertThat(attempts(pending)).isEqualTo(1);
        assertThat(logs.list).anyMatch(event -> event.getLevel() == Level.WARN);
    }

    @Test
    void aGatewayErrorKeepsTheTransactionPendingAndWritesNoEvent() {
        Pending pending = pending("PENDING", DUE);
        doThrow(new PaymentGatewayException("Không gọi được cổng thanh toán")).when(gateway).queryTransaction(any());

        service.runOnce();

        assertUntouched(pending);
        assertThat(attempts(pending)).isEqualTo(1);
        assertThat(logs.list).anyMatch(event -> event.getLevel() == Level.WARN);
    }

    @Test
    void theDefaultMockModeIsUnknownSoNothingChanges() {
        Pending pending = pending("PENDING", DUE);

        service.runOnce();

        assertUntouched(pending);
        assertThat(attempts(pending)).isEqualTo(1);
    }

    // ---- cùng đường với IPN: không xử lý trùng ----

    @Test
    void anIpnArrivingAfterTheJobGets02AndWritesNothingMore() {
        Pending pending = pending("PENDING", DUE);
        answer(pending, paid(AMOUNT));
        service.runOnce();

        var response = ipn.process(VnpayFixtures.ipn(HASH_SECRET, TMN_CODE, pending.txnRef(), AMOUNT, "00", "00"));

        assertThat(response.rspCode()).isEqualTo("02");
        assertThat(events("PaymentCompleted")).isEqualTo(1);
        assertThat(fixtures.paymentStatus(pending.paymentId())).isEqualTo("PAID");
    }

    @Test
    void aTransactionTheIpnAlreadyCompletedIsNeverAsked() {
        Pending pending = pending("PENDING", DUE);
        ipn.process(VnpayFixtures.ipn(HASH_SECRET, TMN_CODE, pending.txnRef(), AMOUNT, "00", "00"));

        service.runOnce();

        verify(gateway, times(0)).queryTransaction(any());
        assertThat(events("PaymentCompleted")).isEqualTo(1);
    }

    @Test
    void runningTheJobTwiceInARowDoesNotApplyTheResultTwice() {
        Pending pending = pending("PENDING", DUE);
        answer(pending, paid(AMOUNT));

        service.runOnce();
        clock.advance(Duration.ofMinutes(6));
        service.runOnce();

        assertThat(events("PaymentCompleted")).isEqualTo(1);
        verify(gateway, times(1)).queryTransaction(any());
        assertThat(fixtures.transactionStatus(pending.txnRef())).isEqualTo("SUCCESS");
    }

    @Test
    void twoJobsRunningAtTheSameTimeAskTheGatewayOncePerTransaction() throws Exception {
        Pending first = pending("PENDING", DUE);
        Pending second = pending("PENDING", DUE.minusSeconds(1));
        doAnswer(invocation -> {
            Thread.sleep(300);
            return paid(AMOUNT);
        }).when(gateway).queryTransaction(any());

        CompletableFuture<Void> a = CompletableFuture.runAsync(service::runOnce);
        CompletableFuture<Void> b = CompletableFuture.runAsync(service::runOnce);
        a.get(30, TimeUnit.SECONDS);
        b.get(30, TimeUnit.SECONDS);

        verify(gateway, times(2)).queryTransaction(any());
        assertThat(events("PaymentCompleted")).isEqualTo(2);
    }

    // ---- lỗi một giao dịch không chặn giao dịch khác ----

    @Test
    void aTransactionThatFailsDoesNotStopTheOthersOfTheBatch() {
        Pending broken = pending("PENDING", DUE.minusSeconds(10));
        Pending fine = pending("PENDING", DUE);
        doThrow(new IllegalStateException("lỗi giả lập")).when(gateway)
                .queryTransaction(argThat(lookup -> lookup != null && lookup.txnRef().equals(broken.txnRef())));
        answer(fine, paid(AMOUNT));

        service.runOnce();

        assertThat(fixtures.transactionStatus(fine.txnRef())).isEqualTo("SUCCESS");
        assertThat(fixtures.transactionStatus(broken.txnRef())).isEqualTo("PENDING");
        assertThat(attempts(broken)).isEqualTo(1);
    }

    @Test
    void aFailureWhileApplyingOneResultDoesNotStopTheOthersOfTheBatch() {
        Pending lost = pending("PENDING", DUE.minusSeconds(10));
        Pending fine = pending("PENDING", DUE);
        // Sau khi chọn, dòng giao dịch biến mất: apply ném lỗi cho giao dịch này
        doAnswer(invocation -> {
            jdbc.update("DELETE FROM payment_transactions WHERE txn_ref = ?", lost.txnRef());
            return paid(AMOUNT);
        }).when(gateway).queryTransaction(argThat(lookup -> lookup != null && lookup.txnRef().equals(lost.txnRef())));
        answer(fine, paid(AMOUNT));

        service.runOnce();

        assertThat(fixtures.transactionStatus(fine.txnRef())).isEqualTo("SUCCESS");
        assertThat(events("PaymentCompleted")).isEqualTo(1);
    }

    // ---- chặn hỏi vô tận ----

    @Test
    void aTransactionIsAskedAtMostTenTimesThenLeftPendingWithAWarning() {
        Pending pending = pending("PENDING", DUE);

        for (int run = 1; run <= 12; run++) {
            service.runOnce();
            clock.advance(Duration.ofMinutes(5));
        }

        verify(gateway, times(10)).queryTransaction(any());
        assertThat(attempts(pending)).isEqualTo(10);
        assertUntouched(pending);
        assertThat(logs.list).anyMatch(event -> event.getLevel() == Level.WARN
                && event.getFormattedMessage().contains("ngừng") && event.getFormattedMessage().contains(pending.txnRef()));
    }

    @Test
    void aTransactionAlreadyAskedTenTimesIsNotAskedAgain() {
        Pending pending = pending("PENDING", DUE);
        jdbc.update("UPDATE payment_transactions SET reconcile_attempts = 10, last_reconciled_at = ? WHERE txn_ref = ?",
                Timestamp.from(NOW.minus(Duration.ofDays(1))), pending.txnRef());

        service.runOnce();

        verify(gateway, times(0)).queryTransaction(any());
        assertThat(attempts(pending)).isEqualTo(10);
    }

    @Test
    void twoAsksAreAtLeastFiveMinutesApart() {
        Pending pending = pending("PENDING", DUE);

        service.runOnce();
        clock.advance(Duration.ofMinutes(5).minusSeconds(1));
        service.runOnce();
        verify(gateway, times(1)).queryTransaction(any());

        clock.advance(Duration.ofSeconds(1));
        service.runOnce();

        verify(gateway, times(2)).queryTransaction(any());
        assertThat(attempts(pending)).isEqualTo(2);
    }

    // ---- chọn ứng viên ----

    @Test
    void aTransactionIsAskedOnlyOnceItsExpiryPlusTheFiveMinuteGraceHasPassed() {
        Pending atGrace = pending("PENDING", NOW.minus(Duration.ofMinutes(5)));
        Pending justBefore = pending("PENDING", NOW.minus(Duration.ofMinutes(5)).plusSeconds(1));
        Pending notExpired = pending("PENDING", NOW.plus(Duration.ofMinutes(1)));

        service.runOnce();

        assertThat(attempts(atGrace)).isEqualTo(1);
        assertThat(attempts(justBefore)).isZero();
        assertThat(attempts(notExpired)).isZero();
        verify(gateway, times(1)).queryTransaction(any());
    }

    @Test
    void onlyPendingTransactionsOfVnpayPaymentsAreSelected() {
        Pending cod = pending("COD", "PENDING", DUE);
        long donePayment = fixtures.payment(OrderEvents.newOrderId(), "PAID", DUE);
        String doneTxn = fixtures.transaction(donePayment, "SUCCESS", DUE.minusSeconds(600));
        String failedTxn = fixtures.transaction(donePayment, "FAILED", DUE.minusSeconds(600));

        service.runOnce();

        verify(gateway, times(0)).queryTransaction(any());
        assertThat(attempts(cod)).isZero();
        assertThat(fixtures.transactionStatus(doneTxn)).isEqualTo("SUCCESS");
        assertThat(fixtures.transactionStatus(failedTxn)).isEqualTo("FAILED");
    }

    @Test
    void oneRunAsksAtMostBatchSizeTransactionsOldestFirst() {
        Pending oldest = pending("PENDING", DUE.minusSeconds(40));
        Pending second = pending("PENDING", DUE.minusSeconds(30));
        Pending third = pending("PENDING", DUE.minusSeconds(20));
        Pending newest = pending("PENDING", DUE.minusSeconds(10));

        service.runOnce();

        assertThat(List.of(attempts(oldest), attempts(second), attempts(third), attempts(newest)))
                .containsExactly(1, 1, 1, 0);

        service.runOnce();

        assertThat(attempts(newest)).isEqualTo(1);
    }

    // ---- tiền về sau khi đơn đã hủy ----

    @Test
    void moneyConfirmedAfterTheOrderWasCancelledIsRefundedAsLatePayment() {
        Pending pending = pending("CANCELLED", DUE);
        answer(pending, paid(AMOUNT));

        service.runOnce();

        assertThat(fixtures.paymentStatus(pending.paymentId())).isEqualTo("REFUNDED");
        assertThat(fixtures.transactionStatus(pending.txnRef())).isEqualTo("SUCCESS");
        assertThat(events("PaymentCompleted")).isZero();
        assertThat(events("PaymentRefunded")).isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT reason || ':' || status FROM refunds", String.class))
                .containsExactly("LATE_PAYMENT:SUCCESS");
    }

    // ---- không giữ khóa DB lúc gọi cổng ----

    @Test
    void noRowLockIsHeldWhileTheGatewayIsCalled() throws Exception {
        Pending pending = pending("PENDING", DUE);
        AtomicBoolean probed = new AtomicBoolean();
        doAnswer(invocation -> {
            // Luồng khác, kết nối khác: nếu service giữ khóa dòng thì NOWAIT ném lỗi ngay
            CompletableFuture.runAsync(() -> {
                jdbc.queryForObject("SELECT id FROM payments WHERE id = ? FOR UPDATE NOWAIT", Long.class,
                        pending.paymentId());
                jdbc.queryForObject("SELECT id FROM payment_transactions WHERE txn_ref = ? FOR UPDATE NOWAIT", Long.class,
                        pending.txnRef());
                probed.set(true);
            }).get(10, TimeUnit.SECONDS);
            return paid(AMOUNT);
        }).when(gateway).queryTransaction(any());

        service.runOnce();

        assertThat(probed).isTrue();
        assertThat(fixtures.paymentStatus(pending.paymentId())).isEqualTo("PAID");
    }
}
