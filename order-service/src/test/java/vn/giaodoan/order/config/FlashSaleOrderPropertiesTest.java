package vn.giaodoan.order.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

/**
 * Cấu hình {@code app.flashsale-order.*} (tính năng 015, T003; research.md D226, D242; contracts/config-delta.md mục 1):
 * mặc định, biến môi trường, và giá trị sai thì không khởi động, gồm ràng buộc W + I ≤ 15 giây.
 */
class FlashSaleOrderPropertiesTest {

    private static final String PREFIX = "app.flashsale-order.";

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(PropertiesConfig.class);

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(FlashSaleOrderProperties.class)
    static class PropertiesConfig {
    }

    private static FlashSaleOrderProperties bind(Map<String, String> source) {
        return new Binder(new MapConfigurationPropertySource(source))
                .bindOrCreate("app.flashsale-order", FlashSaleOrderProperties.class);
    }

    private static void assertDefaults(FlashSaleOrderProperties properties) {
        assertThat(properties.consumer().dependencyRetryInterval()).isEqualTo(Duration.ofSeconds(3));
        assertThat(properties.consumer().concurrency()).isEqualTo(3);
        assertThat(properties.consumer().maxPollRecords()).isEqualTo(20);
        assertThat(properties.write().lockTimeout()).isEqualTo(Duration.ofSeconds(3));
        assertThat(properties.write().statementTimeout()).isEqualTo(Duration.ofSeconds(5));
        assertThat(properties.write().idleTimeout()).isEqualTo(Duration.ofSeconds(5));
        assertThat(properties.write().maxDuration()).isEqualTo(Duration.ofSeconds(10));
        assertThat(properties.lookupMaxIds()).isEqualTo(50);
    }

    @Test
    void theDefaultsWithoutAnyConfiguration() {
        assertDefaults(bind(Map.of()));
    }

    @Test
    void applicationYmlGivesTheSameDefaults() {
        runner.run(context -> {
            assertDefaults(context.getBean(FlashSaleOrderProperties.class));
            assertThat(context.getEnvironment().getProperty(PREFIX + "consumer.dependency-retry-interval"))
                    .as("application.yml phải khai báo khóa này").isEqualTo("3s");
        });
    }

    @Test
    void theRetryIntervalCanBeSetByTheEnvironmentVariable() {
        runner.withSystemProperties("ORDER_FS_RETRY_INTERVAL=7s").run(context -> assertThat(
                context.getBean(FlashSaleOrderProperties.class).consumer().dependencyRetryInterval())
                        .isEqualTo(Duration.ofSeconds(7)));
    }

    @ParameterizedTest
    @CsvSource({
            "consumer.dependency-retry-interval, 0s",
            "consumer.dependency-retry-interval, -1s",
            "consumer.concurrency, 0",
            "consumer.max-poll-records, 0",
            "write.lock-timeout, 0s",
            "write.statement-timeout, -1s",
            "write.idle-timeout, 0s",
            "write.max-duration, 0s",
            "lookup-max-ids, 0",
            "lookup-max-ids, 101"})
    void anInvalidValueStopsTheBindingAndNamesTheKey(String key, String value) {
        assertThatThrownBy(() -> bind(Map.of(PREFIX + key, value)))
                .isInstanceOf(BindException.class)
                .rootCause()
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(PREFIX + key);
    }

    @Test
    void theWriteBudgetPlusTheIdleTimeoutMustNotExceedFifteenSeconds() {
        FlashSaleOrderProperties atTheLimit = bind(Map.of(PREFIX + "write.max-duration", "10s",
                PREFIX + "write.idle-timeout", "5s"));
        assertThat(atTheLimit.write().maxDuration()).isEqualTo(Duration.ofSeconds(10));
        assertThatThrownBy(() -> bind(Map.of(PREFIX + "write.max-duration", "10001ms")))
                .isInstanceOf(BindException.class)
                .rootCause()
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("15");
        assertThatThrownBy(() -> bind(Map.of(PREFIX + "write.idle-timeout", "6s")))
                .isInstanceOf(BindException.class)
                .rootCause()
                .hasMessageContaining("15");
    }
}
