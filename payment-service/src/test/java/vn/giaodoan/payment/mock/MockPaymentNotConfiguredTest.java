package vn.giaodoan.payment.mock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.PaymentIntegrationTest;
import vn.giaodoan.payment.support.VnpayFixtures;

/**
 * Thiếu khóa ký thì đường Mock trả {@code 503 PAYMENT_NOT_CONFIGURED} (contracts/payment-api-delta.md mục 2, T015). Lớp này
 * dùng {@link PaymentIntegrationTest} (chế độ {@code mock} mặc định) và đặt khóa ký rỗng bằng {@code @TestPropertySource}
 * (thắng biến môi trường {@code VNPAY_HASH_SECRET} của máy chạy test, nên kết quả không phụ thuộc máy). Không dùng
 * {@code VnpayIntegrationTest} vì khóa của lớp đó đến từ {@code @DynamicPropertySource} nên không ghi đè được.
 */
@TestPropertySource(properties = "app.payment.vnpay.hash-secret=")
class MockPaymentNotConfiguredTest extends PaymentIntegrationTest {

    @Autowired
    WebApplicationContext context;

    @Test
    void withoutTheSigningKeyTheAnswerIs503AndNothingChanges() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).build();
        VnpayFixtures fixtures = new VnpayFixtures(jdbc);
        long orderId = OrderEvents.newOrderId();
        Instant now = Instant.now();
        long paymentId = fixtures.payment(orderId, "PENDING", now.plusSeconds(600));
        fixtures.transaction(paymentId, "PENDING", now.minusSeconds(30));

        mvc.perform(post("/payments/orders/{id}/mock-result", orderId)
                .header("X-User-Id", Long.toString(OrderEvents.CUSTOMER_ID)).header("X-User-Roles", "CUSTOMER")
                .contentType(MediaType.APPLICATION_JSON).content("{\"outcome\":\"SUCCESS\"}"))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("PAYMENT_NOT_CONFIGURED"));

        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo("PENDING");
        assertThat(fixtures.count("vnpay_ipn_logs")).isZero();
        assertThat(fixtures.count("outbox_events")).isZero();
    }
}
