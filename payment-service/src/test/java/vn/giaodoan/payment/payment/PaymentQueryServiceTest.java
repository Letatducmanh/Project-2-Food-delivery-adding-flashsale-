package vn.giaodoan.payment.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.RecordComponent;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.PaymentIntegrationTest;
import vn.giaodoan.payment.support.VnpayFixtures;
import vn.giaodoan.payment.web.ApiException;
import vn.giaodoan.payment.web.ErrorCode;

/**
 * {@link PaymentQueryService#get} (contracts/payment-api.md mục 3; FR-125, FR-136; kịch bản 27, 28): trạng thái của
 * {@code payments}, giao dịch gần nhất, lệnh hoàn gần nhất; {@code PREPARING} khi chưa có bản ghi; chỉ đọc; không lộ
 * {@code txn_ref}, chữ ký, ngân hàng hay mã VNPay.
 */
class PaymentQueryServiceTest extends PaymentIntegrationTest {

    private static final Instant DEADLINE = Instant.parse("2026-12-09T08:10:00Z");
    private static final Instant T0 = Instant.parse("2026-12-09T08:02:40Z");
    private static final long CUSTOMER = OrderEvents.CUSTOMER_ID;

    @Autowired
    PaymentQueryService service;

    private VnpayFixtures fixtures;
    private long orderId;

    @BeforeEach
    void setUp() {
        fixtures = new VnpayFixtures(jdbc);
        orderId = OrderEvents.newOrderId();
    }

    private PaymentStatusResponse full(long customerId, long order) {
        return (PaymentStatusResponse) service.get(customerId, order);
    }

    @Test
    void aPaidPaymentReturnsEveryFieldOfTheContract() {
        long paymentId = fixtures.payment(orderId, "PAID", DEADLINE);
        fixtures.transaction(paymentId, "SUCCESS", T0);

        PaymentStatusResponse response = full(CUSTOMER, orderId);

        assertThat(response.orderId()).isEqualTo(orderId);
        assertThat(response.orderCode()).isEqualTo(OrderEvents.orderCode(orderId));
        assertThat(response.method()).isEqualTo("VNPAY");
        assertThat(response.amount()).isEqualTo(VnpayFixtures.AMOUNT);
        assertThat(response.paymentStatus()).isEqualTo("PAID");
        assertThat(response.paymentDeadline()).isEqualTo(DEADLINE);
        assertThat(response.paidAt()).isEqualTo(VnpayFixtures.PAID_AT);
        assertThat(response.refundedAt()).isNull();
        assertThat(response.latestTransaction()).isNotNull();
        assertThat(response.latestTransaction().status()).isEqualTo("SUCCESS");
        assertThat(response.latestTransaction().createdAt()).isEqualTo(T0);
        assertThat(response.latestTransaction().expiresAt()).isEqualTo(T0.plusSeconds(600));
        assertThat(response.latestTransaction().completedAt()).isEqualTo(T0.plusSeconds(30));
        assertThat(response.refund()).isNull();
    }

    @Test
    void theLatestTransactionIsTheOneCreatedLast() {
        long paymentId = fixtures.payment(orderId, "PENDING", DEADLINE);
        fixtures.transaction(paymentId, "FAILED", T0);
        fixtures.transaction(paymentId, "PENDING", T0.plusSeconds(120));

        PaymentStatusResponse response = full(CUSTOMER, orderId);

        assertThat(response.paymentStatus()).isEqualTo("PENDING");
        assertThat(response.latestTransaction().status()).isEqualTo("PENDING");
        assertThat(response.latestTransaction().createdAt()).isEqualTo(T0.plusSeconds(120));
        assertThat(response.latestTransaction().completedAt()).isNull();
    }

    @Test
    void aPendingPaymentWithoutATransactionHasNoLatestTransaction() {
        fixtures.payment(orderId, "PENDING", DEADLINE);

        PaymentStatusResponse response = full(CUSTOMER, orderId);

        assertThat(response.paymentStatus()).isEqualTo("PENDING");
        assertThat(response.latestTransaction()).isNull();
        assertThat(response.refund()).isNull();
    }

    @Test
    void aRefundedPaymentCarriesRefundedAtAndTheLatestRefund() {
        long paymentId = fixtures.payment(orderId, "REFUNDED", DEADLINE);
        fixtures.transaction(paymentId, "SUCCESS", T0);
        fixtures.refund(paymentId, "FAILED", "CUSTOMER_CANCELLED", T0.plusSeconds(100));
        fixtures.refund(paymentId, "SUCCESS", "CUSTOMER_CANCELLED", T0.plusSeconds(200));

        PaymentStatusResponse response = full(CUSTOMER, orderId);

        assertThat(response.paymentStatus()).isEqualTo("REFUNDED");
        assertThat(response.refundedAt()).isEqualTo(VnpayFixtures.PAID_AT.plusSeconds(3600));
        assertThat(response.refund().status()).isEqualTo("SUCCESS");
        assertThat(response.refund().reason()).isEqualTo("CUSTOMER_CANCELLED");
    }

    @Test
    void aFailedRefundOnAPaidPaymentIsVisible() {
        long paymentId = fixtures.payment(orderId, "PAID", DEADLINE);
        fixtures.transaction(paymentId, "SUCCESS", T0);
        fixtures.refund(paymentId, "FAILED", "LATE_PAYMENT", T0.plusSeconds(100));

        PaymentStatusResponse response = full(CUSTOMER, orderId);

        assertThat(response.paymentStatus()).isEqualTo("PAID");
        assertThat(response.refund().status()).isEqualTo("FAILED");
        assertThat(response.refund().reason()).isEqualTo("LATE_PAYMENT");
    }

    @Test
    void withNoRecordTheAnswerIsPreparing() {
        Object view = service.get(CUSTOMER, orderId);

        assertThat(view).isInstanceOfSatisfying(PaymentPreparingResponse.class, preparing -> {
            assertThat(preparing.orderId()).isEqualTo(orderId);
            assertThat(preparing.paymentStatus()).isEqualTo("PREPARING");
            assertThat(preparing.retryAfterSeconds()).isEqualTo(2);
        });
    }

    @Test
    void aPaymentOfAnotherCustomerIsNotFound() {
        fixtures.payment(orderId, "PAID", DEADLINE);

        assertThatThrownBy(() -> service.get(CUSTOMER + 1, orderId)).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.status()).isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(e.code()).isEqualTo(ErrorCode.PAYMENT_NOT_FOUND);
        });
    }

    @Test
    void aCodPaymentHasNoTransactionNoRefundAndNoDeadline() {
        fixtures.payment(orderId, CUSTOMER, "COD", "PAID", null);

        PaymentStatusResponse response = full(CUSTOMER, orderId);

        assertThat(response.method()).isEqualTo("COD");
        assertThat(response.paymentStatus()).isEqualTo("PAID");
        assertThat(response.latestTransaction()).isNull();
        assertThat(response.refund()).isNull();
        assertThat(response.paymentDeadline()).isNull();
        assertThat(response.paidAt()).isEqualTo(VnpayFixtures.PAID_AT);
    }

    @Test
    void readingChangesNoData() {
        long paymentId = fixtures.payment(orderId, "PENDING", DEADLINE);
        fixtures.transaction(paymentId, "PENDING", T0);
        Map<String, Object> before = jdbc.queryForMap("SELECT * FROM payments WHERE id = ?", paymentId);

        for (int i = 0; i < 3; i++) {
            service.get(CUSTOMER, orderId);
            service.get(CUSTOMER, OrderEvents.newOrderId());
        }

        assertThat(jdbc.queryForMap("SELECT * FROM payments WHERE id = ?", paymentId)).isEqualTo(before);
        assertThat(fixtures.count("payments")).isEqualTo(1);
        assertThat(fixtures.count("payment_transactions")).isEqualTo(1);
        assertThat(fixtures.count("refunds")).isZero();
        assertThat(fixtures.count("outbox_events")).isZero();
        assertThat(fixtures.count("vnpay_ipn_logs")).isZero();
    }

    @Test
    void theAnswerDependsOnlyOnTheCustomerAndTheOrderNeverOnBrowserParameters() throws Exception {
        assertThat(Arrays.stream(PaymentQueryService.class.getMethods()).filter(m -> m.getName().equals("get"))
                .map(m -> m.getParameterCount())).containsExactly(2);
    }

    @Test
    void noSecretFieldIsExposed() {
        long paymentId = fixtures.payment(orderId, "PAID", DEADLINE);
        String txnRef = fixtures.transaction(paymentId, "SUCCESS", T0);

        String json = JSON.writeValueAsString(service.get(CUSTOMER, orderId));

        assertThat(json).doesNotContain(txnRef).doesNotContain("txnRef").doesNotContain("14000001")
                .doesNotContain("bankCode").doesNotContain("vnp_").doesNotContain("clientIp");
        List<String> names = Arrays.stream(PaymentStatusResponse.LatestTransaction.class.getRecordComponents())
                .map(RecordComponent::getName).toList();
        assertThat(names).containsExactly("status", "createdAt", "expiresAt", "completedAt");
        assertThat(Arrays.stream(PaymentStatusResponse.RefundSummary.class.getRecordComponents())
                .map(RecordComponent::getName)).containsExactly("status", "reason");
    }
}
