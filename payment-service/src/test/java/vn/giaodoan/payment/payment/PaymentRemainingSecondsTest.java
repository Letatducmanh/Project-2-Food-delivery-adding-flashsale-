package vn.giaodoan.payment.payment;

import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.VnpayFixtures;
import vn.giaodoan.payment.support.VnpayIntegrationTest;

/**
 * Trường {@code paymentRemainingSeconds} của {@code GET /payments/orders/{orderId}} (tính năng 012, FR-572, research.md D166;
 * {@code contracts/payment-api-delta.md} mục 1): số giây còn lại đến {@code paymentDeadline} theo giờ máy chủ, cắt phần lẻ,
 * {@code 0} khi đến hạn hoặc quá hạn, {@code null} khi không còn chờ thanh toán hoặc là đơn COD; thân {@code PREPARING}
 * không có trường này.
 */
class PaymentRemainingSecondsTest extends VnpayIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-16T08:00:00Z");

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

    private ResultActions read(long id) throws Exception {
        return mvc.perform(get("/payments/orders/{id}", id).header("X-User-Id", Long.toString(OrderEvents.CUSTOMER_ID))
                .header("X-User-Roles", "CUSTOMER")).andExpect(status().isOk());
    }

    @Test
    void aPendingVnpayPaymentWith600SecondsLeftReports600() throws Exception {
        fixtures.payment(orderId, "PENDING", NOW.plusSeconds(600));

        read(orderId).andExpect(jsonPath("$.paymentRemainingSeconds").value(600));
    }

    @Test
    void theFractionOfASecondIsTruncatedNotRounded() throws Exception {
        fixtures.payment(orderId, "PENDING", NOW.plusMillis(599_900));

        read(orderId).andExpect(jsonPath("$.paymentRemainingSeconds").value(599));
    }

    @Test
    void oneSecondLeftReportsOne() throws Exception {
        fixtures.payment(orderId, "PENDING", NOW.plusSeconds(1));

        read(orderId).andExpect(jsonPath("$.paymentRemainingSeconds").value(1));
    }

    @Test
    void exactlyAtTheDeadlineReportsZero() throws Exception {
        fixtures.payment(orderId, "PENDING", NOW);

        read(orderId).andExpect(jsonPath("$.paymentRemainingSeconds").value(0));
    }

    @Test
    void pastTheDeadlineReportsZeroNeverNegative() throws Exception {
        fixtures.payment(orderId, "PENDING", NOW.minusSeconds(45));

        read(orderId).andExpect(jsonPath("$.paymentRemainingSeconds").value(0));
    }

    @Test
    void theValueFollowsTheServerClock() throws Exception {
        fixtures.payment(orderId, "PENDING", NOW.plusSeconds(600));
        clock.setInstant(NOW.plusSeconds(250));

        read(orderId).andExpect(jsonPath("$.paymentRemainingSeconds").value(350));
    }

    @ParameterizedTest(name = "trạng thái {0} → paymentRemainingSeconds = null (trường có mặt)")
    @ValueSource(strings = {"PAID", "FAILED", "CANCELLED", "REFUNDED"})
    void aPaymentThatIsNoLongerWaitingReportsNullButKeepsTheField(String paymentStatus) throws Exception {
        fixtures.payment(orderId, paymentStatus, NOW.plusSeconds(600));

        read(orderId).andExpect(jsonPath("$", hasKey("paymentRemainingSeconds")))
                .andExpect(jsonPath("$.paymentRemainingSeconds", nullValue()));
    }

    @Test
    void aCodPaymentReportsNullButKeepsTheField() throws Exception {
        fixtures.payment(orderId, OrderEvents.CUSTOMER_ID, "COD", "PENDING", null);

        read(orderId).andExpect(jsonPath("$", hasKey("paymentRemainingSeconds")))
                .andExpect(jsonPath("$.paymentRemainingSeconds", nullValue()));
    }

    @Test
    void thePreparingBodyHasNoRemainingSecondsField() throws Exception {
        read(orderId).andExpect(jsonPath("$.paymentStatus").value("PREPARING"))
                .andExpect(jsonPath("$", not(hasKey("paymentRemainingSeconds"))));
    }

    @Test
    void everyOldFieldOfTheContractIsStillThere() throws Exception {
        long paymentId = fixtures.payment(orderId, "PENDING", NOW.plusSeconds(600));
        fixtures.transaction(paymentId, "PENDING", NOW.minusSeconds(30));

        read(orderId).andExpect(jsonPath("$.orderId").value(orderId)).andExpect(jsonPath("$.orderCode").isNotEmpty())
                .andExpect(jsonPath("$.method").value("VNPAY")).andExpect(jsonPath("$.amount").value(VnpayFixtures.AMOUNT))
                .andExpect(jsonPath("$.paymentStatus").value("PENDING"))
                .andExpect(jsonPath("$.paymentDeadline").value("2026-12-16T08:10:00Z"))
                .andExpect(jsonPath("$", hasKey("paidAt"))).andExpect(jsonPath("$", hasKey("refundedAt")))
                .andExpect(jsonPath("$.latestTransaction.status").value("PENDING"))
                .andExpect(jsonPath("$", hasKey("refund")));
    }
}
