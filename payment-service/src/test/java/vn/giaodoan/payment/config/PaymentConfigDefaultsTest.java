package vn.giaodoan.payment.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

/**
 * Mặc định và khả năng đổi bằng biến môi trường của các địa chỉ cổng thanh toán (FR-112, research.md D145, D146). Biến
 * môi trường giả lập bằng thuộc tính hệ thống cùng tên (placeholder {@code ${VNPAY_URL:...}} đọc cả hai nguồn).
 */
class PaymentConfigDefaultsTest {

    // Địa chỉ cổng thanh toán chỉ được viết ở application.yml; tên miền ghép từ hai nửa để chính tệp này không chứa nó
    private static final String SANDBOX_HOST = "sandbox." + "vnpayment.vn";

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(PropertiesConfig.class);

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties({PaymentProperties.class, RefundProperties.class})
    static class PropertiesConfig {
    }

    @Test
    void defaultsAreTheSandboxAddressesOfTheDocumentation() {
        runner.run(context -> {
            PaymentProperties.Vnpay vnpay = context.getBean(PaymentProperties.class).vnpay();

            assertThat(vnpay.returnUrl()).isEqualTo("http://localhost:5173/thanh-toan/ket-qua");
            assertThat(vnpay.payUrl()).isEqualTo("https://sandbox.vnpayment.vn/paymentv2/vpcpay.html");
            assertThat(vnpay.apiUrl()).isEqualTo("https://sandbox.vnpayment.vn/merchant_webapi/api/transaction");
            assertThat(vnpay.serverIp()).isEqualTo("127.0.0.1");
            assertThat(vnpay.orderType()).isEqualTo("other");
            assertThat(context.getBean(PaymentProperties.class).mock().payUrl())
                    .isEqualTo("https://mock.vnpay.invalid/paymentv2/vpcpay.html");
        });
    }

    @Test
    void oneApiAddressServesBothTheRefundAndTheQueryCalls() {
        // D145, D146: refund và querydr cùng POST api-url; không có thuộc tính thứ hai cho địa chỉ truy vấn
        runner.run(context -> {
            assertThat(context.getEnvironment().containsProperty("app.payment.vnpay.api-url")).isTrue();
            assertThat(context.getEnvironment().containsProperty("app.payment.vnpay.query-url")).isFalse();
            assertThat(context.getEnvironment().containsProperty("app.payment.vnpay.refund-url")).isFalse();
        });
    }

    @Test
    void everyAddressCanBeChangedByAnEnvironmentVariable() {
        runner.withSystemProperties("VNPAY_RETURN_URL=http://example.test/return", "VNPAY_URL=http://example.test/pay",
                "VNPAY_API_URL=http://example.test/api", "VNPAY_SERVER_IP=10.1.2.3").run(context -> {
                    PaymentProperties.Vnpay vnpay = context.getBean(PaymentProperties.class).vnpay();

                    assertThat(vnpay.returnUrl()).isEqualTo("http://example.test/return");
                    assertThat(vnpay.payUrl()).isEqualTo("http://example.test/pay");
                    assertThat(vnpay.apiUrl()).isEqualTo("http://example.test/api");
                    assertThat(vnpay.serverIp()).isEqualTo("10.1.2.3");
                });
    }

    /** Tính năng 012 (D165, D185): địa chỉ gốc của liên kết Mock đổi được bằng biến môi trường, mặc định không đổi. */
    @Test
    void theMockPayUrlCanBeChangedByAnEnvironmentVariable() {
        runner.withSystemProperties("PAYMENT_MOCK_PAY_URL=http://example.test/mock").run(context -> assertThat(
                context.getBean(PaymentProperties.class).mock().payUrl()).isEqualTo("http://example.test/mock"));
    }

    @Test
    void everyAddressCanBeChangedByAProperty() {
        runner.withPropertyValues("app.payment.vnpay.return-url=http://example.test/r",
                "app.payment.vnpay.pay-url=http://example.test/p", "app.payment.vnpay.api-url=http://example.test/a",
                "app.payment.vnpay.server-ip=10.9.8.7", "app.payment.mock.pay-url=http://example.test/m")
                .run(context -> {
                    PaymentProperties payment = context.getBean(PaymentProperties.class);

                    assertThat(payment.vnpay().returnUrl()).isEqualTo("http://example.test/r");
                    assertThat(payment.vnpay().payUrl()).isEqualTo("http://example.test/p");
                    assertThat(payment.vnpay().apiUrl()).isEqualTo("http://example.test/a");
                    assertThat(payment.vnpay().serverIp()).isEqualTo("10.9.8.7");
                    assertThat(payment.mock().payUrl()).isEqualTo("http://example.test/m");
                });
    }

    @Test
    void thePaymentGatewayHostIsWrittenOnlyInApplicationYml() throws IOException {
        Path source = Paths.get("src", "main");
        List<String> filesWithTheHost;
        try (Stream<Path> files = Files.walk(source)) {
            filesWithTheHost = files.filter(Files::isRegularFile).filter(file -> contains(file, SANDBOX_HOST))
                    .map(file -> source.relativize(file).toString().replace('\\', '/')).toList();
        }

        assertThat(filesWithTheHost).containsExactly("resources/application.yml");
    }

    private static boolean contains(Path file, String text) {
        try {
            return Files.readString(file).contains(text);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
