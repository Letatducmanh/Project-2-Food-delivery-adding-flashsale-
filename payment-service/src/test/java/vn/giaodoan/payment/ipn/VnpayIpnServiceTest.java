package vn.giaodoan.payment.ipn;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.core.task.TaskExecutor;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.payment.config.PaymentProperties;
import vn.giaodoan.payment.payment.PaymentResultService;
import vn.giaodoan.payment.payment.PaymentTransactionStore;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.VnpayFixtures;
import vn.giaodoan.payment.support.VnpayIntegrationTest;

/**
 * Đường IPN (research.md D150; FR-130–FR-138; SC-002): đủ bảy trường hợp {@code RspCode}/{@code result}, đúng MỘT dòng
 * {@code vnpay_ipn_logs} mỗi lần gọi, điều kiện thành công là AND của hai mã {@code 00} (quyết định 4), đường IPN chỉ gọi
 * {@code PaymentResultService.apply}.
 */
class VnpayIpnServiceTest extends VnpayIntegrationTest {

    private static final Instant RECEIVED_AT = Instant.parse("2026-12-09T08:03:12Z");
    private static final Instant DEADLINE = Instant.parse("2026-12-09T08:10:00Z");

    @TestBean(name = "refundTaskExecutor")
    TaskExecutor refundTaskExecutor;

    static TaskExecutor refundTaskExecutor() {
        return new SyncTaskExecutor();
    }

    @Autowired
    VnpayIpnService service;

    @Autowired
    PaymentTransactionStore transactions;

    @Autowired
    PaymentResultService results;

    @Autowired
    IpnLogStore logs;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    PaymentProperties properties;

    private VnpayFixtures fixtures;
    private long paymentId;
    private String txnRef;

    @BeforeEach
    void setUp() {
        fixtures = new VnpayFixtures(jdbc);
        clock.setInstant(RECEIVED_AT);
        paymentId = fixtures.payment(OrderEvents.newOrderId(), "PENDING", DEADLINE);
        txnRef = fixtures.transaction(paymentId, "PENDING");
    }

    private Map<String, String> ipn(String responseCode, String transactionStatus) {
        return VnpayFixtures.ipn(HASH_SECRET, TMN_CODE, txnRef, VnpayFixtures.AMOUNT, responseCode, transactionStatus);
    }

    private Map<String, String> successIpn() {
        return ipn("00", "00");
    }

    private IpnResponse process(Map<String, String> params) {
        return service.process(params);
    }

    private List<Map<String, Object>> logRows() {
        return jdbc.queryForList("SELECT id, txn_ref, query_params::text AS query_params, signature_valid, result, "
                + "rsp_code, received_at FROM vnpay_ipn_logs ORDER BY id");
    }

    private Map<String, Object> onlyLog() {
        assertThat(logRows()).as("đúng một dòng nhật ký").hasSize(1);
        return logRows().get(0);
    }

    private void assertNothingChanged() {
        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo("PENDING");
        assertThat(fixtures.paymentVersion(paymentId)).isZero();
        assertThat(fixtures.transactionStatus(txnRef)).isEqualTo("PENDING");
        assertThat(fixtures.count("outbox_events")).isZero();
    }

    private static void assertResponse(IpnResponse response, String rspCode, String message) {
        assertThat(response.rspCode()).isEqualTo(rspCode);
        assertThat(response.message()).isEqualTo(message);
    }

    // ---- 00 PROCESSED ----

    @Test
    void aValidSuccessfulIpnIsProcessed() {
        IpnResponse response = process(successIpn());

        assertResponse(response, "00", "Confirm Success");
        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo("PAID");
        assertThat(fixtures.transactionStatus(txnRef)).isEqualTo("SUCCESS");
        assertThat(jdbc.queryForObject("SELECT paid_at FROM payments WHERE id = ?", Timestamp.class, paymentId)
                .toInstant()).isEqualTo(VnpayFixtures.PAID_AT);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE event_type = 'PaymentCompleted'",
                Integer.class)).isEqualTo(1);
        Map<String, Object> log = onlyLog();
        assertThat(log).containsEntry("result", "PROCESSED").containsEntry("rsp_code", "00")
                .containsEntry("signature_valid", true).containsEntry("txn_ref", txnRef);
        assertThat(((Timestamp) log.get("received_at")).toInstant()).isEqualTo(RECEIVED_AT);
    }

    @Test
    void anIpnWithExtraNonVnpParametersIsStillVerifiedOnTheVnpParametersOnly() {
        Map<String, String> params = new LinkedHashMap<>(successIpn());
        params.put("utm_source", "khong-thuoc-vnpay");

        assertResponse(process(params), "00", "Confirm Success");
        assertThat(onlyLog().get("query_params").toString()).doesNotContain("utm_source");
    }

    // ---- điều kiện thành công là AND ----

    @ParameterizedTest(name = "vnp_ResponseCode={0}, vnp_TransactionStatus={1} → thất bại")
    @CsvSource({"00,01", "01,00", "00,02", "24,02", "11,02", "07,00", "07,01", "09,02", "99,99"})
    void anythingOtherThanBothCodesZeroZeroIsAFailure(String responseCode, String transactionStatus) {
        IpnResponse response = process(ipn(responseCode, transactionStatus));

        assertResponse(response, "00", "Confirm Success");
        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo("FAILED");
        assertThat(fixtures.transactionStatus(txnRef)).isEqualTo("FAILED");
        List<Map<String, Object>> events = jdbc.queryForList("SELECT event_type, payload::text AS payload FROM outbox_events");
        assertThat(events).hasSize(1);
        assertThat(events.get(0).get("event_type")).isEqualTo("PaymentFailed");
        JsonNode payload = JSON.readTree((String) events.get(0).get("payload"));
        assertThat(payload.get("vnpResponseCode").asString()).isEqualTo(responseCode);
        assertThat(jdbc.queryForObject("SELECT vnp_transaction_status FROM payment_transactions WHERE txn_ref = ?",
                String.class, txnRef)).isEqualTo(transactionStatus);
        assertThat(onlyLog()).containsEntry("result", "PROCESSED").containsEntry("rsp_code", "00");
    }

    // ---- 02 DUPLICATE ----

    @Test
    void aRepeatedIpnIsADuplicateAndChangesNothingMore() {
        process(successIpn());

        IpnResponse second = process(successIpn());

        assertResponse(second, "02", "Order already confirmed");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events", Integer.class)).isEqualTo(1);
        assertThat(fixtures.paymentVersion(paymentId)).isEqualTo(1);
        List<Map<String, Object>> rows = logRows();
        assertThat(rows).hasSize(2);
        assertThat(rows.get(1)).containsEntry("result", "DUPLICATE").containsEntry("rsp_code", "02");
    }

    @Test
    void aSecondSuccessfulTransactionOfAPaidPaymentIsADuplicateWithoutAnyEvent() {
        process(successIpn());
        String second = fixtures.transaction(paymentId, "PENDING");

        IpnResponse response = process(VnpayFixtures.ipn(HASH_SECRET, TMN_CODE, second, VnpayFixtures.AMOUNT, "00", "00"));

        assertResponse(response, "02", "Order already confirmed");
        assertThat(fixtures.transactionStatus(second)).isEqualTo("PENDING");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events", Integer.class)).isEqualTo(1);
    }

    // ---- 97 INVALID_SIGNATURE ----

    @Test
    void aWrongSignatureIs97() {
        Map<String, String> params = new LinkedHashMap<>(successIpn());
        params.put("vnp_Amount", Long.toString(VnpayFixtures.AMOUNT * 100 + 100));

        IpnResponse response = process(params);

        assertResponse(response, "97", "Invalid signature");
        assertThat(onlyLog()).containsEntry("result", "INVALID_SIGNATURE").containsEntry("signature_valid", false)
                .containsEntry("rsp_code", "97");
        assertNothingChanged();
    }

    @Test
    void anIpnSignedWithAnotherSecretIs97() {
        Map<String, String> params = VnpayFixtures.ipn(UUID.randomUUID().toString(), TMN_CODE, txnRef,
                VnpayFixtures.AMOUNT, "00", "00");

        assertResponse(process(params), "97", "Invalid signature");
        assertNothingChanged();
    }

    @Test
    void aMissingSecureHashIs97() {
        Map<String, String> params = new LinkedHashMap<>(successIpn());
        params.remove("vnp_SecureHash");

        assertResponse(process(params), "97", "Invalid signature");
        assertThat(onlyLog()).containsEntry("result", "INVALID_SIGNATURE").containsEntry("signature_valid", false);
        assertNothingChanged();
    }

    @ParameterizedTest(name = "thiếu {0} (đã ký lại) → 97")
    @ValueSource(strings = {"vnp_TxnRef", "vnp_Amount", "vnp_ResponseCode", "vnp_TransactionStatus"})
    void aMissingRequiredParameterIs97EvenWhenTheRestIsCorrectlySigned(String missing) {
        Map<String, String> params = new LinkedHashMap<>(successIpn());
        params.remove(missing);
        Map<String, String> resigned = VnpayFixtures.signed(HASH_SECRET, params);

        assertResponse(process(resigned), "97", "Invalid signature");
        assertThat(onlyLog()).containsEntry("result", "INVALID_SIGNATURE").containsEntry("signature_valid", false);
        assertNothingChanged();
    }

    @Test
    void withoutAConfiguredSecretEveryIpnIs97() {
        PaymentProperties noSecret = new PaymentProperties(PaymentProperties.Provider.MOCK,
                new PaymentProperties.Vnpay(TMN_CODE, "", "https://pay.invalid", "https://api.invalid",
                        "https://return.invalid", "127.0.0.1", "other"),
                properties.mock(), properties.link());
        VnpayIpnService unconfigured = new VnpayIpnService(transactions, results, logs, noSecret, transactionManager,
                clock);

        assertResponse(unconfigured.process(successIpn()), "97", "Invalid signature");
        assertThat(onlyLog()).containsEntry("result", "INVALID_SIGNATURE");
        assertNothingChanged();
    }

    // ---- 01 NOT_FOUND ----

    @Test
    void anUnknownTxnRefIs01() {
        Map<String, String> params = VnpayFixtures.ipn(HASH_SECRET, TMN_CODE, "KHONGCO123", VnpayFixtures.AMOUNT, "00",
                "00");

        assertResponse(process(params), "01", "Order not found");

        assertThat(onlyLog()).containsEntry("result", "NOT_FOUND").containsEntry("rsp_code", "01")
                .containsEntry("signature_valid", true).containsEntry("txn_ref", "KHONGCO123");
        assertNothingChanged();
    }

    // ---- 04 INVALID_AMOUNT ----

    @ParameterizedTest(name = "vnp_Amount \"{0}\" → 04")
    @ValueSource(strings = {"10499900", "10500100", "105000", "10500050", "abc", "-10500000", "10500000.0", "1e7",
            "99999999999999999999999"})
    void aWrongOrMalformedAmountIs04(String vnpAmount) {
        Map<String, String> params = VnpayFixtures.ipnRaw(HASH_SECRET, TMN_CODE, txnRef, vnpAmount, "00", "00");

        assertResponse(process(params), "04", "invalid amount");

        assertThat(onlyLog()).containsEntry("result", "INVALID_AMOUNT").containsEntry("rsp_code", "04")
                .containsEntry("signature_valid", true);
        assertNothingChanged();
    }

    @Test
    void theAmountIsComparedAsAnIntegerEvenForALargeValue() {
        long big = 9_000_000_000_000_000L;
        String bigTxn = fixtures.transaction(fixtures.payment(OrderEvents.newOrderId(), "PENDING", DEADLINE), "PENDING",
                big);
        Map<String, String> params = VnpayFixtures.ipnRaw(HASH_SECRET, TMN_CODE, bigTxn, Long.toString(big) + "00", "00",
                "00");

        assertResponse(process(params), "00", "Confirm Success");
    }

    // ---- 99 ERROR ----

    @Test
    void aFailureInsideProcessingIs99LoggedSeparatelyAndTheNextDeliveryWorks() {
        jdbc.execute("""
                CREATE OR REPLACE FUNCTION test_fail_outbox() RETURNS trigger AS $$
                BEGIN RAISE EXCEPTION 'loi co y cua test'; END $$ LANGUAGE plpgsql""");
        jdbc.execute("""
                CREATE CONSTRAINT TRIGGER test_fail_outbox_trg AFTER INSERT ON outbox_events
                DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION test_fail_outbox()""");
        try {
            IpnResponse response = process(successIpn());

            assertResponse(response, "99", "Unknown error");
            assertNothingChanged();
            assertThat(onlyLog()).containsEntry("result", "ERROR").containsEntry("rsp_code", "99")
                    .containsEntry("txn_ref", txnRef);
        } finally {
            jdbc.execute("DROP TRIGGER IF EXISTS test_fail_outbox_trg ON outbox_events");
            jdbc.execute("DROP FUNCTION IF EXISTS test_fail_outbox()");
        }

        IpnResponse retry = process(successIpn());

        assertResponse(retry, "00", "Confirm Success");
        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo("PAID");
        assertThat(logRows()).extracting(r -> r.get("result")).containsExactly("ERROR", "PROCESSED");
    }

    /** Tiền về muộn: IPN vẫn xác nhận {@code 00} rồi hệ thống hoàn (research.md D151; chi tiết ở LatePaymentTest). */
    @ParameterizedTest(name = "thành công khi thanh toán {0} → 00 và hoàn tiền")
    @ValueSource(strings = {"CANCELLED", "FAILED"})
    void successOnACancelledOrFailedPaymentIsConfirmedAndRefunded(String paymentStatus) {
        jdbc.update("UPDATE payments SET status = ? WHERE id = ?", paymentStatus, paymentId);

        IpnResponse response = process(successIpn());

        assertResponse(response, "00", "Confirm Success");
        assertThat(onlyLog()).containsEntry("result", "PROCESSED");
        assertThat(fixtures.transactionStatus(txnRef)).isEqualTo("SUCCESS");
        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo("REFUNDED");
        assertThat(fixtures.count("refunds")).isEqualTo(1);
    }

    // ---- paid_at ----

    @Test
    void paidAtComesFromVnpPayDateInGmtPlus7() {
        process(successIpn());

        assertThat(jdbc.queryForObject("SELECT vnp_pay_date FROM payment_transactions WHERE txn_ref = ?",
                Timestamp.class, txnRef).toInstant()).isEqualTo(VnpayFixtures.PAID_AT);
        JsonNode payload = JSON.readTree(jdbc.queryForObject("SELECT payload::text FROM outbox_events", String.class));
        assertThat(Instant.parse(payload.get("paidAt").asString())).isEqualTo(VnpayFixtures.PAID_AT);
    }

    @ParameterizedTest(name = "vnp_PayDate {0} → dùng giờ nhận")
    @ValueSource(strings = {"khong-phai-ngay", "20261309150311", "2026120915"})
    void aMissingOrMalformedPayDateFallsBackToTheReceivedTime(String payDate) {
        Map<String, String> params = new LinkedHashMap<>(successIpn());
        params.put("vnp_PayDate", payDate);

        assertResponse(process(VnpayFixtures.signed(HASH_SECRET, params)), "00", "Confirm Success");

        assertThat(jdbc.queryForObject("SELECT paid_at FROM payments WHERE id = ?", Timestamp.class, paymentId)
                .toInstant()).isEqualTo(RECEIVED_AT);
    }

    @Test
    void anAbsentPayDateFallsBackToTheReceivedTime() {
        Map<String, String> params = new LinkedHashMap<>(successIpn());
        params.remove("vnp_PayDate");

        assertResponse(process(VnpayFixtures.signed(HASH_SECRET, params)), "00", "Confirm Success");

        assertThat(jdbc.queryForObject("SELECT paid_at FROM payments WHERE id = ?", Timestamp.class, paymentId)
                .toInstant()).isEqualTo(RECEIVED_AT);
    }

    // ---- nhật ký ----

    @Test
    void everyCallWritesExactlyOneLogRow() {
        process(successIpn());
        process(successIpn());
        process(VnpayFixtures.ipn(HASH_SECRET, TMN_CODE, "KHONGCO", VnpayFixtures.AMOUNT, "00", "00"));
        process(VnpayFixtures.ipnRaw(HASH_SECRET, TMN_CODE, txnRef, "1", "00", "00"));
        process(Map.of("vnp_TxnRef", "x"));
        process(Map.of());

        assertThat(logRows()).extracting(r -> r.get("result")).containsExactly("PROCESSED", "DUPLICATE", "NOT_FOUND",
                "INVALID_AMOUNT", "INVALID_SIGNATURE", "INVALID_SIGNATURE");
    }

    @Test
    void theLogKeepsOnlyVnpParametersMasksTheTmnCodeAndCutsLongValues() throws Exception {
        Map<String, String> params = new LinkedHashMap<>(successIpn());
        params.put("vnp_OrderInfo", "a".repeat(300));
        params.put("not_vnp", "bo-qua");
        for (int i = 0; i < 40; i++) {
            params.put(String.format("vnp_Zextra%02d", i), "v" + i);
        }
        Map<String, String> signed = VnpayFixtures.signed(HASH_SECRET, params);

        process(signed);

        JsonNode logged = JSON.readTree((String) onlyLog().get("query_params"));
        assertThat(logged.size()).isEqualTo(30);
        assertThat(logged.propertyNames()).allMatch(name -> name.startsWith("vnp_"));
        assertThat(logged.has("not_vnp")).isFalse();
        assertThat(logged.get("vnp_OrderInfo").asString()).hasSize(200);
        assertThat(logged.get("vnp_TmnCode").asString()).isEqualTo("***");
        assertThat(onlyLog().get("query_params").toString()).doesNotContain(TMN_CODE).doesNotContain(HASH_SECRET);
    }

    @Test
    void theLoggedTxnRefIsCutTo50Characters() {
        Map<String, String> params = VnpayFixtures.ipn(HASH_SECRET, TMN_CODE, "T".repeat(80), VnpayFixtures.AMOUNT, "00",
                "00");

        assertResponse(process(params), "01", "Order not found");

        assertThat((String) onlyLog().get("txn_ref")).isEqualTo("T".repeat(50));
    }

    @Test
    void aMissingTxnRefLogsANullTxnRef() {
        Map<String, String> params = new LinkedHashMap<>(successIpn());
        params.remove("vnp_TxnRef");

        process(VnpayFixtures.signed(HASH_SECRET, params));

        assertThat(onlyLog().get("txn_ref")).isNull();
    }

    // ---- ranh giới ----

    @Test
    void theIpnPathHasNoUpdateOfItsOwn() throws IOException {
        Path directory = Path.of("src/main/java/vn/giaodoan/payment/ipn");
        try (Stream<Path> files = Files.list(directory)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String source = Files.readString(file);
                assertThat(source).as(file.getFileName().toString())
                        .doesNotContainPattern("(?i)\\bupdate\\s+(payments|payment_transactions|refunds|outbox_events)\\b")
                        .doesNotContain("PaymentRepository").doesNotContain("changeStatus");
            }
        }
        assertThat(Files.readString(directory.resolve("VnpayIpnService.java"))).contains("results.apply(");
    }
}
