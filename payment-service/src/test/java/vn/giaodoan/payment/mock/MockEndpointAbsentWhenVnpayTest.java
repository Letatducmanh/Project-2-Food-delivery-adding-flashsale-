package vn.giaodoan.payment.mock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import vn.giaodoan.payment.gateway.MockPaymentGateway;
import vn.giaodoan.payment.gateway.VnpayPaymentGateway;
import vn.giaodoan.payment.payment.PaymentController;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.VnpayFixtures;
import vn.giaodoan.payment.support.VnpayIntegrationTest;

/**
 * Ở chế độ {@code PAYMENT_PROVIDER=vnpay} đường Mock không tồn tại (tính năng 012, SC-011, research.md D162):
 * {@code POST /payments/orders/{orderId}/mock-result} trả {@code 404 NOT_FOUND}, ngữ cảnh không có
 * {@code MockPaymentController} lẫn {@code MockPaymentService}; đường {@code payment-link} vẫn hoạt động.
 */
class MockEndpointAbsentWhenVnpayTest extends VnpayIntegrationTest {

    @DynamicPropertySource
    static void vnpayMode(DynamicPropertyRegistry registry) {
        registry.add("app.payment.provider", () -> "vnpay");
    }

    @Autowired
    WebApplicationContext context;

    @Autowired
    ApplicationContext applicationContext;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void theMockEndpointAnswers404NotFoundForAValidCustomer() throws Exception {
        long orderId = OrderEvents.newOrderId();
        long paymentId = new VnpayFixtures(jdbc).payment(orderId, "PENDING",
                java.time.Instant.now().plusSeconds(600));

        mvc.perform(post("/payments/orders/{id}/mock-result", orderId)
                .header("X-User-Id", Long.toString(OrderEvents.CUSTOMER_ID)).header("X-User-Roles", "CUSTOMER")
                .contentType(MediaType.APPLICATION_JSON).content("{\"outcome\":\"SUCCESS\"}"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));

        assertThat(new VnpayFixtures(jdbc).paymentStatus(paymentId)).isEqualTo("PENDING");
    }

    @Test
    void theContextHasNeitherTheMockControllerNorTheMockService() {
        assertThat(applicationContext.getBeansOfType(MockPaymentController.class)).isEmpty();
        assertThat(applicationContext.getBeansOfType(MockPaymentService.class)).isEmpty();
        assertThat(applicationContext.getBeansOfType(MockPaymentGateway.class)).isEmpty();
        assertThat(applicationContext.getBeansOfType(VnpayPaymentGateway.class)).hasSize(1);
    }

    @Test
    void thePaymentLinkControllerIsStillThere() {
        assertThat(applicationContext.getBeansOfType(PaymentController.class)).hasSize(1);
    }
}
