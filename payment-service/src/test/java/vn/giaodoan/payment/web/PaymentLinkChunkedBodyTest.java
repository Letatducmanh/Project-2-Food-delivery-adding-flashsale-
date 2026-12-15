package vn.giaodoan.payment.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublisher;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.VnpayFixtures;
import vn.giaodoan.payment.support.VnpayIntegrationTest;

/**
 * {@code POST /payments/orders/{id}/payment-link} trên máy chủ web thật (cổng ngẫu nhiên), để kiểm đúng khung truyền mà
 * MockMvc không mô phỏng: Gateway chuyển POST không thân thành {@code Transfer-Encoding: chunked} rỗng và payment-service
 * từng trả {@code 415} (smoke-011 V2, lần chạy thật đầu tiên). "Có thân" nghĩa là có byte thật (contracts/payment-api.md
 * mục 1, 2). Không in thân phản hồi: thân {@code 201} có {@code paymentUrl}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "management.server.port=0")
class PaymentLinkChunkedBodyTest extends VnpayIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-09T08:00:00Z");
    private static final Instant DEADLINE = Instant.parse("2026-12-09T08:10:00Z");

    @Value("${local.server.port}")
    int port;

    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
    private VnpayFixtures fixtures;
    private long orderId;

    @BeforeEach
    void setUp() {
        fixtures = new VnpayFixtures(jdbc);
        orderId = OrderEvents.newOrderId();
        clock.setInstant(NOW);
        fixtures.payment(orderId, "PENDING", DEADLINE);
    }

    private int post(BodyPublisher body, String contentType) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(
                URI.create("http://localhost:" + port + "/payments/orders/" + orderId + "/payment-link"))
                .header("X-User-Id", Long.toString(OrderEvents.CUSTOMER_ID)).header("X-User-Roles", "CUSTOMER");
        if (contentType != null) {
            request.header("Content-Type", contentType);
        }
        return http.send(request.POST(body).build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    /** Thân có độ dài không biết trước: máy khách gửi {@code Transfer-Encoding: chunked}. */
    private static BodyPublisher chunked(byte[] bytes) {
        return BodyPublishers.ofInputStream(() -> (InputStream) new ByteArrayInputStream(bytes));
    }

    @Test
    void anEmptyChunkedPostWithoutAContentTypeIs201() throws Exception {
        assertThat(post(chunked(new byte[0]), null)).isEqualTo(201);
    }

    @Test
    void anEmptyPostWithContentLengthZeroIs201() throws Exception {
        assertThat(post(BodyPublishers.noBody(), null)).isEqualTo(201);
    }

    @Test
    void aChunkedPostWithRealBytesButNoJsonContentTypeIs415() throws Exception {
        byte[] bytes = "khong phai json".getBytes(StandardCharsets.UTF_8);

        assertThat(post(chunked(bytes), null)).isEqualTo(415);
        assertThat(post(chunked(bytes), "text/plain")).isEqualTo(415);
        assertThat(fixtures.count("payment_transactions")).isZero();
    }

    @Test
    void aPostWithContentLengthAndNoJsonContentTypeIs415() throws Exception {
        assertThat(post(BodyPublishers.ofString("khong phai json"), null)).isEqualTo(415);
        assertThat(fixtures.count("payment_transactions")).isZero();
    }

    @Test
    void aJsonBodyIsAcceptedChunkedOrNot() throws Exception {
        assertThat(post(chunked("{}".getBytes(StandardCharsets.UTF_8)), "application/json")).isEqualTo(201);
        assertThat(post(BodyPublishers.ofString("{}"), "application/json")).isEqualTo(201);
    }
}
