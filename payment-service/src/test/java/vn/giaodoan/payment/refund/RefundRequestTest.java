package vn.giaodoan.payment.refund;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.giaodoan.payment.payment.OrderCancelReason;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.VnpayFixtures;
import vn.giaodoan.payment.support.VnpayIntegrationTest;

/**
 * {@code RefundService.requestRefund} và câu chèn của {@code RefundStore} (research.md D153; FR-210, FR-213, FR-217,
 * FR-218). Không gọi cổng: chỉ tạo lệnh.
 */
class RefundRequestTest extends VnpayIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-09T09:00:00Z");
    private static final Instant DEADLINE = Instant.parse("2026-12-09T08:10:00Z");

    @Autowired
    RefundService refunds;

    @Autowired
    RefundStore store;

    @Autowired
    PlatformTransactionManager transactionManager;

    private VnpayFixtures fixtures;
    private TransactionTemplate transaction;

    @BeforeEach
    void setUp() {
        fixtures = new VnpayFixtures(jdbc);
        transaction = new TransactionTemplate(transactionManager);
        clock.setInstant(NOW);
    }

    private long paidPayment() {
        long paymentId = fixtures.payment(OrderEvents.newOrderId(), "PAID", DEADLINE);
        fixtures.transaction(paymentId, "SUCCESS");
        return paymentId;
    }

    private OptionalLong request(long paymentId, RefundService.Reason reason) {
        return transaction.execute(status -> refunds.requestRefund(paymentId, reason));
    }

    private List<Map<String, Object>> rows(long paymentId) {
        return jdbc.queryForList("SELECT * FROM refunds WHERE payment_id = ? ORDER BY id", paymentId);
    }

    @Test
    void aPaidVnpayPaymentGetsOnePendingRefundForTheWholeAmount() {
        long paymentId = paidPayment();

        OptionalLong id = request(paymentId, RefundService.Reason.CUSTOMER_CANCELLED);

        assertThat(id).isPresent();
        List<Map<String, Object>> rows = rows(paymentId);
        assertThat(rows).hasSize(1);
        Map<String, Object> row = rows.get(0);
        assertThat(((Number) row.get("id")).longValue()).isEqualTo(id.getAsLong());
        assertThat(((Number) row.get("amount")).longValue()).isEqualTo(VnpayFixtures.AMOUNT);
        assertThat(row.get("reason")).isEqualTo("CUSTOMER_CANCELLED");
        assertThat(row.get("status")).isEqualTo("PENDING");
        assertThat(((Number) row.get("retry_count")).intValue()).isZero();
        assertThat((String) row.get("vnp_request_id")).matches("[0-9a-f]{32}");
        assertThat(((Timestamp) row.get("requested_at")).toInstant()).isEqualTo(NOW);
        assertThat(row.get("completed_at")).isNull();
    }

    @ParameterizedTest(name = "thanh toán {0} không có lệnh hoàn")
    @ValueSource(strings = {"PENDING", "CANCELLED", "FAILED", "REFUNDED"})
    void aPaymentThatIsNotPaidGetsNoRefund(String status) {
        long paymentId = fixtures.payment(OrderEvents.newOrderId(), status, DEADLINE);

        assertThat(request(paymentId, RefundService.Reason.LATE_PAYMENT)).isEmpty();

        assertThat(rows(paymentId)).isEmpty();
    }

    @Test
    void aCodPaymentNeverGetsARefund() {
        long paymentId = fixtures.payment(OrderEvents.newOrderId(), OrderEvents.CUSTOMER_ID, "COD", "PAID", null);

        assertThat(request(paymentId, RefundService.Reason.CUSTOMER_CANCELLED)).isEmpty();

        assertThat(rows(paymentId)).isEmpty();
        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo("PAID");
    }

    @ParameterizedTest(name = "đã từng có lệnh {0}: không tạo thêm")
    @ValueSource(strings = {"PENDING", "SUCCESS", "FAILED"})
    void noSecondRefundIsCreatedOnceAnyRefundExists(String status) {
        long paymentId = paidPayment();
        fixtures.refund(paymentId, status, "CUSTOMER_CANCELLED", NOW.minusSeconds(60));

        assertThat(request(paymentId, RefundService.Reason.RESTAURANT_REJECTED)).isEmpty();

        assertThat(rows(paymentId)).hasSize(1);
    }

    @ParameterizedTest(name = "cancelReason {0} → lý do hoàn {1}")
    @CsvSource({"CUSTOMER_CANCELLED,CUSTOMER_CANCELLED", "RESTAURANT_REJECTED,RESTAURANT_REJECTED",
            "CONFIRMATION_TIMEOUT,CONFIRMATION_TIMEOUT", "PAYMENT_TIMEOUT,LATE_PAYMENT", "PAYMENT_FAILED,LATE_PAYMENT"})
    void theCancelReasonMapsToTheRefundReason(OrderCancelReason cancelReason, RefundService.Reason expected) {
        assertThat(RefundService.Reason.forCancelReason(cancelReason)).isEqualTo(expected);
    }

    @Test
    void requestingARefundOutsideATransactionIsRefused() {
        long paymentId = paidPayment();

        assertThatThrownBy(() -> refunds.requestRefund(paymentId, RefundService.Reason.CUSTOMER_CANCELLED))
                .isInstanceOf(IllegalTransactionStateException.class);

        assertThat(rows(paymentId)).isEmpty();
    }

    @Test
    void twoConcurrentInsertsForOnePaymentLeaveExactlyOneRowAndRaiseNoError() throws Exception {
        for (int round = 0; round < 20; round++) {
            long paymentId = paidPayment();
            CyclicBarrier barrier = new CyclicBarrier(2);
            CompletableFuture<OptionalLong> first = CompletableFuture.supplyAsync(() -> insert(paymentId, barrier));
            CompletableFuture<OptionalLong> second = CompletableFuture.supplyAsync(() -> insert(paymentId, barrier));

            OptionalLong a = first.get(30, TimeUnit.SECONDS);
            OptionalLong b = second.get(30, TimeUnit.SECONDS);

            assertThat(a.isPresent() ^ b.isPresent()).as("vòng %d: đúng một bên chèn được", round).isTrue();
            assertThat(rows(paymentId)).as("vòng %d", round).hasSize(1);
        }
    }

    private OptionalLong insert(long paymentId, CyclicBarrier barrier) {
        try {
            barrier.await(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return store.insertIfNoneEver(paymentId, VnpayFixtures.AMOUNT, "CUSTOMER_CANCELLED",
                UUID.randomUUID().toString().replace("-", ""), NOW);
    }

    @Test
    void theInsertDoesNothingWhenAFailedRefundExists() {
        long paymentId = paidPayment();
        fixtures.refund(paymentId, "FAILED", "CUSTOMER_CANCELLED", NOW.minusSeconds(60));

        OptionalLong id = store.insertIfNoneEver(paymentId, VnpayFixtures.AMOUNT, "CUSTOMER_CANCELLED",
                UUID.randomUUID().toString().replace("-", ""), NOW);

        assertThat(id).isEmpty();
        assertThat(rows(paymentId)).hasSize(1);
    }
}
