package vn.giaodoan.flashsale.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import vn.giaodoan.flashsale.config.OutboxProperties;

/**
 * {@code app.outbox.publisher.*} (tính năng 014, T073; FR-401): đúng mặc định của contracts/config-delta.md, và giá trị sai
 * làm service không khởi động.
 */
class OutboxPropertiesTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(PropertiesConfig.class);

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(OutboxProperties.class)
    static class PropertiesConfig {
    }

    @Test
    void theDefaultsAreTheAgreedValues() {
        runner.run(context -> assertThat(context.getBean(OutboxProperties.class)).isEqualTo(
                new OutboxProperties(true, Duration.ofSeconds(1), 50, 10, Duration.ofSeconds(60))));
    }

    @ParameterizedTest
    @CsvSource({"interval,0s", "interval,-1s", "batch-size,0", "batch-size,501", "max-retries,0",
            "held-log-interval,0s", "held-log-interval,-5s"})
    void aWrongValueStopsTheServiceFromStarting(String key, String value) {
        runner.withPropertyValues("app.outbox.publisher." + key + "=" + value).run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasRootCauseInstanceOf(IllegalArgumentException.class)
                    .rootCause().hasMessageContaining("app.outbox.publisher." + key);
        });
    }
}
