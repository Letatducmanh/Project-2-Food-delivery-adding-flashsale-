package vn.giaodoan.payment.mock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.ArrayList;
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
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import vn.giaodoan.payment.gateway.MockPaymentGateway;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.VnpayFixtures;
import vn.giaodoan.payment.support.VnpayIntegrationTest;

/**
 * Đường Mock {@code POST /payments/orders/{orderId}/mock-result} (tính năng 012, FR-572; research.md D161, D164;
 * {@code contracts/payment-api-delta.md} mục 2). Ngữ cảnh Spring thật ở chế độ {@code mock} (mặc định), danh tính qua
 * {@code X-User-Id}/{@code X-User-Roles} như Gateway gắn. Phần 1 là luồng (T014 mục a–f), phần 2 là lỗi và vai trò (T015).
 */
@ExtendWith(OutputCaptureExtension.class)
@TestPropertySource(properties = "logging.level.vn.giaodoan=DEBUG")
class MockPaymentControllerTest extends VnpayIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-16T08:00:00Z");
    private static final Instant DEADLINE = Instant.parse("2026-12-16T08:10:00Z");
    private static final String SUCCESS_BODY = "{\"outcome\":\"SUCCESS\"}";
    private static final String FAILED_BODY = "{\"outcome\":\"FAILED\"}";

    /** Hoàn tiền chạy đồng bộ để ca "đến muộn" thấy ngay kết quả (mẫu {@code LatePaymentTest}). */
    @TestBean(name = "refundTaskExecutor")
    TaskExecutor refundTaskExecutor;

    static TaskExecutor refundTaskExecutor() {
        return new SyncTaskExecutor();
    }

    @Autowired
    WebApplicationContext context;

    @Autowired
    MockPaymentGateway gateway;

    private MockMvc mvc;
    private VnpayFixtures fixtures;
    private long orderId;

    @BeforeEach
    void setUp() {
        gateway.reset();
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        fixtures = new VnpayFixtures(jdbc);
        orderId = OrderEvents.newOrderId();
        clock.setInstant(NOW);
    }

    private static MockHttpServletRequestBuilder asCustomer(MockHttpServletRequestBuilder request) {
        return request.header("X-User-Id", Long.toString(OrderEvents.CUSTOMER_ID)).header("X-User-Roles", "CUSTOMER");
    }

    private MockHttpServletRequestBuilder mockResult(long id, String body) {
        return asCustomer(post("/payments/orders/{id}/mock-result", id)).contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    /** Thanh toán VNPAY {@code PENDING} cùng một giao dịch {@code PENDING} còn hạn (tạo 30 giây trước, hết hạn 10 phút sau). */
    private long pendingPayment(long id) {
        long paymentId = fixtures.payment(id, "PENDING", DEADLINE);
        fixtures.transaction(paymentId, "PENDING", NOW.minusSeconds(30));
        return paymentId;
    }

    private List<String> eventTypes() {
        return jdbc.queryForList("SELECT event_type FROM outbox_events ORDER BY id", String.class);
    }

    private String paymentStatus(long id) {
        return jdbc.queryForObject("SELECT status FROM payments WHERE order_id = ?", String.class, id);
    }

    // =====================================================================================================
    // Phần 1 – luồng (T014)
    // =====================================================================================================

    // (a) SUCCESS

    @Test
    void successPaysThePaymentThroughTheRealIpnPath() throws Exception {
        long paymentId = pendingPayment(orderId);

        mvc.perform(mockResult(orderId, SUCCESS_BODY)).andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value(orderId)).andExpect(jsonPath("$.outcome").value("SUCCESS"))
                .andExpect(jsonPath("$.ipnRspCode").value("00"));

        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo("PAID");
        assertThat(jdbc.queryForList("SELECT status FROM payment_transactions WHERE payment_id = ?", String.class,
                paymentId)).containsExactly("SUCCESS");
        assertThat(eventTypes()).containsExactly("PaymentCompleted");
        assertThat(jdbc.queryForList("SELECT result FROM vnpay_ipn_logs", String.class)).containsExactly("PROCESSED");
    }

    // (b) FAILED

    @Test
    void failedFailsThePaymentWithResponseCode24() throws Exception {
        long paymentId = pendingPayment(orderId);

        mvc.perform(mockResult(orderId, FAILED_BODY)).andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("FAILED")).andExpect(jsonPath("$.ipnRspCode").value("00"));

        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo("FAILED");
        Map<String, Object> transaction = jdbc.queryForMap(
                "SELECT status, vnp_response_code FROM payment_transactions WHERE payment_id = ?", paymentId);
        assertThat(transaction).containsEntry("status", "FAILED").containsEntry("vnp_response_code", "24");
        assertThat(eventTypes()).containsExactly("PaymentFailed");
        assertThat(jdbc.queryForList("SELECT result FROM vnpay_ipn_logs", String.class)).containsExactly("PROCESSED");
    }

    // (c) bấm lần hai

    @Test
    void aSecondPressIs409PaymentNotPendingWithTheCurrentStatus() throws Exception {
        long paymentId = pendingPayment(orderId);
        mvc.perform(mockResult(orderId, SUCCESS_BODY)).andExpect(status().isOk());

        mvc.perform(mockResult(orderId, SUCCESS_BODY)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_NOT_PENDING"))
                .andExpect(jsonPath("$.details.currentStatus").value("PAID"));

        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo("PAID");
        assertThat(eventTypes()).containsExactly("PaymentCompleted");
        assertThat(fixtures.count("vnpay_ipn_logs")).isEqualTo(1);
    }

    // (d) thanh toán đến muộn

    @Test
    void successAfterTheOrderWasCancelledIsALatePaymentThatGetsRefundedAndNeverCompletes() throws Exception {
        long paymentId = fixtures.payment(orderId, "CANCELLED", DEADLINE);
        fixtures.transaction(paymentId, "PENDING", NOW.minusSeconds(30));

        mvc.perform(mockResult(orderId, SUCCESS_BODY)).andExpect(status().isOk())
                .andExpect(jsonPath("$.ipnRspCode").value("00"));

        // tiền đã nhận (paid_at) rồi hoàn ngay vì lệnh hoàn chạy đồng bộ trong test và Mock chấp nhận hoàn
        assertThat(jdbc.queryForObject("SELECT paid_at IS NOT NULL FROM payments WHERE id = ?", Boolean.class,
                paymentId)).isTrue();
        assertThat(jdbc.queryForList("SELECT reason FROM refunds WHERE payment_id = ?", String.class, paymentId))
                .containsExactly("LATE_PAYMENT");
        assertThat(eventTypes()).doesNotContain("PaymentCompleted").containsExactly("PaymentRefunded");
        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo("REFUNDED");
    }

    // (e) hai giao dịch PENDING

    @Test
    void withTwoPendingTransactionsTheNewestOneGetsTheResult() throws Exception {
        long paymentId = fixtures.payment(orderId, "PENDING", DEADLINE);
        String older = fixtures.transaction(paymentId, "PENDING", NOW.minusSeconds(120));
        String newer = fixtures.transaction(paymentId, "PENDING", NOW.minusSeconds(30));

        mvc.perform(mockResult(orderId, SUCCESS_BODY)).andExpect(status().isOk());

        assertThat(fixtures.transactionStatus(newer)).isEqualTo("SUCCESS");
        assertThat(fixtures.transactionStatus(older)).isNotEqualTo("SUCCESS");
    }

    // (f) khóa ký không lộ

    @Test
    void theSigningKeyAndTheLinkNeverAppearInTheResponsesTheLogOrTheDatabase(CapturedOutput output) throws Exception {
        pendingPayment(orderId);
        List<String> responses = new ArrayList<>();

        responses.add(mvc.perform(mockResult(orderId, SUCCESS_BODY)).andReturn().getResponse().getContentAsString());
        responses.add(mvc.perform(mockResult(orderId, SUCCESS_BODY)).andReturn().getResponse().getContentAsString());
        responses.add(mvc.perform(mockResult(orderId, "{\"outcome\":\"PAID\"}")).andReturn().getResponse()
                .getContentAsString());
        responses.add(mvc.perform(mockResult(orderId + 1, SUCCESS_BODY)).andReturn().getResponse()
                .getContentAsString());

        assertThat(responses).allSatisfy(body -> assertThat(body).isNotBlank().doesNotContain(HASH_SECRET)
                .doesNotContain("vnp_SecureHash").doesNotContain("paymentUrl").doesNotContain("vnp_TxnRef"));
        assertThat(output.getAll()).doesNotContain(HASH_SECRET).doesNotContain("vnp_SecureHash")
                .doesNotContain("paymentUrl");
        for (String column : jdbc.queryForList("""
                SELECT table_name || '.' || column_name FROM information_schema.columns
                WHERE table_schema = 'public'
                    AND data_type IN ('character varying', 'character', 'text', 'json', 'jsonb')""", String.class)) {
            String[] name = column.split("\\.");
            assertThat(jdbc.queryForObject("SELECT count(*) FROM \"" + name[0] + "\" WHERE position(? in \""
                    + name[1] + "\"::text) > 0", Integer.class, HASH_SECRET)).as("cột " + column).isZero();
        }
    }

    // =====================================================================================================
    // Phần 2 – lỗi và vai trò (T015)
    // =====================================================================================================

    @ParameterizedTest(name = "orderId \"{0}\" → 400 VALIDATION_ERROR")
    @ValueSource(strings = {"abc", "0", "-5", "1.5", "99999999999999999999"})
    void aBadOrderIdIs400(String badId) throws Exception {
        mvc.perform(asCustomer(post("/payments/orders/" + badId + "/mock-result"))
                .contentType(MediaType.APPLICATION_JSON).content(SUCCESS_BODY)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @ParameterizedTest(name = "thân {0} → 400 VALIDATION_ERROR")
    @ValueSource(strings = {"", "khong phai json", "[]", "{}", "{\"outcome\":null}", "{\"outcome\":\"\"}",
            "{\"outcome\":\"PAID\"}", "{\"outcome\":\"success\"}", "{\"outcome\":1}", "{\"result\":\"SUCCESS\"}"})
    void aMissingMalformedOrWrongOutcomeIs400(String body) throws Exception {
        pendingPayment(orderId);

        mvc.perform(mockResult(orderId, body)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        assertThat(fixtures.paymentStatus(jdbc.queryForObject("SELECT id FROM payments WHERE order_id = ?",
                Long.class, orderId))).isEqualTo("PENDING");
        assertThat(fixtures.count("vnpay_ipn_logs")).isZero();
    }

    @Test
    void aWrongContentTypeIs415WithTheValidationErrorCode() throws Exception {
        pendingPayment(orderId);

        mvc.perform(asCustomer(post("/payments/orders/{id}/mock-result", orderId)).contentType(MediaType.TEXT_PLAIN)
                .content(SUCCESS_BODY)).andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        assertThat(paymentStatus(orderId)).isEqualTo("PENDING");
    }

    @ParameterizedTest(name = "X-User-Id \"{0}\" → 401")
    @ValueSource(strings = {"abc", "0", "-3", "1.5", ""})
    void aMissingOrWrongUserIdIs401(String userId) throws Exception {
        mvc.perform(post("/payments/orders/{id}/mock-result", orderId).header("X-User-Id", userId)
                .header("X-User-Roles", "CUSTOMER").contentType(MediaType.APPLICATION_JSON).content(SUCCESS_BODY))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void noHeadersAtAllIs401() throws Exception {
        mvc.perform(post("/payments/orders/{id}/mock-result", orderId).contentType(MediaType.APPLICATION_JSON)
                .content(SUCCESS_BODY)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "vai trò \"{0}\" → 403")
    @ValueSource(strings = {"MERCHANT", "ADMIN", "MERCHANT,ADMIN", ""})
    void aWrongRoleIs403AndChangesNothing(String roles) throws Exception {
        pendingPayment(orderId);

        mvc.perform(post("/payments/orders/{id}/mock-result", orderId).header("X-User-Id", "501")
                .header("X-User-Roles", roles).contentType(MediaType.APPLICATION_JSON).content(SUCCESS_BODY))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));

        assertThat(paymentStatus(orderId)).isEqualTo("PENDING");
    }

    @Test
    void withNoPaymentRecordTheAnswerIs404PaymentNotFound() throws Exception {
        mvc.perform(mockResult(orderId, SUCCESS_BODY)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PAYMENT_NOT_FOUND"));
    }

    @Test
    void anotherCustomersOrderIs404PaymentNotFoundAndStaysUntouched() throws Exception {
        long paymentId = fixtures.payment(orderId, OrderEvents.CUSTOMER_ID + 1, "VNPAY", "PENDING", DEADLINE);
        fixtures.transaction(paymentId, "PENDING", NOW.minusSeconds(30));

        mvc.perform(mockResult(orderId, SUCCESS_BODY)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PAYMENT_NOT_FOUND"));

        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo("PENDING");
        assertThat(fixtures.count("vnpay_ipn_logs")).isZero();
    }

    @Test
    void aCodPaymentIs409PaymentNotOnline() throws Exception {
        fixtures.payment(orderId, OrderEvents.CUSTOMER_ID, "COD", "PENDING", null);

        mvc.perform(mockResult(orderId, SUCCESS_BODY)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_NOT_ONLINE"));
    }

    @Test
    void withoutAPendingTransactionTheAnswerIs409PaymentNotPending() throws Exception {
        fixtures.payment(orderId, "PENDING", DEADLINE);

        mvc.perform(mockResult(orderId, SUCCESS_BODY)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_NOT_PENDING"))
                .andExpect(jsonPath("$.details.currentStatus").value("PENDING"));
    }

    @Test
    void aPendingTransactionPastItsExpiryIs409PaymentExpired() throws Exception {
        // hạn thanh toán và hạn giao dịch trùng nhau, đã qua 100 giây
        Instant pastDeadline = NOW.minusSeconds(100);
        long paymentId = fixtures.payment(orderId, "PENDING", pastDeadline);
        fixtures.transaction(paymentId, "PENDING", pastDeadline.minusSeconds(600));

        mvc.perform(mockResult(orderId, SUCCESS_BODY)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_EXPIRED"))
                .andExpect(jsonPath("$.details.paymentDeadline").value("2026-12-16T07:58:20Z"));

        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo("PENDING");
        assertThat(fixtures.count("vnpay_ipn_logs")).isZero();
    }
}
