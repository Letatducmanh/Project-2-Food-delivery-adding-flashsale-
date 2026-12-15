package vn.giaodoan.payment.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vn.giaodoan.payment.config.PaymentProperties;

/**
 * Cổng giả lập (research.md D147): dựng liên kết bằng cùng {@link VnpaySigner} và cùng bộ tham số như VNPay, khác duy nhất
 * địa chỉ gốc; hoàn tiền theo {@code refund-mode} và móc điều khiển; truy vấn trạng thái từ bộ nhớ. Không cần Spring.
 */
class MockPaymentGatewayTest {

    private static final String MOCK_URL = "https://mock.vnpay.invalid/paymentv2/vpcpay.html";
    private static final Instant CREATED = Instant.parse("2026-12-09T08:03:11Z");
    private static final Instant EXPIRES = Instant.parse("2026-12-09T08:13:11Z");

    private final String secret = UUID.randomUUID().toString();
    private MockPaymentGateway gateway;

    @BeforeEach
    void setUp() {
        gateway = new MockPaymentGateway(properties("accept"));
    }

    private PaymentProperties properties(String refundMode) {
        return new PaymentProperties(PaymentProperties.Provider.MOCK,
                new PaymentProperties.Vnpay("", secret, "https://pay.example.test/vpcpay.html",
                        "https://api.example.test/transaction", "http://localhost:5173/thanh-toan/ket-qua", "127.0.0.1",
                        "other"),
                new PaymentProperties.Mock(MOCK_URL, refundMode, "unknown"),
                new PaymentProperties.Link(Duration.ofSeconds(2)));
    }

    private static PaymentUrlRequest request(String txnRef, long amount) {
        return new PaymentUrlRequest(txnRef, amount, "DH2612090001", "203.0.113.9", CREATED, EXPIRES);
    }

    private static RefundCommand refundCommand(String requestId) {
        return new RefundCommand(requestId, "DH2612090001T1A2B3C4D", 105000, "14000001", CREATED, "DH2612090001");
    }

    /** Tách liên kết thành tham số đã giải mã. */
    private static Map<String, String> queryOf(String url) {
        String query = url.substring(url.indexOf('?') + 1);
        Map<String, String> params = new LinkedHashMap<>();
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            params.put(URLDecoder.decode(pair.substring(0, eq), StandardCharsets.US_ASCII),
                    URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.US_ASCII));
        }
        return params;
    }

    // ------------------------------------------------------------------ createPaymentUrl

    @Test
    void theUrlStartsWithTheMockBaseAddressNotTheVnpayOne() {
        String url = gateway.createPaymentUrl(request("DH2612090001T1A2B3C4D", 105000)).url();

        assertThat(url).startsWith(MOCK_URL + "?");
        assertThat(url).doesNotContain("pay.example.test");
    }

    @Test
    void theParametersAreTheSameAsForVnpay() {
        Map<String, String> params = queryOf(gateway.createPaymentUrl(request("DH2612090001T1A2B3C4D", 105000)).url());

        assertThat(params).containsEntry("vnp_Version", "2.1.0").containsEntry("vnp_Command", "pay")
                .containsEntry("vnp_TmnCode", MockPaymentGateway.MOCK_TMN_CODE)
                .containsEntry("vnp_Amount", "10500000").containsEntry("vnp_CurrCode", "VND")
                .containsEntry("vnp_IpAddr", "203.0.113.9").containsEntry("vnp_Locale", "vn")
                .containsEntry("vnp_OrderInfo", "Thanh toan don hang DH2612090001")
                .containsEntry("vnp_OrderType", "other")
                .containsEntry("vnp_ReturnUrl", "http://localhost:5173/thanh-toan/ket-qua")
                .containsEntry("vnp_TxnRef", "DH2612090001T1A2B3C4D")
                // GMT+7: 08:03:11Z là 15:03:11
                .containsEntry("vnp_CreateDate", "20261209150311").containsEntry("vnp_ExpireDate", "20261209151311")
                .containsKey("vnp_SecureHash");
        assertThat(params).doesNotContainKey("vnp_BankCode");
        assertThat(params.get("vnp_OrderInfo")).matches("[A-Za-z0-9 ]+");
    }

    @Test
    void theAmountIsMultipliedByOneHundred() {
        for (long amount : new long[] {1, 5000, 105000, 99_999_999}) {
            Map<String, String> params = queryOf(gateway.createPaymentUrl(request("TXN" + amount, amount)).url());
            assertThat(params.get("vnp_Amount")).isEqualTo(Long.toString(amount * 100));
        }
    }

    @Test
    void theSignatureIsTheOneOfVnpaySignerOverTheOtherParameters() {
        String url = gateway.createPaymentUrl(request("DH2612090001T1A2B3C4D", 105000)).url();
        Map<String, String> params = queryOf(url);

        assertThat(VnpaySigner.verify(params, secret)).isTrue();
        assertThat(VnpaySigner.verify(params, secret + "x")).isFalse();
        // vnp_SecureHash đứng cuối chuỗi truy vấn và khớp bản ký lại
        String hash = params.remove("vnp_SecureHash");
        assertThat(url).endsWith("&vnp_SecureHash=" + hash);
        assertThat(VnpaySigner.sign(params, secret)).isEqualTo(hash);
    }

    @Test
    void theUrlNeverContainsTheKey() {
        assertThat(gateway.createPaymentUrl(request("DH2612090001T1A2B3C4D", 105000)).url()).doesNotContain(secret);
    }

    // ------------------------------------------------------------------ refund

    @Test
    void acceptModeAcceptsEveryRefundAndCountsTheCalls() {
        RefundOutcome first = gateway.refund(refundCommand("req-1"));
        RefundOutcome second = gateway.refund(refundCommand("req-2"));

        assertThat(first.success()).isTrue();
        assertThat(first.responseCode()).isEqualTo("00");
        assertThat(first.transactionNo()).isNotBlank();
        assertThat(second.success()).isTrue();
        assertThat(gateway.refundCalls()).isEqualTo(2);
    }

    @Test
    void failModeFailsEveryRefundWithAResponseCode() {
        MockPaymentGateway failing = new MockPaymentGateway(properties("fail"));

        RefundOutcome outcome = failing.refund(refundCommand("req-1"));

        assertThat(outcome.success()).isFalse();
        assertThat(outcome.responseCode()).isNotEqualTo("00").isNotBlank();
        assertThat(failing.refundCalls()).isEqualTo(1);
    }

    @Test
    void theReceivedRequestIdsAreKeptInOrderIncludingRepeats() {
        gateway.refund(refundCommand("req-1"));
        gateway.refund(refundCommand("req-1"));
        gateway.refund(refundCommand("req-2"));

        assertThat(gateway.receivedRequestIds()).containsExactly("req-1", "req-1", "req-2");
    }

    @Test
    void failNextRefundsFailsOnlyTheNextCallsThenFollowsTheMode() {
        gateway.failNextRefunds(2);

        assertThat(gateway.refund(refundCommand("a")).success()).isFalse();
        assertThat(gateway.refund(refundCommand("a")).success()).isFalse();
        assertThat(gateway.refund(refundCommand("a")).success()).isTrue();
        assertThat(gateway.refundCalls()).isEqualTo(3);
    }

    @Test
    void throwOnNextRefundsRaisesAGatewayExceptionButStillCountsTheCall() {
        gateway.throwOnNextRefunds(1);

        assertThatThrownBy(() -> gateway.refund(refundCommand("a"))).isInstanceOf(PaymentGatewayException.class)
                .hasMessageNotContaining(secret);
        assertThat(gateway.refund(refundCommand("a")).success()).isTrue();
        assertThat(gateway.refundCalls()).isEqualTo(2);
        assertThat(gateway.receivedRequestIds()).containsExactly("a", "a");
    }

    @Test
    void resetClearsTheCountersAndTheHooks() {
        gateway.failNextRefunds(5);
        gateway.refund(refundCommand("a"));
        String url = gateway.createPaymentUrl(request("TXN1", 5000)).url();
        gateway.markPaid(queryOf(url).get("vnp_TxnRef"));

        gateway.reset();

        assertThat(gateway.refundCalls()).isZero();
        assertThat(gateway.receivedRequestIds()).isEmpty();
        assertThat(gateway.refund(refundCommand("b")).success()).isTrue();
        assertThat(gateway.queryTransaction(lookup("TXN1")).status())
                .isEqualTo(TransactionStatusResult.Status.UNKNOWN);
    }

    // ------------------------------------------------------------------ queryTransaction

    private static TransactionLookup lookup(String txnRef) {
        return new TransactionLookup(txnRef, null, CREATED, "DH2612090001");
    }

    @Test
    void aTransactionThatWasNeverCreatedIsUnknownInTheDefaultMode() {
        TransactionStatusResult result = gateway.queryTransaction(lookup("NEVER"));

        assertThat(result.status()).isEqualTo(TransactionStatusResult.Status.UNKNOWN);
    }

    @Test
    void aCreatedLinkIsUnknownUntilTheTestMarksItPaid() {
        gateway.createPaymentUrl(request("TXN-A", 5000));
        assertThat(gateway.queryTransaction(lookup("TXN-A")).status())
                .isEqualTo(TransactionStatusResult.Status.UNKNOWN);

        gateway.markPaid("TXN-A");

        TransactionStatusResult paid = gateway.queryTransaction(lookup("TXN-A"));
        assertThat(paid.status()).isEqualTo(TransactionStatusResult.Status.PAID);
        assertThat(paid.responseCode()).isEqualTo("00");
        assertThat(paid.transactionStatus()).isEqualTo("00");
        assertThat(paid.amount()).isEqualTo(5000L);
        assertThat(gateway.queryTransaction(lookup("TXN-B")).status())
                .isEqualTo(TransactionStatusResult.Status.UNKNOWN);
    }

    @Test
    void markingAnUnknownTransactionPaidIsRefused() {
        assertThatThrownBy(() -> gateway.markPaid("UNKNOWN")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theGatewayIsSafeToCallFromSeveralThreads() throws Exception {
        List<Thread> threads = new java.util.ArrayList<>();
        for (int i = 0; i < 8; i++) {
            Thread thread = new Thread(() -> {
                for (int n = 0; n < 50; n++) {
                    gateway.refund(refundCommand("t"));
                }
            });
            threads.add(thread);
            thread.start();
        }
        for (Thread thread : threads) {
            thread.join();
        }

        assertThat(gateway.refundCalls()).isEqualTo(400);
        assertThat(gateway.receivedRequestIds()).hasSize(400);
    }
}
