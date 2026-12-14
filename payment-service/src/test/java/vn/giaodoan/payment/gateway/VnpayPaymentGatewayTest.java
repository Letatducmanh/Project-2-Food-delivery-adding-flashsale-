package vn.giaodoan.payment.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import vn.giaodoan.payment.support.FakeVnpayApiServer;
import vn.giaodoan.payment.support.VnpayIntegrationTest;

/**
 * {@link VnpayPaymentGateway} qua OpenFeign tới {@link FakeVnpayApiServer} (research.md D145, D147, D159): chuỗi ký gửi đi,
 * kiểm chữ ký phản hồi, mã {@code 00} và mã khác, hết thời gian, không thử lại, không ghi log bí mật.
 *
 * <p>Ba kỳ vọng <b>giả định chưa xác nhận bởi T126</b> (kiểm tay trên sandbox, D145): U1 (số tiền hoàn nhân 100), U2
 * (HMAC-SHA512, cùng khóa, chuỗi nối {@code |} không mã hóa URL) và U5 (dùng lại {@code vnp_RequestId}). Tên ca bắt đầu
 * bằng {@code assumptionU1}, {@code assumptionU2}, {@code assumptionU5}; nếu sandbox khác thì sửa kỳ vọng trước, rồi mới sửa
 * mã.
 */
class VnpayPaymentGatewayTest extends VnpayIntegrationTest {

    private static final FakeVnpayApiServer FAKE = new FakeVnpayApiServer(HASH_SECRET);
    private static final Instant NOW = Instant.parse("2026-12-09T09:00:00Z");
    private static final Instant PAID_AT = Instant.parse("2026-12-09T08:03:11Z");
    private static final String PAY_URL = "https://pay.example.test/paymentv2/vpcpay.html";
    private static final String REQUEST_ID = "0123456789abcdef0123456789abcdef";

    @DynamicPropertySource
    static void vnpay(DynamicPropertyRegistry registry) {
        registry.add("app.payment.provider", () -> "vnpay");
        registry.add("app.payment.vnpay.api-url", FAKE::apiUrl);
        registry.add("app.payment.vnpay.pay-url", () -> PAY_URL);
        registry.add("app.payment.refund.read-timeout", () -> "1s");
        registry.add("app.payment.refund.connect-timeout", () -> "1s");
    }

    @Autowired
    PaymentGateway gateway;

    private Logger rootLogger;
    private Level rootLevel;
    private ListAppender<ILoggingEvent> logs;

    @BeforeEach
    void resetFake() {
        FAKE.reset();
        clock.setInstant(NOW);
        rootLogger = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        rootLevel = rootLogger.getLevel();
        rootLogger.setLevel(Level.DEBUG);
        logs = new ListAppender<>();
        logs.start();
        rootLogger.addAppender(logs);
    }

    @AfterEach
    void restoreLogging() {
        rootLogger.detachAppender(logs);
        rootLogger.setLevel(rootLevel);
        FAKE.reset();
    }

    private static RefundCommand refundCommand(String requestId) {
        return new RefundCommand(requestId, "DH2612090001T1A2B3C4D", 105000, "14000001", PAID_AT, "DH2612090001");
    }

    private static TransactionLookup lookup() {
        return new TransactionLookup("DH2612090001T1A2B3C4D", "14000001", PAID_AT, "DH2612090001");
    }

    // ------------------------------------------------------------------ hoàn tiền: yêu cầu gửi đi

    @Test
    void theGatewayIsTheVnpayImplementation() {
        assertThat(gateway).isInstanceOf(VnpayPaymentGateway.class);
    }

    @Test
    void refundPostsJsonWithTheFieldsOfTheCommandToTheApiUrl() {
        gateway.refund(refundCommand(REQUEST_ID));

        FakeVnpayApiServer.Received request = FAKE.lastReceived();
        assertThat(FAKE.requestCount()).isEqualTo(1);
        assertThat(request.path()).isEqualTo("/transaction/api");
        assertThat(request.contentType()).startsWith("application/json");
        Map<String, String> fields = request.fields();
        assertThat(fields).containsEntry("vnp_RequestId", REQUEST_ID).containsEntry("vnp_Version", "2.1.0")
                .containsEntry("vnp_Command", "refund").containsEntry("vnp_TmnCode", TMN_CODE)
                .containsEntry("vnp_TransactionType", "02").containsEntry("vnp_TxnRef", "DH2612090001T1A2B3C4D")
                .containsEntry("vnp_TransactionNo", "14000001")
                // GMT+7: 08:03:11Z là 15:03:11; đồng hồ giả 09:00:00Z là 16:00:00
                .containsEntry("vnp_TransactionDate", "20261209150311").containsEntry("vnp_CreateDate", "20261209160000")
                .containsEntry("vnp_IpAddr", "127.0.0.1")
                .containsEntry("vnp_OrderInfo", "Hoan tien don hang DH2612090001").containsKey("vnp_SecureHash");
        assertThat(fields.get("vnp_CreateBy")).isNotBlank();
        assertThat(fields.values()).noneMatch(value -> value.contains(HASH_SECRET));
    }

    @Test
    void assumptionU1TheRefundAmountIsMultipliedByOneHundred() {
        // GIẢ ĐỊNH chưa xác nhận bởi T126: phần hoàn tiền của tài liệu không nêu nhân 100 (D145 U1)
        gateway.refund(refundCommand(REQUEST_ID));

        assertThat(FAKE.lastReceived().fields()).containsEntry("vnp_Amount", "10500000");
    }

    @Test
    void assumptionU2TheRequestSignatureIsHmacSha512OfThePipeStringWithoutUrlEncoding() {
        // GIẢ ĐỊNH chưa xác nhận bởi T126: tài liệu không nêu thuật toán của hashWithSecureType (D145 U2)
        gateway.refund(refundCommand(REQUEST_ID));
        gateway.queryTransaction(lookup());

        assertThat(FAKE.received()).hasSize(2).allSatisfy(request -> {
            assertThat(request.signatureValid()).as("chữ ký yêu cầu %s", request.fields().get("vnp_Command")).isTrue();
            assertThat(request.fields().get("vnp_SecureHash")).matches("[0-9a-f]{128}");
        });
    }

    @Test
    void assumptionU5TheSameRequestIdIsSentOnEveryAttempt() {
        // GIẢ ĐỊNH chưa xác nhận bởi T126: vnp_RequestId "không lặp trong ngày" trái với việc dùng lại mã đã lưu (D145 U5)
        gateway.refund(refundCommand(REQUEST_ID));
        gateway.refund(refundCommand(REQUEST_ID));

        assertThat(FAKE.requestIds()).containsExactly(REQUEST_ID, REQUEST_ID);
    }

    // ------------------------------------------------------------------ hoàn tiền: phản hồi

    @Test
    void responseCodeZeroZeroIsASuccessWithTheRefundTransactionNumber() {
        RefundOutcome outcome = gateway.refund(refundCommand(REQUEST_ID));

        assertThat(outcome.success()).isTrue();
        assertThat(outcome.responseCode()).isEqualTo("00");
        assertThat(outcome.transactionNo()).isEqualTo("14000002");
    }

    @Test
    void anyOtherResponseCodeIsOneFailedAttemptCarryingTheCode() {
        for (String code : new String[] {"02", "03", "91", "94", "95", "97", "99", "13", "93", "98"}) {
            FAKE.responseCode(code);

            RefundOutcome outcome = gateway.refund(refundCommand(REQUEST_ID));

            assertThat(outcome.success()).as("mã %s", code).isFalse();
            assertThat(outcome.responseCode()).isEqualTo(code);
            assertThat(outcome.detail()).contains(code).doesNotContain(HASH_SECRET);
        }
    }

    @Test
    void aResponseWithAWrongSignatureIsAnErrorNotAResult() {
        FAKE.badSignature(true);

        assertThatThrownBy(() -> gateway.refund(refundCommand(REQUEST_ID))).isInstanceOf(PaymentGatewayException.class)
                .hasMessageNotContaining(HASH_SECRET).hasMessageNotContaining(TMN_CODE);
    }

    @Test
    void aResponseWithoutASignatureIsAnError() {
        FAKE.omitSignature(true);

        assertThatThrownBy(() -> gateway.refund(refundCommand(REQUEST_ID))).isInstanceOf(PaymentGatewayException.class);
    }

    @Test
    void aWrongSignatureOnASuccessCodeIsStillNotASuccess() {
        FAKE.badSignature(true);
        FAKE.responseCode("00");

        assertThatThrownBy(() -> gateway.refund(refundCommand(REQUEST_ID))).isInstanceOf(PaymentGatewayException.class);
    }

    // ------------------------------------------------------------------ phản hồi lỗi không có chữ ký

    /** Sandbox đã trả {@code {"vnp_ResponseCode":"99","vnp_Message":...}} không có {@code vnp_SecureHash}: giữ mã gốc. */
    @Test
    void anUnsignedResponseWithAFailureCodeIsAnErrorCarryingThatCodeOnly() {
        FAKE.omitSignature(true);
        FAKE.responseCode("99");

        assertThatThrownBy(() -> gateway.refund(refundCommand(REQUEST_ID)))
                .isInstanceOfSatisfying(PaymentGatewayException.class,
                        error -> assertThat(error.responseCode()).isEqualTo("99"))
                // chỉ mã, không chép vnp_Message thô của phản hồi ("Failure")
                .hasMessage("Cổng thanh toán trả lỗi, vnp_ResponseCode=99");
        assertThatThrownBy(() -> gateway.queryTransaction(lookup())).isInstanceOfSatisfying(
                PaymentGatewayException.class, error -> assertThat(error.responseCode()).isEqualTo("99"));
    }

    @Test
    void anUnsignedResponseWithCodeZeroZeroIsNeverASuccess() {
        FAKE.omitSignature(true);
        FAKE.responseCode("00");

        assertThatThrownBy(() -> gateway.refund(refundCommand(REQUEST_ID)))
                .isInstanceOfSatisfying(PaymentGatewayException.class,
                        error -> assertThat(error.responseCode()).isNull())
                .hasMessageContaining("sai chữ ký");
    }

    @Test
    void anUnsignedResponseWithACodeThatIsNotTwoDigitsDoesNotCopyIt() {
        FAKE.omitSignature(true);
        FAKE.responseCode("<script>alert(1)</script>");

        assertThatThrownBy(() -> gateway.refund(refundCommand(REQUEST_ID)))
                .isInstanceOfSatisfying(PaymentGatewayException.class,
                        error -> assertThat(error.responseCode()).isNull())
                .hasMessageContaining("sai chữ ký").hasMessageNotContaining("script");
    }

    @Test
    void aPresentButWrongSignatureWithAFailureCodeIsStillASignatureError() {
        FAKE.badSignature(true);
        FAKE.responseCode("99");

        assertThatThrownBy(() -> gateway.refund(refundCommand(REQUEST_ID)))
                .isInstanceOfSatisfying(PaymentGatewayException.class,
                        error -> assertThat(error.responseCode()).isNull())
                .hasMessage("Phản hồi của cổng thanh toán sai chữ ký");
    }

    // ------------------------------------------------------------------ lỗi hạ tầng và không thử lại

    @Test
    void aTimeoutIsAnErrorAndFeignDoesNotRetry() {
        FAKE.delayMillis(2500);

        assertThatThrownBy(() -> gateway.refund(refundCommand(REQUEST_ID))).isInstanceOf(PaymentGatewayException.class)
                .hasMessageNotContaining(FAKE.baseUrl()).hasMessageNotContaining(HASH_SECRET);

        assertThat(FAKE.requestCount()).isEqualTo(1);
    }

    @Test
    void aServerErrorIsAnErrorAndFeignDoesNotRetry() {
        FAKE.httpStatus(500);

        assertThatThrownBy(() -> gateway.refund(refundCommand(REQUEST_ID))).isInstanceOf(PaymentGatewayException.class)
                .hasMessageContaining("500").hasMessageNotContaining(HASH_SECRET);

        assertThat(FAKE.requestCount()).isEqualTo(1);
    }

    @Test
    void aStoppedServerIsAnError() {
        FAKE.stop();

        assertThatThrownBy(() -> gateway.refund(refundCommand(REQUEST_ID))).isInstanceOf(PaymentGatewayException.class)
                .hasMessageNotContaining(HASH_SECRET);
        assertThatThrownBy(() -> gateway.queryTransaction(lookup())).isInstanceOf(PaymentGatewayException.class);
    }

    @Test
    void nothingSecretIsWrittenToTheLogAtDebugLevel() {
        gateway.createPaymentUrl(new PaymentUrlRequest("TXN-LOG", 105000, "DH2612090001", "203.0.113.9", PAID_AT, NOW));
        gateway.refund(refundCommand(REQUEST_ID));
        gateway.queryTransaction(lookup());
        FAKE.badSignature(true);
        assertThatThrownBy(() -> gateway.refund(refundCommand(REQUEST_ID))).isInstanceOf(PaymentGatewayException.class);

        // loggerLevel = NONE: Feign không ghi yêu cầu hay phản hồi; không dòng log nào chứa khóa, mã đối tác hay chữ ký
        assertThat(logs.list).extracting(event -> event.getLoggerName() + " | " + event.getFormattedMessage())
                .noneMatch(message -> message.contains(HASH_SECRET) || message.contains(TMN_CODE)
                        || message.contains("vnp_SecureHash") || message.contains(FAKE.apiUrl()));
    }

    // ------------------------------------------------------------------ truy vấn giao dịch

    @Test
    void queryPostsTheSignedPipeStringAndMapsAPaidTransaction() {
        TransactionStatusResult result = gateway.queryTransaction(lookup());

        FakeVnpayApiServer.Received request = FAKE.lastReceived();
        assertThat(request.fields()).containsEntry("vnp_Command", "querydr").containsEntry("vnp_Version", "2.1.0")
                .containsEntry("vnp_TmnCode", TMN_CODE).containsEntry("vnp_TxnRef", "DH2612090001T1A2B3C4D")
                .containsEntry("vnp_TransactionDate", "20261209150311").containsEntry("vnp_CreateDate", "20261209160000")
                .containsEntry("vnp_IpAddr", "127.0.0.1");
        assertThat(request.fields().get("vnp_RequestId")).matches("[0-9a-f]{32}");
        assertThat(result.status()).isEqualTo(TransactionStatusResult.Status.PAID);
        assertThat(result.responseCode()).isEqualTo("00");
        assertThat(result.transactionStatus()).isEqualTo("00");
        assertThat(result.transactionNo()).isEqualTo("14000001");
        assertThat(result.bankCode()).isEqualTo("NCB");
        // vnp_Amount phản hồi là 10500000 (nhân 100): trả về đồng
        assertThat(result.amount()).isEqualTo(105000L);
        assertThat(result.payDate()).isEqualTo(PAID_AT);
    }

    @Test
    void queryMapsThePendingFailedAndNotFoundStates() {
        FAKE.transactionStatus("01");
        assertThat(gateway.queryTransaction(lookup()).status()).isEqualTo(TransactionStatusResult.Status.PENDING);

        for (String status : new String[] {"02", "04", "07", "09"}) {
            FAKE.transactionStatus(status);
            assertThat(gateway.queryTransaction(lookup()).status()).as("trạng thái %s", status)
                    .isEqualTo(TransactionStatusResult.Status.FAILED);
        }

        FAKE.responseCode("91");
        assertThat(gateway.queryTransaction(lookup()).status()).isEqualTo(TransactionStatusResult.Status.NOT_FOUND);
    }

    @Test
    void queryWithAnApiFailureCodeOrABadSignatureIsAnError() {
        FAKE.responseCode("97");
        assertThatThrownBy(() -> gateway.queryTransaction(lookup())).isInstanceOf(PaymentGatewayException.class);

        FAKE.responseCode("00");
        FAKE.badSignature(true);
        assertThatThrownBy(() -> gateway.queryTransaction(lookup())).isInstanceOf(PaymentGatewayException.class);
    }

    @Test
    void everyQueryUsesAFreshRequestId() {
        gateway.queryTransaction(lookup());
        gateway.queryTransaction(lookup());

        assertThat(FAKE.requestIds()).doesNotHaveDuplicates().hasSize(2);
    }

    // ------------------------------------------------------------------ tạo liên kết

    @Test
    void createPaymentUrlStartsWithTheVnpayBaseAddressAndIsSignedWithTheKey() {
        String url = gateway.createPaymentUrl(
                new PaymentUrlRequest("DH2612090001T1A2B3C4D", 105000, "DH2612090001", "203.0.113.9", PAID_AT, NOW)).url();

        assertThat(url).startsWith(PAY_URL + "?").doesNotContain(HASH_SECRET);
        Map<String, String> params = new LinkedHashMap<>();
        for (String pair : url.substring(url.indexOf('?') + 1).split("&")) {
            int eq = pair.indexOf('=');
            params.put(URLDecoder.decode(pair.substring(0, eq), StandardCharsets.US_ASCII),
                    URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.US_ASCII));
        }
        assertThat(params).containsEntry("vnp_TmnCode", TMN_CODE).containsEntry("vnp_Version", "2.1.0")
                .containsEntry("vnp_Command", "pay").containsEntry("vnp_Amount", "10500000")
                .containsEntry("vnp_CreateDate", "20261209150311").containsEntry("vnp_ExpireDate", "20261209160000")
                .containsEntry("vnp_TxnRef", "DH2612090001T1A2B3C4D").containsEntry("vnp_IpAddr", "203.0.113.9")
                .containsEntry("vnp_CurrCode", "VND").containsEntry("vnp_Locale", "vn")
                .containsEntry("vnp_OrderInfo", "Thanh toan don hang DH2612090001").containsEntry("vnp_OrderType", "other")
                .containsEntry("vnp_ReturnUrl", "http://localhost:5173/thanh-toan/ket-qua");
        assertThat(params).doesNotContainKey("vnp_BankCode");
        // chữ ký khớp bản tính độc lập (cùng cách với VnpaySigner: chuỗi truy vấn mã hóa rồi HMAC-SHA512)
        String hash = params.remove("vnp_SecureHash");
        assertThat(hash).isEqualTo(IndependentSignature.queryHmac(HASH_SECRET, params));
        assertThat(url).endsWith("&vnp_SecureHash=" + hash);
        // không có lời gọi mạng nào để dựng liên kết
        assertThat(FAKE.requestCount()).isZero();
    }
}
