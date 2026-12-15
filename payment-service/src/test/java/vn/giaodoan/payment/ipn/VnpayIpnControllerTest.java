package vn.giaodoan.payment.ipn;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.VnpayFixtures;
import vn.giaodoan.payment.support.VnpayIntegrationTest;

/**
 * HTTP của IPN ({@code contracts/payment-api.md} mục 5): {@code GET /vnpay/ipn} luôn trả {@code 200} JSON
 * {@code {RspCode, Message}}; công khai (không đòi danh tính); không có xử lý nào cho {@code GET /vnpay/return}
 * (kịch bản 20); tham số đọc từ {@code getParameterMap()} nên đã giải mã %.
 */
class VnpayIpnControllerTest extends VnpayIntegrationTest {

    private static final Instant DEADLINE = Instant.parse("2026-12-09T08:10:00Z");

    @Autowired
    WebApplicationContext context;

    private MockMvc mvc;
    private VnpayFixtures fixtures;
    private long paymentId;
    private String txnRef;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        fixtures = new VnpayFixtures(jdbc);
        paymentId = fixtures.payment(OrderEvents.newOrderId(), "PENDING", DEADLINE);
        txnRef = fixtures.transaction(paymentId, "PENDING");
    }

    private static MockHttpServletRequestBuilder ipnRequest(Map<String, String> params) {
        MockHttpServletRequestBuilder request = get("/vnpay/ipn");
        params.forEach(request::param);
        return request;
    }

    private Map<String, String> ipn(String txn, long amountDong) {
        return VnpayFixtures.ipn(HASH_SECRET, TMN_CODE, txn, amountDong, "00", "00");
    }

    @Test
    void aValidIpnAnswers200WithRspCode00() throws Exception {
        mvc.perform(ipnRequest(ipn(txnRef, VnpayFixtures.AMOUNT))).andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.RspCode").value("00")).andExpect(jsonPath("$.Message").value("Confirm Success"));

        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo("PAID");
    }

    @Test
    void theBodyHasExactlyTheTwoFieldsVnpayReads() throws Exception {
        String body = mvc.perform(ipnRequest(ipn(txnRef, VnpayFixtures.AMOUNT))).andReturn().getResponse()
                .getContentAsString();

        assertThat(JSON.readTree(body).propertyNames()).containsExactlyInAnyOrder("RspCode", "Message");
    }

    @Test
    void aRepeatedIpnAnswers02() throws Exception {
        mvc.perform(ipnRequest(ipn(txnRef, VnpayFixtures.AMOUNT))).andExpect(status().isOk());

        mvc.perform(ipnRequest(ipn(txnRef, VnpayFixtures.AMOUNT))).andExpect(status().isOk())
                .andExpect(jsonPath("$.RspCode").value("02"))
                .andExpect(jsonPath("$.Message").value("Order already confirmed"));
    }

    @Test
    void anUnknownTxnRefAnswers01() throws Exception {
        mvc.perform(ipnRequest(ipn("KHONGCO", VnpayFixtures.AMOUNT))).andExpect(status().isOk())
                .andExpect(jsonPath("$.RspCode").value("01")).andExpect(jsonPath("$.Message").value("Order not found"));
    }

    @Test
    void aWrongAmountAnswers04() throws Exception {
        mvc.perform(ipnRequest(ipn(txnRef, VnpayFixtures.AMOUNT + 1))).andExpect(status().isOk())
                .andExpect(jsonPath("$.RspCode").value("04")).andExpect(jsonPath("$.Message").value("invalid amount"));
    }

    @Test
    void aWrongSignatureAnswers97() throws Exception {
        Map<String, String> params = new LinkedHashMap<>(ipn(txnRef, VnpayFixtures.AMOUNT));
        params.put("vnp_SecureHash", "0".repeat(128));

        mvc.perform(ipnRequest(params)).andExpect(status().isOk()).andExpect(jsonPath("$.RspCode").value("97"))
                .andExpect(jsonPath("$.Message").value("Invalid signature"));
        mvc.perform(get("/vnpay/ipn")).andExpect(status().isOk()).andExpect(jsonPath("$.RspCode").value("97"));
    }

    @Test
    void anInternalErrorAnswers99WithHttp200() throws Exception {
        // Lỗi nội bộ gây bằng trigger trên outbox: ghi sự kiện ném lỗi giữa lúc xử lý
        jdbc.execute("""
                CREATE OR REPLACE FUNCTION test_fail_outbox() RETURNS trigger AS $$
                BEGIN RAISE EXCEPTION 'loi co y cua test'; END $$ LANGUAGE plpgsql""");
        jdbc.execute("""
                CREATE CONSTRAINT TRIGGER test_fail_outbox_trg AFTER INSERT ON outbox_events
                DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION test_fail_outbox()""");
        try {
            mvc.perform(ipnRequest(ipn(txnRef, VnpayFixtures.AMOUNT))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.RspCode").value("99"))
                    .andExpect(jsonPath("$.Message").value("Unknown error"));
        } finally {
            jdbc.execute("DROP TRIGGER IF EXISTS test_fail_outbox_trg ON outbox_events");
            jdbc.execute("DROP FUNCTION IF EXISTS test_fail_outbox()");
        }
    }

    @Test
    void parametersAreReadAfterPercentDecoding() throws Exception {
        Map<String, String> params = new LinkedHashMap<>(ipn(txnRef, VnpayFixtures.AMOUNT));
        params.put("vnp_OrderInfo", "Thanh toán đơn #1 & thử + khoảng trắng");
        Map<String, String> signed = VnpayFixtures.signed(HASH_SECRET, params);

        mvc.perform(ipnRequest(signed)).andExpect(status().isOk()).andExpect(jsonPath("$.RspCode").value("00"));
    }

    @Test
    void theIpnIsPublicAndNeedsNoIdentityHeaders() throws Exception {
        mvc.perform(ipnRequest(ipn(txnRef, VnpayFixtures.AMOUNT)).header("X-User-Roles", "MERCHANT"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.RspCode").value("00"));
    }

    @Test
    void thereIsNoHandlerForTheReturnUrlAndItChangesNothing() throws Exception {
        Map<String, String> params = ipn(txnRef, VnpayFixtures.AMOUNT);
        MockHttpServletRequestBuilder request = get("/vnpay/return");
        params.forEach(request::param);

        mvc.perform(request).andExpect(status().isNotFound());

        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo("PENDING");
        assertThat(fixtures.transactionStatus(txnRef)).isEqualTo("PENDING");
        assertThat(fixtures.count("vnpay_ipn_logs")).isZero();
    }

    @Test
    void onlyGetIsSupportedForTheIpn() throws Exception {
        mvc.perform(post("/vnpay/ipn")).andExpect(status().isMethodNotAllowed());
        assertThat(fixtures.count("vnpay_ipn_logs")).isZero();
    }
}
