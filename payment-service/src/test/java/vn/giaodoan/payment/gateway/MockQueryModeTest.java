package vn.giaodoan.payment.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import vn.giaodoan.payment.config.PaymentProperties;
import vn.giaodoan.payment.gateway.TransactionStatusResult.Status;

/**
 * Chế độ truy vấn của cổng giả lập ({@code app.payment.mock.query-mode}, biến môi trường {@code PAYMENT_MOCK_QUERY_MODE}):
 * {@code success}, {@code failed}, {@code notfound}, {@code unknown} (mặc định). Đối soát giao dịch treo dùng kết quả này.
 */
class MockQueryModeTest {

    private static final Instant CREATED = Instant.parse("2026-12-09T08:00:00Z");
    private static final long AMOUNT = 105_000;

    private static MockPaymentGateway gateway(String queryMode) {
        PaymentProperties properties = new PaymentProperties(PaymentProperties.Provider.MOCK,
                new PaymentProperties.Vnpay("", UUID.randomUUID().toString(), "https://pay.example.test/vpcpay.html",
                        "https://api.example.test/transaction", "http://localhost:5173/thanh-toan/ket-qua", "127.0.0.1",
                        "other"),
                new PaymentProperties.Mock("https://mock.vnpay.invalid/paymentv2/vpcpay.html", "accept", queryMode),
                new PaymentProperties.Link(Duration.ofSeconds(2)));
        return new MockPaymentGateway(properties);
    }

    private static TransactionLookup lookup() {
        return new TransactionLookup("DH2612090001T1A2B3C4D", null, CREATED, "DH2612090001", AMOUNT);
    }

    @Test
    void theDefaultModeIsUnknown() {
        TransactionStatusResult result = gateway("unknown").queryTransaction(lookup());

        assertThat(result.status()).isEqualTo(Status.UNKNOWN);
        assertThat(result.amount()).isNull();
    }

    @Test
    void successReportsAPaidTransactionWithTheAmountOfTheLookup() {
        TransactionStatusResult result = gateway("success").queryTransaction(lookup());

        assertThat(result.status()).isEqualTo(Status.PAID);
        assertThat(result.responseCode()).isEqualTo("00");
        assertThat(result.transactionStatus()).isEqualTo("00");
        assertThat(result.amount()).isEqualTo(AMOUNT);
        assertThat(result.transactionNo()).isNotBlank();
        assertThat(result.payDate()).isNotNull();
    }

    @Test
    void failedReportsAClearFailure() {
        TransactionStatusResult result = gateway("failed").queryTransaction(lookup());

        assertThat(result.status()).isEqualTo(Status.FAILED);
        assertThat(result.responseCode()).isEqualTo("00");
        assertThat(result.transactionStatus()).isEqualTo("02");
    }

    @Test
    void notfoundReportsThatTheGatewayDoesNotKnowTheTransaction() {
        TransactionStatusResult result = gateway("notfound").queryTransaction(lookup());

        assertThat(result.status()).isEqualTo(Status.NOT_FOUND);
        assertThat(result.responseCode()).isEqualTo("91");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "SUCCESS", "paid", "pending", "maybe"})
    void anyOtherModeStopsTheGatewayFromStarting(String mode) {
        assertThatThrownBy(() -> gateway(mode)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("app.payment.mock.query-mode");
    }

    @Test
    void theTestHookMarkPaidStillWinsOverTheMode() {
        MockPaymentGateway gateway = gateway("unknown");
        gateway.createPaymentUrl(new PaymentUrlRequest("TXN-A", AMOUNT, "DH2612090001", "203.0.113.9", CREATED,
                CREATED.plusSeconds(600)));
        assertThat(gateway.queryTransaction(new TransactionLookup("TXN-A", null, CREATED, "DH2612090001", AMOUNT))
                .status()).isEqualTo(Status.UNKNOWN);

        gateway.markPaid("TXN-A");

        assertThat(gateway.queryTransaction(new TransactionLookup("TXN-A", null, CREATED, "DH2612090001", AMOUNT))
                .status()).isEqualTo(Status.PAID);
    }
}
