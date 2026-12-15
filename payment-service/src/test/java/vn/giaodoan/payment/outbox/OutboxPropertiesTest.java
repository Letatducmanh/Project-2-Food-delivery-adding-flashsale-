package vn.giaodoan.payment.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

/**
 * Thời gian chờ xác nhận của bộ phát outbox lấy từ cấu hình {@code app.outbox.publisher.ack-wait} (FR-112, tasks.md T143):
 * mặc định 15 giây (không đổi hành vi cũ); giá trị không dương làm service không khởi động.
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
    void ackWaitDefaultsToFifteenSeconds() {
        runner.run(context -> assertThat(context.getBean(OutboxProperties.class).ackWait())
                .isEqualTo(Duration.ofSeconds(15)));
    }

    @Test
    void ackWaitCanBeChangedByConfiguration() {
        runner.withPropertyValues("app.outbox.publisher.ack-wait=2s")
                .run(context -> assertThat(context.getBean(OutboxProperties.class).ackWait())
                        .isEqualTo(Duration.ofSeconds(2)));
    }

    @Test
    void aZeroAckWaitStopsTheServiceFromStarting() {
        runner.withPropertyValues("app.outbox.publisher.ack-wait=0s").run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasRootCauseInstanceOf(IllegalArgumentException.class)
                    .rootCause().hasMessageContaining("app.outbox.publisher.ack-wait");
        });
    }

    @Test
    void aNegativeAckWaitStopsTheServiceFromStarting() {
        runner.withPropertyValues("app.outbox.publisher.ack-wait=-5s").run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasRootCauseInstanceOf(IllegalArgumentException.class)
                    .rootCause().hasMessageContaining("app.outbox.publisher.ack-wait");
        });
    }
}
