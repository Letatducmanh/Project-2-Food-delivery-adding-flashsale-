package vn.giaodoan.payment.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import vn.giaodoan.payment.config.PaymentProperties;
import vn.giaodoan.payment.gateway.PaymentGateway;
import vn.giaodoan.payment.gateway.VnpaySigner;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.VnpayFixtures;
import vn.giaodoan.payment.support.VnpayIntegrationTest;
import vn.giaodoan.payment.web.ApiException;
import vn.giaodoan.payment.web.ErrorCode;

/**
 * {@link PaymentLinkService#createLink} (research.md D149; contracts/payment-api.md mục 2; FR-120–FR-125, FR-303):
 * {@code PREPARING} khi chưa có bản ghi (không ghi gì, giống nhau mọi mã đơn), kiểm chủ, COD, trạng thái, hạn (KHÔNG cộng ân
 * hạn {@code G}), khóa cấu hình, rồi chèn giao dịch và dựng liên kết đã ký.
 */
class PaymentLinkServiceTest extends VnpayIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-09T08:00:00.789Z");
    private static final Instant DEADLINE = Instant.parse("2026-12-09T08:10:00Z");
    private static final long CUSTOMER = OrderEvents.CUSTOMER_ID;
    private static final DateTimeFormatter VNP_DATE = DateTimeFormatter.ofPattern("yyyyMMddHHmmss")
            .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    @Autowired
    PaymentLinkService service;

    @Autowired
    PaymentRepository payments;

    @Autowired
    PaymentTransactionStore transactions;

    @Autowired
    PaymentGateway gateway;


    private VnpayFixtures fixtures;
    private long orderId;

    @BeforeEach
    void setUp() {
        fixtures = new VnpayFixtures(jdbc);
        orderId = OrderEvents.newOrderId();
        clock.setInstant(NOW);
    }

    private static void assertApiError(Throwable error, HttpStatus status, ErrorCode code) {
        assertThat(error).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.status()).isEqualTo(status);
            assertThat(e.code()).isEqualTo(code);
        });
    }

    private static Map<String, String> queryOf(String url) {
        Map<String, String> params = new LinkedHashMap<>();
        for (String pair : URI.create(url).getRawQuery().split("&")) {
            int eq = pair.indexOf('=');
            params.put(URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8),
                    URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8));
        }
        return params;
    }

    private List<Map<String, Object>> transactionRows() {
        return jdbc.queryForList("SELECT * FROM payment_transactions ORDER BY id");
    }

    // ---- chưa có bản ghi: PREPARING ----

    @Test
    void withNoPaymentRecordTheAnswerIsPreparingAndNothingIsWritten() {
        PaymentLinkResponse response = service.createLink(CUSTOMER, orderId, "127.0.0.1");

        assertThat(response.paymentStatus()).isEqualTo("PREPARING");
        assertThat(response.orderId()).isEqualTo(orderId);
        assertThat(response.retryAfterSeconds()).isEqualTo(2);
        assertThat(response.paymentUrl()).isNull();
        assertThat(response.amount()).isNull();
        assertThat(response.created()).isFalse();
        assertThat(fixtures.count("payments")).isZero();
        assertThat(fixtures.count("payment_transactions")).isZero();
        assertThat(fixtures.count("outbox_events")).isZero();
    }

    @Test
    void thePreparingAnswerIsTheSameForAnyUnknownOrderCode() {
        long other = OrderEvents.newOrderId();
        PaymentLinkResponse first = service.createLink(CUSTOMER, orderId, "127.0.0.1");
        PaymentLinkResponse second = service.createLink(CUSTOMER + 1, other, "10.1.1.1");

        assertThat(second.paymentStatus()).isEqualTo(first.paymentStatus());
        assertThat(second.retryAfterSeconds()).isEqualTo(first.retryAfterSeconds());
        assertThat(second.orderId()).isEqualTo(other);
    }

    // ---- các lỗi ----

    @Test
    void aPaymentOfAnotherCustomerIsNotFound() {
        fixtures.payment(orderId, "PENDING", DEADLINE);

        assertThatThrownBy(() -> service.createLink(CUSTOMER + 1, orderId, "127.0.0.1"))
                .satisfies(e -> assertApiError(e, HttpStatus.NOT_FOUND, ErrorCode.PAYMENT_NOT_FOUND));
        assertThat(fixtures.count("payment_transactions")).isZero();
    }

    @Test
    void aCodPaymentIsNotOnline() {
        fixtures.payment(orderId, CUSTOMER, "COD", "PENDING", null);

        assertThatThrownBy(() -> service.createLink(CUSTOMER, orderId, "127.0.0.1"))
                .satisfies(e -> assertApiError(e, HttpStatus.CONFLICT, ErrorCode.PAYMENT_NOT_ONLINE));
        assertThat(fixtures.count("payment_transactions")).isZero();
    }

    @ParameterizedTest(name = "thanh toán {0} → 409 PAYMENT_NOT_PENDING")
    @ValueSource(strings = {"PAID", "FAILED", "CANCELLED", "REFUNDED"})
    void aPaymentThatIsNotPendingCannotGetALink(String status) {
        fixtures.payment(orderId, status, DEADLINE);

        assertThatThrownBy(() -> service.createLink(CUSTOMER, orderId, "127.0.0.1")).satisfies(e -> {
            assertApiError(e, HttpStatus.CONFLICT, ErrorCode.PAYMENT_NOT_PENDING);
            assertThat(((ApiException) e).details()).containsEntry("currentStatus", status);
        });
        assertThat(fixtures.count("payment_transactions")).isZero();
    }

    @Test
    void theLinkExpiresExactlyAtThePaymentDeadlineWithoutAnyGrace() {
        fixtures.payment(orderId, "PENDING", DEADLINE);

        clock.setInstant(DEADLINE.minusMillis(1));
        assertThat(service.createLink(CUSTOMER, orderId, "127.0.0.1").paymentStatus()).isEqualTo("PENDING");

        clock.setInstant(DEADLINE);
        assertThatThrownBy(() -> service.createLink(CUSTOMER, orderId, "127.0.0.1")).satisfies(e -> {
            assertApiError(e, HttpStatus.CONFLICT, ErrorCode.PAYMENT_EXPIRED);
            assertThat(((ApiException) e).details()).containsEntry("paymentDeadline", DEADLINE.toString());
        });

        clock.setInstant(DEADLINE.plusSeconds(1));
        assertThatThrownBy(() -> service.createLink(CUSTOMER, orderId, "127.0.0.1"))
                .satisfies(e -> assertApiError(e, HttpStatus.CONFLICT, ErrorCode.PAYMENT_EXPIRED));
        assertThat(fixtures.count("payment_transactions")).isEqualTo(1);
    }

    @Test
    void aPendingRecordWithoutADeadlineIsExpired() {
        fixtures.payment(orderId, "PENDING", null);

        assertThatThrownBy(() -> service.createLink(CUSTOMER, orderId, "127.0.0.1"))
                .satisfies(e -> assertApiError(e, HttpStatus.CONFLICT, ErrorCode.PAYMENT_EXPIRED));
        assertThat(fixtures.count("payment_transactions")).isZero();
    }

    @Test
    void withoutTheHashSecretTheAnswerIs503AndNothingIsWritten() {
        fixtures.payment(orderId, "PENDING", DEADLINE);
        PaymentProperties noSecret = new PaymentProperties(PaymentProperties.Provider.MOCK,
                new PaymentProperties.Vnpay("TMN", "", "https://pay.invalid", "https://api.invalid",
                        "https://return.invalid", "127.0.0.1", "other"),
                new PaymentProperties.Mock("https://mock.invalid/pay", "accept", "unknown"),
                new PaymentProperties.Link(Duration.ofSeconds(2)));
        PaymentLinkService unconfigured = new PaymentLinkService(payments, transactions, gateway, noSecret,
                clock);

        assertThatThrownBy(() -> unconfigured.createLink(CUSTOMER, orderId, "127.0.0.1"))
                .satisfies(e -> assertApiError(e, HttpStatus.SERVICE_UNAVAILABLE, ErrorCode.PAYMENT_NOT_CONFIGURED));
        assertThat(fixtures.count("payment_transactions")).isZero();
    }

    // ---- thành công ----

    @Test
    void aLinkIsASignedUrlAndAPendingTransactionIsInserted() {
        long paymentId = fixtures.payment(orderId, "PENDING", DEADLINE);

        PaymentLinkResponse response = service.createLink(CUSTOMER, orderId, "203.0.113.7");

        assertThat(response.created()).isTrue();
        assertThat(response.paymentStatus()).isEqualTo("PENDING");
        assertThat(response.orderId()).isEqualTo(orderId);
        assertThat(response.amount()).isEqualTo(VnpayFixtures.AMOUNT);
        assertThat(response.expiresAt()).isEqualTo(DEADLINE);
        assertThat(response.retryAfterSeconds()).isNull();

        List<Map<String, Object>> rows = transactionRows();
        assertThat(rows).hasSize(1);
        Map<String, Object> row = rows.get(0);
        assertThat(((Number) row.get("payment_id")).longValue()).isEqualTo(paymentId);
        assertThat(row.get("status")).isEqualTo("PENDING");
        assertThat(((Number) row.get("amount")).longValue()).isEqualTo(VnpayFixtures.AMOUNT);
        assertThat(row.get("client_ip")).isEqualTo("203.0.113.7");
        assertThat(((Timestamp) row.get("expires_at")).toInstant()).isEqualTo(DEADLINE);
        assertThat(((Timestamp) row.get("created_at")).toInstant()).isEqualTo(Instant.parse("2026-12-09T08:00:00Z"));
        assertThat(row.get("vnp_transaction_no")).isNull();

        String url = response.paymentUrl();
        assertThat(url).startsWith("https://mock.vnpay.invalid/paymentv2/vpcpay.html?");
        Map<String, String> params = queryOf(url);
        assertThat(params).containsEntry("vnp_Amount", Long.toString(VnpayFixtures.AMOUNT * 100))
                .containsEntry("vnp_ExpireDate", VNP_DATE.format(DEADLINE))
                .containsEntry("vnp_CreateDate", "20261209150000")
                .containsEntry("vnp_TxnRef", (String) row.get("txn_ref")).containsEntry("vnp_IpAddr", "203.0.113.7")
                .containsEntry("vnp_OrderInfo", "Thanh toan don hang " + OrderEvents.orderCode(orderId))
                .containsEntry("vnp_CurrCode", "VND").containsEntry("vnp_Command", "pay")
                .containsEntry("vnp_Version", "2.1.0");
        assertThat(VnpaySigner.verify(params, HASH_SECRET)).as("chữ ký hợp lệ").isTrue();
    }

    @Test
    void askingAgainMakesANewTransactionWithANewTxnRefAndKeepsTheOldOne() {
        fixtures.payment(orderId, "PENDING", DEADLINE);

        PaymentLinkResponse first = service.createLink(CUSTOMER, orderId, "127.0.0.1");
        PaymentLinkResponse second = service.createLink(CUSTOMER, orderId, "127.0.0.1");

        List<Map<String, Object>> rows = transactionRows();
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).get("txn_ref")).isNotEqualTo(rows.get(1).get("txn_ref"));
        assertThat(rows).allSatisfy(r -> assertThat(r.get("status")).isEqualTo("PENDING"));
        assertThat(first.paymentUrl()).isNotEqualTo(second.paymentUrl());
        assertThat(queryOf(first.paymentUrl()).get("vnp_TxnRef")).isEqualTo(rows.get(0).get("txn_ref"));
        assertThat(queryOf(second.paymentUrl()).get("vnp_TxnRef")).isEqualTo(rows.get(1).get("txn_ref"));
    }

    @Test
    void theTxnRefHasTheAgreedShape() {
        fixtures.payment(orderId, "PENDING", DEADLINE);

        service.createLink(CUSTOMER, orderId, "127.0.0.1");

        String txnRef = (String) transactionRows().get(0).get("txn_ref");
        assertThat(txnRef).matches(OrderEvents.orderCode(orderId) + "T[0-9A-F]{8}");
    }

    @Test
    void theResponseHasNoTxnRefFieldAndItsToStringHidesTheUrl() {
        fixtures.payment(orderId, "PENDING", DEADLINE);

        PaymentLinkResponse response = service.createLink(CUSTOMER, orderId, "127.0.0.1");

        assertThat(PaymentLinkResponse.class.getRecordComponents()).extracting(c -> c.getName())
                .doesNotContain("txnRef");
        assertThat(response.toString()).doesNotContain("vnp_").doesNotContain("vpcpay");
    }

    @Test
    void theLinkNeverChangesThePaymentRecord() {
        long paymentId = fixtures.payment(orderId, "PENDING", DEADLINE);

        service.createLink(CUSTOMER, orderId, "127.0.0.1");

        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo("PENDING");
        assertThat(fixtures.paymentVersion(paymentId)).isZero();
        assertThat(fixtures.count("outbox_events")).isZero();
    }
}
