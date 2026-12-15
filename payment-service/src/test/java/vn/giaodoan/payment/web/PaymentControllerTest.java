package vn.giaodoan.payment.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.VnpayFixtures;
import vn.giaodoan.payment.support.VnpayIntegrationTest;

/**
 * HTTP của khách ({@code contracts/payment-api.md} mục 1–4): {@code POST /payments/orders/{orderId}/payment-link} và
 * {@code GET /payments/orders/{orderId}}. Ngữ cảnh Spring thật (bộ chặn vai trò, bộ xử lý lỗi, dịch vụ, PostgreSQL), danh tính
 * qua {@code X-User-Id}/{@code X-User-Roles} như Gateway gắn.
 */
class PaymentControllerTest extends VnpayIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-09T08:00:00Z");
    private static final Instant DEADLINE = Instant.parse("2026-12-09T08:10:00Z");

    @Autowired
    WebApplicationContext context;

    private MockMvc mvc;
    private VnpayFixtures fixtures;
    private long orderId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        fixtures = new VnpayFixtures(jdbc);
        orderId = OrderEvents.newOrderId();
        clock.setInstant(NOW);
    }

    private static MockHttpServletRequestBuilder asCustomer(MockHttpServletRequestBuilder request) {
        return request.header("X-User-Id", Long.toString(OrderEvents.CUSTOMER_ID)).header("X-User-Roles", "CUSTOMER");
    }

    private MockHttpServletRequestBuilder link(long id) {
        return post("/payments/orders/{id}/payment-link", id);
    }

    private MockHttpServletRequestBuilder read(long id) {
        return get("/payments/orders/{id}", id);
    }

    // ---- danh tính ----

    @ParameterizedTest(name = "X-User-Id \"{0}\" → 401")
    @ValueSource(strings = {"abc", "0", "-3", "1.5", ""})
    void aMissingOrWrongUserIdIs401(String userId) throws Exception {
        mvc.perform(link(orderId).header("X-User-Id", userId).header("X-User-Roles", "CUSTOMER"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(read(orderId).header("X-User-Id", userId).header("X-User-Roles", "CUSTOMER"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void noHeadersAtAllIs401() throws Exception {
        mvc.perform(link(orderId)).andExpect(status().isUnauthorized());
        mvc.perform(read(orderId)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest(name = "vai trò \"{0}\" → 403")
    @ValueSource(strings = {"MERCHANT", "ADMIN", "MERCHANT,ADMIN", ""})
    void aWrongRoleIs403(String roles) throws Exception {
        mvc.perform(link(orderId).header("X-User-Id", "501").header("X-User-Roles", roles))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(read(orderId).header("X-User-Id", "501").header("X-User-Roles", roles))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void unauthenticatedIsCheckedBeforeTheRole() throws Exception {
        mvc.perform(link(orderId).header("X-User-Roles", "MERCHANT")).andExpect(status().isUnauthorized());
    }

    // ---- lấy liên kết ----

    @Test
    void withNoRecordTheLinkEndpointAnswers200Preparing() throws Exception {
        mvc.perform(asCustomer(link(orderId))).andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value(orderId)).andExpect(jsonPath("$.paymentStatus").value("PREPARING"))
                .andExpect(jsonPath("$.retryAfterSeconds").value(2)).andExpect(jsonPath("$.paymentUrl").doesNotExist());
        assertThat(fixtures.count("payment_transactions")).isZero();
    }

    @Test
    void aLinkIsCreatedWith201AndTheClientIpComesFromTheLastForwardedAddress() throws Exception {
        fixtures.payment(orderId, "PENDING", DEADLINE);

        MvcResult result = mvc.perform(asCustomer(link(orderId)).header("X-Forwarded-For", "6.6.6.6, 203.0.113.7"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.orderId").value(orderId))
                .andExpect(jsonPath("$.paymentStatus").value("PENDING"))
                .andExpect(jsonPath("$.amount").value(VnpayFixtures.AMOUNT))
                .andExpect(jsonPath("$.expiresAt").value("2026-12-09T08:10:00Z"))
                .andExpect(jsonPath("$.paymentUrl").value(org.hamcrest.Matchers.startsWith("https://")))
                .andExpect(jsonPath("$.txnRef").doesNotExist()).andExpect(jsonPath("$.retryAfterSeconds").doesNotExist())
                .andReturn();

        assertThat(jdbc.queryForObject("SELECT client_ip FROM payment_transactions", String.class))
                .isEqualTo("203.0.113.7");
        assertThat(result.getResponse().getContentAsString()).doesNotContain("\"txnRef\"");
    }

    @Test
    void errorsUseTheCommonEnvelope() throws Exception {
        fixtures.payment(orderId, "PAID", DEADLINE);

        mvc.perform(asCustomer(link(orderId)).header("X-Correlation-Id", "trace-123")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_NOT_PENDING")).andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.timestamp").isNotEmpty()).andExpect(jsonPath("$.traceId").value("trace-123"))
                .andExpect(jsonPath("$.details.currentStatus").value("PAID"));
    }

    @Test
    void theOtherPaymentErrorsMapToTheirStatusAndCode() throws Exception {
        long other = OrderEvents.newOrderId();
        fixtures.payment(other, OrderEvents.CUSTOMER_ID + 1, "VNPAY", "PENDING", DEADLINE);
        mvc.perform(asCustomer(link(other))).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PAYMENT_NOT_FOUND"));

        long cod = OrderEvents.newOrderId();
        fixtures.payment(cod, OrderEvents.CUSTOMER_ID, "COD", "PENDING", null);
        mvc.perform(asCustomer(link(cod))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_NOT_ONLINE"));

        long expired = OrderEvents.newOrderId();
        fixtures.payment(expired, "PENDING", NOW);
        mvc.perform(asCustomer(link(expired))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_EXPIRED"))
                .andExpect(jsonPath("$.details.paymentDeadline").value("2026-12-09T08:00:00Z"));
    }

    // ---- đọc trạng thái ----

    @Test
    void theReadEndpointAnswers200WithTheFullStateAndIgnoresBrowserParameters() throws Exception {
        long paymentId = fixtures.payment(orderId, "PENDING", DEADLINE);
        fixtures.transaction(paymentId, "PENDING", NOW.minusSeconds(30));

        mvc.perform(asCustomer(read(orderId)).param("vnp_ResponseCode", "00").param("vnp_TransactionStatus", "00")
                .param("vnp_TxnRef", "bat-ky"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.paymentStatus").value("PENDING"))
                .andExpect(jsonPath("$.method").value("VNPAY")).andExpect(jsonPath("$.orderCode").isNotEmpty())
                .andExpect(jsonPath("$.paidAt").doesNotExist())
                .andExpect(jsonPath("$.latestTransaction.status").value("PENDING"))
                .andExpect(jsonPath("$.latestTransaction.txnRef").doesNotExist())
                .andExpect(jsonPath("$.refund").doesNotExist());

        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo("PENDING");
        assertThat(fixtures.paymentVersion(paymentId)).isZero();
    }

    @Test
    void theReadEndpointAnswersPreparingWhenThereIsNoRecordAnd404ForAnotherCustomer() throws Exception {
        mvc.perform(asCustomer(read(orderId))).andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("PREPARING"))
                .andExpect(jsonPath("$.retryAfterSeconds").value(2));

        long other = OrderEvents.newOrderId();
        fixtures.payment(other, OrderEvents.CUSTOMER_ID + 1, "VNPAY", "PAID", DEADLINE);
        mvc.perform(asCustomer(read(other))).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PAYMENT_NOT_FOUND"));
    }

    // ---- lỗi chung ----

    @ParameterizedTest(name = "orderId \"{0}\" → 400 VALIDATION_ERROR")
    @ValueSource(strings = {"abc", "0", "-5", "1.5", "99999999999999999999"})
    void aBadOrderIdIs400(String badId) throws Exception {
        mvc.perform(asCustomer(post("/payments/orders/" + badId + "/payment-link"))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mvc.perform(asCustomer(get("/payments/orders/" + badId))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void aWrongMethodIs405() throws Exception {
        mvc.perform(asCustomer(get("/payments/orders/{id}/payment-link", orderId)))
                .andExpect(status().isMethodNotAllowed()).andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
        mvc.perform(asCustomer(post("/payments/orders/{id}", orderId))).andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
        mvc.perform(asCustomer(delete("/payments/orders/{id}", orderId))).andExpect(status().isMethodNotAllowed());
    }

    @Test
    void aWrongContentTypeIs415WithTheValidationErrorCode() throws Exception {
        fixtures.payment(orderId, "PENDING", DEADLINE);

        mvc.perform(asCustomer(link(orderId)).contentType(MediaType.TEXT_PLAIN).content("khong phai json"))
                .andExpect(status().isUnsupportedMediaType()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        assertThat(fixtures.count("payment_transactions")).isZero();
    }

    @Test
    void aRequestWithoutABodyAndWithoutAContentTypeIsAccepted() throws Exception {
        fixtures.payment(orderId, "PENDING", DEADLINE);

        mvc.perform(asCustomer(link(orderId))).andExpect(status().isCreated());
        mvc.perform(asCustomer(link(orderId)).contentType(MediaType.APPLICATION_JSON)).andExpect(status().isCreated());
    }

    // Phát hiện bởi smoke-011 V2 (lần chạy thật đầu tiên): Gateway chuyển POST không thân thành "Transfer-Encoding: chunked"
    // rỗng; "có thân" phải là có byte thật, không dựa vào tiêu đề khung truyền.

    @Test
    void anEmptyChunkedBodyWithoutAContentTypeIsAcceptedLikeNoBody() throws Exception {
        fixtures.payment(orderId, "PENDING", DEADLINE);

        mvc.perform(asCustomer(link(orderId)).header("Transfer-Encoding", "chunked")).andExpect(status().isCreated());
        // không có thân thì không kiểm Content-Type, kể cả khi tiêu đề ghi kiểu khác JSON
        mvc.perform(asCustomer(link(orderId)).header("Transfer-Encoding", "chunked").contentType(MediaType.TEXT_PLAIN))
                .andExpect(status().isCreated());
    }

    @Test
    void aRealBodyThatIsNotJsonIs415WhetherOrNotItIsChunked() throws Exception {
        fixtures.payment(orderId, "PENDING", DEADLINE);

        // có Content-Length > 0, không Content-Type
        mvc.perform(asCustomer(link(orderId)).content("khong phai json")).andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        // chunked có byte thật, không Content-Type
        mvc.perform(asCustomer(link(orderId)).header("Transfer-Encoding", "chunked").content("khong phai json"))
                .andExpect(status().isUnsupportedMediaType()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        // chunked có byte thật, Content-Type sai
        mvc.perform(asCustomer(link(orderId)).header("Transfer-Encoding", "chunked").contentType(MediaType.TEXT_PLAIN)
                .content("khong phai json")).andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        assertThat(fixtures.count("payment_transactions")).isZero();
    }

    @Test
    void aJsonBodyIsAcceptedAsBefore() throws Exception {
        fixtures.payment(orderId, "PENDING", DEADLINE);

        mvc.perform(asCustomer(link(orderId)).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isCreated());
        mvc.perform(asCustomer(link(orderId)).header("Transfer-Encoding", "chunked")
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isCreated());
    }

    @Test
    void anUnknownPathIs404NotFound() throws Exception {
        mvc.perform(asCustomer(get("/payments/khong-co/gi-ca"))).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mvc.perform(get("/khong-co")).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void anUnexpectedFailureIs500WithAGenericMessage() throws Exception {
        fixtures.payment(orderId, "PENDING", DEADLINE);
        jdbc.execute("ALTER TABLE payments RENAME TO payments_hidden_by_test");
        try {
            MvcResult result = mvc.perform(asCustomer(read(orderId))).andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.code").value("INTERNAL_ERROR")).andReturn();

            assertThat(result.getResponse().getContentAsString()).doesNotContain("payments")
                    .doesNotContain("relation").doesNotContain("SQL");
        } finally {
            jdbc.execute("ALTER TABLE payments_hidden_by_test RENAME TO payments");
        }
    }

    @Test
    void thereIsNoReturnUrlHandlerInPaymentService() throws Exception {
        long paymentId = fixtures.payment(orderId, "PENDING", DEADLINE);
        String txnRef = fixtures.transaction(paymentId, "PENDING");

        mvc.perform(get("/vnpay/return").param("vnp_TxnRef", txnRef).param("vnp_ResponseCode", "00")
                .param("vnp_TransactionStatus", "00")).andExpect(status().isNotFound());

        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo("PENDING");
        assertThat(fixtures.transactionStatus(txnRef)).isEqualTo("PENDING");
    }
}
