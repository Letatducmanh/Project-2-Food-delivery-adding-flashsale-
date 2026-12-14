package vn.giaodoan.payment.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.core.task.TaskExecutor;
import org.springframework.test.context.bean.override.convention.TestBean;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.PaymentIntegrationTest;
import vn.giaodoan.payment.support.VnpayFixtures;

/**
 * {@link PaymentResultService#apply} — điểm nối (b), bảng quyết định research.md D151 (FR-133–FR-135, FR-152, FR-219),
 * gọi trực tiếp trên PostgreSQL thật. Thành công khi {@code payments} {@code CANCELLED}/{@code FAILED} là tiền về muộn:
 * ghi nhận đã trả rồi hoàn (chi tiết ở {@code LatePaymentTest}).
 */
@ExtendWith(OutputCaptureExtension.class)
class PaymentResultServiceTest extends PaymentIntegrationTest {

    private static final Instant RECEIVED_AT = Instant.parse("2026-12-09T08:03:12.481Z");
    private static final Instant DEADLINE = Instant.parse("2026-12-09T08:10:00Z");

    @TestBean(name = "refundTaskExecutor")
    TaskExecutor refundTaskExecutor;

    static TaskExecutor refundTaskExecutor() {
        return new SyncTaskExecutor();
    }

    @Autowired
    PaymentResultService service;

    private VnpayFixtures fixtures;
    private long orderId;

    @BeforeEach
    void fixtures() {
        fixtures = new VnpayFixtures(jdbc);
        orderId = OrderEvents.newOrderId();
    }

    private static PaymentResult success(String txnRef) {
        return new PaymentResult(txnRef, true, "14012345", "NCB", "00", "00", VnpayFixtures.PAID_AT, RECEIVED_AT);
    }

    private static PaymentResult failure(String txnRef) {
        return new PaymentResult(txnRef, false, "0", "NCB", "24", "02", VnpayFixtures.PAID_AT, RECEIVED_AT);
    }

    private Map<String, Object> payment(long id) {
        return jdbc.queryForMap("SELECT * FROM payments WHERE id = ?", id);
    }

    private Map<String, Object> transaction(String txnRef) {
        return jdbc.queryForMap("SELECT * FROM payment_transactions WHERE txn_ref = ?", txnRef);
    }

    private List<Map<String, Object>> outbox() {
        return jdbc.queryForList("SELECT id, event_type, aggregate_id, topic, status, payload::text AS payload "
                + "FROM outbox_events ORDER BY created_at");
    }

    private static Instant instant(Object value) {
        return value == null ? null : ((Timestamp) value).toInstant();
    }

    private void assertNothingChanged(long paymentId, String paymentStatus, int version, String txnRef,
            String txnStatus) {
        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo(paymentStatus);
        assertThat(fixtures.paymentVersion(paymentId)).isEqualTo(version);
        assertThat(fixtures.transactionStatus(txnRef)).isEqualTo(txnStatus);
        assertThat(outbox()).isEmpty();
    }

    // ---- thành công ----

    @Test
    void successOnAPendingPaymentMarksTheTransactionAndThePaymentAndWritesOnePaymentCompleted() {
        long paymentId = fixtures.payment(orderId, "PENDING", DEADLINE);
        String txnRef = fixtures.transaction(paymentId, "PENDING");

        ApplyOutcome outcome = service.apply(success(txnRef));

        assertThat(outcome).isEqualTo(ApplyOutcome.APPLIED);
        Map<String, Object> tx = transaction(txnRef);
        assertThat(tx.get("status")).isEqualTo("SUCCESS");
        assertThat(tx.get("vnp_transaction_no")).isEqualTo("14012345");
        assertThat(tx.get("bank_code")).isEqualTo("NCB");
        assertThat(tx.get("vnp_response_code")).isEqualTo("00");
        assertThat(tx.get("vnp_transaction_status")).isEqualTo("00");
        assertThat(instant(tx.get("vnp_pay_date"))).isEqualTo(VnpayFixtures.PAID_AT);
        assertThat(instant(tx.get("completed_at"))).isEqualTo(RECEIVED_AT);
        Map<String, Object> payment = payment(paymentId);
        assertThat(payment.get("status")).isEqualTo("PAID");
        assertThat(instant(payment.get("paid_at"))).isEqualTo(VnpayFixtures.PAID_AT);
        assertThat(((Number) payment.get("version")).intValue()).isEqualTo(1);
        List<Map<String, Object>> events = outbox();
        assertThat(events).hasSize(1);
        assertThat(events.get(0)).containsEntry("event_type", "PaymentCompleted")
                .containsEntry("aggregate_id", Long.toString(orderId)).containsEntry("topic", "payment-events")
                .containsEntry("status", "PENDING");
        JsonNode payload = JSON.readTree((String) events.get(0).get("payload"));
        assertThat(payload.get("orderId").asLong()).isEqualTo(orderId);
        assertThat(payload.get("orderCode").asString()).isEqualTo(OrderEvents.orderCode(orderId));
        assertThat(payload.get("customerId").asLong()).isEqualTo(OrderEvents.CUSTOMER_ID);
        assertThat(payload.get("amount").asLong()).isEqualTo(VnpayFixtures.AMOUNT);
        assertThat(Instant.parse(payload.get("paidAt").asString())).isEqualTo(VnpayFixtures.PAID_AT);
        assertThat(Instant.parse(payload.get("occurredAt").asString())).isEqualTo(RECEIVED_AT);
        assertThat(payload.has("vnpTransactionNo")).isFalse();
    }

    @Test
    void theSameResultAppliedAgainIsADuplicateAndChangesNothingMore() {
        long paymentId = fixtures.payment(orderId, "PENDING", DEADLINE);
        String txnRef = fixtures.transaction(paymentId, "PENDING");
        service.apply(success(txnRef));

        ApplyOutcome second = service.apply(success(txnRef));

        assertThat(second).isEqualTo(ApplyOutcome.DUPLICATE);
        assertThat(fixtures.paymentVersion(paymentId)).isEqualTo(1);
        assertThat(outbox()).hasSize(1);
    }

    @ParameterizedTest(name = "giao dịch {0} → DUPLICATE")
    @ValueSource(strings = {"SUCCESS", "FAILED"})
    void aTransactionThatIsNoLongerPendingIsADuplicateForAnyResult(String txnStatus) {
        long paymentId = fixtures.payment(orderId, "PENDING", DEADLINE);
        String txnRef = fixtures.transaction(paymentId, txnStatus);

        assertThat(service.apply(success(txnRef))).isEqualTo(ApplyOutcome.DUPLICATE);
        assertThat(service.apply(failure(txnRef))).isEqualTo(ApplyOutcome.DUPLICATE);

        assertNothingChanged(paymentId, "PENDING", 0, txnRef, txnStatus);
    }

    @ParameterizedTest(name = "thanh toán {0} đã có giao dịch SUCCESS: kết quả thành công thứ hai → SECOND_SUCCESS")
    @ValueSource(strings = {"PAID", "REFUNDED"})
    void aSecondSuccessIsReportedAndChangesNothing(String paymentStatus, CapturedOutput output) {
        long paymentId = fixtures.payment(orderId, paymentStatus, DEADLINE);
        fixtures.transaction(paymentId, "SUCCESS");
        String second = fixtures.transaction(paymentId, "PENDING");

        ApplyOutcome outcome = service.apply(success(second));

        assertThat(outcome).isEqualTo(ApplyOutcome.SECOND_SUCCESS);
        assertNothingChanged(paymentId, paymentStatus, 0, second, "PENDING");
        assertThat(output.getAll().lines()
                .filter(l -> l.contains("WARN") && l.contains(OrderEvents.orderCode(orderId)) && l.contains(second)
                        && l.contains("14012345")))
                .as("một dòng WARN có mã đơn, txnRef và vnp_TransactionNo").hasSize(1);
    }

    @Test
    void aSecondSuccessWhileThePaymentIsStillPendingCannotHappenButStillDoesNotDoubleCharge() {
        // Dữ liệu bất thường: payments còn PENDING nhưng đã có giao dịch SUCCESS khác -> vẫn không phát thêm gì
        long paymentId = fixtures.payment(orderId, "PENDING", DEADLINE);
        fixtures.transaction(paymentId, "SUCCESS");
        String second = fixtures.transaction(paymentId, "PENDING");

        ApplyOutcome outcome = service.apply(success(second));

        assertThat(outcome).isEqualTo(ApplyOutcome.SECOND_SUCCESS);
        assertNothingChanged(paymentId, "PENDING", 0, second, "PENDING");
    }

    @ParameterizedTest(name = "thành công khi thanh toán {0} mà không có giao dịch SUCCESS → lỗi")
    @ValueSource(strings = {"PAID", "REFUNDED"})
    void successOnAPaidPaymentWithoutASuccessfulTransactionThrows(String paymentStatus) {
        long paymentId = fixtures.payment(orderId, paymentStatus, DEADLINE);
        String txnRef = fixtures.transaction(paymentId, "PENDING");

        assertThatThrownBy(() -> service.apply(success(txnRef))).isInstanceOf(RuntimeException.class);

        assertNothingChanged(paymentId, paymentStatus, 0, txnRef, "PENDING");
    }

    @ParameterizedTest(name = "thành công khi thanh toán {0}: tiền về muộn, hoàn LATE_PAYMENT, không PaymentCompleted")
    @ValueSource(strings = {"CANCELLED", "FAILED"})
    void successOnACancelledOrFailedPaymentRecordsTheMoneyAndRefundsIt(String paymentStatus) {
        long paymentId = fixtures.payment(orderId, paymentStatus, DEADLINE);
        String txnRef = fixtures.transaction(paymentId, "PENDING");

        ApplyOutcome outcome = service.apply(success(txnRef));

        assertThat(outcome).isEqualTo(ApplyOutcome.APPLIED);
        assertThat(fixtures.transactionStatus(txnRef)).isEqualTo("SUCCESS");
        assertThat(instant(payment(paymentId).get("paid_at"))).isEqualTo(VnpayFixtures.PAID_AT);
        assertThat(jdbc.queryForObject("SELECT reason FROM refunds WHERE payment_id = ?", String.class, paymentId))
                .isEqualTo("LATE_PAYMENT");
        // refundTaskExecutor đồng bộ và cổng giả nhận: lệnh hoàn đã xong ngay sau commit
        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo("REFUNDED");
        assertThat(outbox()).extracting(row -> row.get("event_type")).containsExactly("PaymentRefunded");
    }

    // ---- thất bại ----

    @Test
    void failureOnAPendingPaymentMarksFailedAndWritesPaymentFailed() {
        long paymentId = fixtures.payment(orderId, "PENDING", DEADLINE);
        String txnRef = fixtures.transaction(paymentId, "PENDING");

        ApplyOutcome outcome = service.apply(failure(txnRef));

        assertThat(outcome).isEqualTo(ApplyOutcome.APPLIED);
        Map<String, Object> tx = transaction(txnRef);
        assertThat(tx.get("status")).isEqualTo("FAILED");
        assertThat(tx.get("vnp_response_code")).isEqualTo("24");
        assertThat(tx.get("vnp_transaction_status")).isEqualTo("02");
        assertThat(instant(tx.get("completed_at"))).isEqualTo(RECEIVED_AT);
        Map<String, Object> payment = payment(paymentId);
        assertThat(payment.get("status")).isEqualTo("FAILED");
        assertThat(payment.get("paid_at")).isNull();
        assertThat(((Number) payment.get("version")).intValue()).isEqualTo(1);
        List<Map<String, Object>> events = outbox();
        assertThat(events).hasSize(1);
        assertThat(events.get(0)).containsEntry("event_type", "PaymentFailed");
        JsonNode payload = JSON.readTree((String) events.get(0).get("payload"));
        assertThat(payload.get("vnpResponseCode").asString()).isEqualTo("24");
        assertThat(payload.get("orderId").asLong()).isEqualTo(orderId);
        assertThat(payload.has("paidAt")).isFalse();
    }

    @ParameterizedTest(name = "thất bại khi thanh toán {0}: chỉ giao dịch thành FAILED, không sự kiện")
    @ValueSource(strings = {"PAID", "FAILED", "CANCELLED", "REFUNDED"})
    void failureOnAPaymentThatIsNotPendingOnlyFailsTheTransaction(String paymentStatus) {
        long paymentId = fixtures.payment(orderId, paymentStatus, DEADLINE);
        if ("PAID".equals(paymentStatus) || "REFUNDED".equals(paymentStatus)) {
            fixtures.transaction(paymentId, "SUCCESS");
        }
        String txnRef = fixtures.transaction(paymentId, "PENDING");

        ApplyOutcome outcome = service.apply(failure(txnRef));

        assertThat(outcome).isEqualTo(ApplyOutcome.APPLIED);
        assertThat(fixtures.transactionStatus(txnRef)).isEqualTo("FAILED");
        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo(paymentStatus);
        assertThat(fixtures.paymentVersion(paymentId)).isZero();
        assertThat(outbox()).isEmpty();
    }

    @Test
    void aLateFailureAfterASuccessDoesNotUndoThePayment() {
        long paymentId = fixtures.payment(orderId, "PENDING", DEADLINE);
        String first = fixtures.transaction(paymentId, "PENDING");
        String other = fixtures.transaction(paymentId, "PENDING");
        service.apply(success(first));

        ApplyOutcome outcome = service.apply(failure(other));

        assertThat(outcome).isEqualTo(ApplyOutcome.APPLIED);
        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo("PAID");
        assertThat(fixtures.transactionStatus(other)).isEqualTo("FAILED");
        assertThat(outbox()).hasSize(1);
    }

    // ---- lỗi và giao dịch ----

    @Test
    void anUnknownTxnRefIsAnError() {
        assertThatThrownBy(() -> service.apply(success("KHONGCO")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /** FR-137: {@code apply} ném thì rollback cả outbox. Lỗi gây bằng một trigger hoãn tới lúc commit, sau khi mọi ghi đã xong. */
    @Test
    void whenApplyFailsAtCommitEverythingIncludingTheOutboxRollsBack() {
        long paymentId = fixtures.payment(orderId, "PENDING", DEADLINE);
        String txnRef = fixtures.transaction(paymentId, "PENDING");
        jdbc.execute("""
                CREATE OR REPLACE FUNCTION test_fail_outbox() RETURNS trigger AS $$
                BEGIN RAISE EXCEPTION 'loi co y cua test'; END $$ LANGUAGE plpgsql""");
        jdbc.execute("""
                CREATE CONSTRAINT TRIGGER test_fail_outbox_trg AFTER INSERT ON outbox_events
                DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION test_fail_outbox()""");
        try {
            assertThatThrownBy(() -> service.apply(success(txnRef))).isInstanceOf(RuntimeException.class);

            assertNothingChanged(paymentId, "PENDING", 0, txnRef, "PENDING");
            assertThat(transaction(txnRef).get("completed_at")).isNull();
        } finally {
            jdbc.execute("DROP TRIGGER IF EXISTS test_fail_outbox_trg ON outbox_events");
            jdbc.execute("DROP FUNCTION IF EXISTS test_fail_outbox()");
        }
    }
}
