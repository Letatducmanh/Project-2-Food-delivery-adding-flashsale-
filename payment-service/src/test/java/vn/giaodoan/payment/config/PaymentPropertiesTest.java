package vn.giaodoan.payment.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.UUID;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

/**
 * Cấu hình {@code app.payment.*} (tính năng 011, FR-110, FR-111, research.md D146, D153; plan.md bảng "Cấu hình mới").
 * Không cần Docker: {@link ApplicationContextRunner} nạp {@code application.yml} thật của payment-service rồi ghi đè.
 * Khóa bí mật sinh ngẫu nhiên lúc chạy, không có hằng khóa nào trong mã test (SC-010).
 */
class PaymentPropertiesTest {

    private static final String NO_SECRET = "app.payment.vnpay.hash-secret=";
    private static final String NO_TMN = "app.payment.vnpay.tmn-code=";

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(PropertiesConfig.class);

    private ListAppender<ILoggingEvent> logs;
    private Logger propertiesLogger;

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties({PaymentProperties.class, RefundProperties.class})
    static class PropertiesConfig {
    }

    @BeforeEach
    void captureLogs() {
        propertiesLogger = (Logger) LoggerFactory.getLogger(PaymentProperties.class);
        logs = new ListAppender<>();
        logs.start();
        propertiesLogger.addAppender(logs);
    }

    @AfterEach
    void releaseLogs() {
        propertiesLogger.detachAppender(logs);
    }

    @Test
    void vnpayProviderWithoutTheHashSecretDoesNotStart() {
        runner.withPropertyValues("app.payment.provider=vnpay", "app.payment.vnpay.tmn-code=" + random(), NO_SECRET)
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void vnpayProviderWithoutTheTmnCodeDoesNotStart() {
        runner.withPropertyValues("app.payment.provider=vnpay", NO_TMN,
                "app.payment.vnpay.hash-secret=" + random()).run(context -> assertThat(context).hasFailed());
    }

    @Test
    void vnpayProviderWithBothSecretsStarts() {
        runner.withPropertyValues("app.payment.provider=vnpay", "app.payment.vnpay.tmn-code=" + random(),
                "app.payment.vnpay.hash-secret=" + random()).run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void theFailureMessageNamesThePropertyButNeverAValue() {
        String tmn = random();
        runner.withPropertyValues("app.payment.provider=vnpay", "app.payment.vnpay.tmn-code=" + tmn, NO_SECRET)
                .run(context -> {
                    assertThat(context).hasFailed();
                    String message = rootMessages(context.getStartupFailure());
                    assertThat(message).contains("hash-secret").doesNotContain(tmn);
                });
    }

    @Test
    void mockProviderWithoutTheHashSecretStillStartsAndLogsAWarning() {
        runner.withPropertyValues("app.payment.provider=mock", NO_SECRET).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(logs.list).anySatisfy(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.WARN);
                assertThat(event.getFormattedMessage()).contains("app.payment.vnpay.hash-secret");
            });
        });
    }

    @Test
    void mockProviderWithTheHashSecretLogsNoWarning() {
        runner.withPropertyValues("app.payment.provider=mock", "app.payment.vnpay.hash-secret=" + random())
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(logs.list).noneMatch(event -> event.getLevel() == Level.WARN);
                });
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1"})
    void maxAttemptsBelowOneDoesNotStart(String value) {
        runner.withPropertyValues("app.payment.refund.max-attempts=" + value)
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void maxAttemptsOfOneStarts() {
        runner.withPropertyValues("app.payment.refund.max-attempts=1")
                .run(context -> assertThat(context).hasNotFailed());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0s", "-5s"})
    void retryIntervalThatIsNotPositiveDoesNotStart(String value) {
        runner.withPropertyValues("app.payment.refund.retry-interval=" + value)
                .run(context -> assertThat(context).hasFailed());
    }

    @ParameterizedTest
    @ValueSource(strings = {"sweep-interval=0s", "batch-size=0", "connect-timeout=0s", "read-timeout=0s"})
    void theOtherRefundSettingsMustBePositive(String setting) {
        runner.withPropertyValues("app.payment.refund." + setting).run(context -> assertThat(context).hasFailed());
    }

    @Test
    void toStringHidesTheSecrets() {
        String tmn = random();
        String secret = random();
        runner.withPropertyValues("app.payment.vnpay.tmn-code=" + tmn, "app.payment.vnpay.hash-secret=" + secret)
                .run(context -> {
                    PaymentProperties properties = context.getBean(PaymentProperties.class);
                    assertThat(properties.toString()).doesNotContain(tmn).doesNotContain(secret);
                    assertThat(properties.vnpay().toString()).doesNotContain(tmn).doesNotContain(secret)
                            .contains("***");
                    // giá trị vẫn đọc được qua bộ truy cập, chỉ toString che
                    assertThat(properties.vnpay().hashSecret()).isEqualTo(secret);
                    assertThat(properties.vnpay().tmnCode()).isEqualTo(tmn);
                });
    }

    @Test
    void defaultsFollowThePlanTable() {
        runner.withPropertyValues(NO_SECRET, NO_TMN).run(context -> {
            PaymentProperties payment = context.getBean(PaymentProperties.class);
            RefundProperties refund = context.getBean(RefundProperties.class);

            assertThat(payment.provider()).isEqualTo(PaymentProperties.Provider.MOCK);
            assertThat(payment.link().retryAfter()).isEqualTo(Duration.ofSeconds(2));
            assertThat(refund.maxAttempts()).isEqualTo(5);
            assertThat(refund.retryInterval()).isEqualTo(Duration.ofSeconds(30));
            assertThat(refund.sweepInterval()).isEqualTo(Duration.ofSeconds(5));
            assertThat(refund.batchSize()).isEqualTo(20);
            assertThat(refund.connectTimeout()).isEqualTo(Duration.ofSeconds(3));
            assertThat(refund.readTimeout()).isEqualTo(Duration.ofSeconds(10));
        });
    }

    private static String random() {
        return UUID.randomUUID().toString();
    }

    private static String rootMessages(Throwable failure) {
        StringBuilder all = new StringBuilder();
        for (Throwable t = failure; t != null; t = t.getCause()) {
            all.append(t.getMessage()).append('\n');
        }
        return all.toString();
    }
}
