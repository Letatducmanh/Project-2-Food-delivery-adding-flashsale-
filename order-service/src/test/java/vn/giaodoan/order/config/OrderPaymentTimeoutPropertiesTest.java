package vn.giaodoan.order.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

/**
 * Hạn thanh toán X và hạn xác nhận Y (tasks.md T031; research.md D156, FR-101): {@code app.order.payment-timeout}
 * mặc định {@code 10m}; {@code app.order.confirm-timeout} mặc định {@code 7m} và đọc được từ biến môi trường
 * {@code ORDER_CONFIRM_TIMEOUT}; {@code ORDER_PAYMENT_TIMEOUT} cũng đổi được X; cả hai phải dương. Lớp mới, không sửa
 * {@link OrderPropertiesTest}.
 */
class OrderPaymentTimeoutPropertiesTest {

    private static OrderProperties bind(Map<String, String> source) {
        return new Binder(new MapConfigurationPropertySource(source)).bindOrCreate("app.order", OrderProperties.class);
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(PropertiesConfig.class);

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(OrderProperties.class)
    static class PropertiesConfig {
    }

    @Test
    void defaultsAreTenMinutesToPayAndSevenToConfirm() {
        OrderProperties properties = bind(Map.of());

        assertThat(properties.paymentTimeout()).isEqualTo(Duration.ofMinutes(10));
        assertThat(properties.confirmTimeout()).isEqualTo(Duration.ofMinutes(7));
    }

    @Test
    void applicationYmlGivesTheSameDefaults() {
        runner.run(context -> {
            OrderProperties properties = context.getBean(OrderProperties.class);

            assertThat(properties.paymentTimeout()).isEqualTo(Duration.ofMinutes(10));
            assertThat(properties.confirmTimeout()).isEqualTo(Duration.ofMinutes(7));
        });
    }

    @Test
    void theConfirmTimeoutCanBeSetByTheEnvironmentVariable() {
        runner.withSystemProperties("ORDER_CONFIRM_TIMEOUT=45s").run(context -> {
            assertThat(context.getBean(OrderProperties.class).confirmTimeout()).isEqualTo(Duration.ofSeconds(45));
            assertThat(context.getBean(OrderProperties.class).paymentTimeout()).isEqualTo(Duration.ofMinutes(10));
        });
    }

    @Test
    void thePaymentTimeoutCanBeSetByTheEnvironmentVariable() {
        runner.withSystemProperties("ORDER_PAYMENT_TIMEOUT=1m").run(context -> {
            assertThat(context.getBean(OrderProperties.class).paymentTimeout()).isEqualTo(Duration.ofMinutes(1));
            assertThat(context.getBean(OrderProperties.class).confirmTimeout()).isEqualTo(Duration.ofMinutes(7));
        });
    }

    @Test
    void bothCanBeSetByProperties() {
        OrderProperties properties = bind(Map.of("app.order.payment-timeout", "90s", "app.order.confirm-timeout", "2m"));

        assertThat(properties.paymentTimeout()).isEqualTo(Duration.ofSeconds(90));
        assertThat(properties.confirmTimeout()).isEqualTo(Duration.ofMinutes(2));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0s", "-1m"})
    void aPaymentTimeoutThatIsNotPositiveStopsTheBinding(String value) {
        assertThatThrownBy(() -> bind(Map.of("app.order.payment-timeout", value)))
                .isInstanceOf(BindException.class)
                .rootCause()
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("app.order.payment-timeout");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0s", "-1m"})
    void aConfirmTimeoutThatIsNotPositiveStopsTheBinding(String value) {
        assertThatThrownBy(() -> bind(Map.of("app.order.confirm-timeout", value)))
                .isInstanceOf(BindException.class)
                .rootCause()
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("app.order.confirm-timeout");
    }
}
