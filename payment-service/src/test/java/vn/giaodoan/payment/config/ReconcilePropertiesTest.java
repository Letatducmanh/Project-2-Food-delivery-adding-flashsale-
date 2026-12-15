package vn.giaodoan.payment.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

/**
 * {@code app.payment.reconcile.*} (củng cố sau 011, việc 2): mặc định đúng các giá trị đã chốt; giá trị sai thì service không
 * khởi động.
 */
class ReconcilePropertiesTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(PropertiesConfig.class);

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(ReconcileProperties.class)
    static class PropertiesConfig {
    }

    @Test
    void defaultsAreSixtySecondsBatchOfTwentyGraceFiveMinutesTenAttemptsFiveMinutesApart() {
        // enabled không kiểm ở đây: surefire đặt app.payment.reconcile.enabled=false cho mọi test; mặc định bật được kiểm ở
        // PaymentReconcileSchedulerTest (matchIfMissing) và application.yml
        runner.run(context -> {
            ReconcileProperties properties = context.getBean(ReconcileProperties.class);

            assertThat(properties.interval()).isEqualTo(Duration.ofSeconds(60));
            assertThat(properties.batchSize()).isEqualTo(20);
            assertThat(properties.grace()).isEqualTo(Duration.ofMinutes(5));
            assertThat(properties.maxAttempts()).isEqualTo(10);
            assertThat(properties.minGap()).isEqualTo(Duration.ofMinutes(5));
        });
    }

    @Test
    void valuesCanBeChangedByConfiguration() {
        runner.withPropertyValues("app.payment.reconcile.enabled=false", "app.payment.reconcile.interval=30s",
                "app.payment.reconcile.batch-size=5", "app.payment.reconcile.grace=2m",
                "app.payment.reconcile.max-attempts=3", "app.payment.reconcile.min-gap=1m").run(context -> {
                    ReconcileProperties properties = context.getBean(ReconcileProperties.class);

                    assertThat(properties.enabled()).isFalse();
                    assertThat(properties.interval()).isEqualTo(Duration.ofSeconds(30));
                    assertThat(properties.batchSize()).isEqualTo(5);
                    assertThat(properties.grace()).isEqualTo(Duration.ofMinutes(2));
                    assertThat(properties.maxAttempts()).isEqualTo(3);
                    assertThat(properties.minGap()).isEqualTo(Duration.ofMinutes(1));
                });
    }

    @ParameterizedTest
    @ValueSource(strings = {"interval=0s", "interval=-1s", "batch-size=0", "batch-size=-3", "grace=-1s", "max-attempts=0",
            "min-gap=-1s"})
    void aWrongValueStopsTheServiceFromStarting(String setting) {
        String name = "app.payment.reconcile." + setting.substring(0, setting.indexOf('='));
        runner.withPropertyValues("app.payment.reconcile." + setting).run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).rootCause().isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining(name);
        });
    }

    @Test
    void aZeroGraceAndAZeroMinGapAreAllowed() {
        runner.withPropertyValues("app.payment.reconcile.grace=0s", "app.payment.reconcile.min-gap=0s")
                .run(context -> assertThat(context).hasNotFailed());
    }
}
