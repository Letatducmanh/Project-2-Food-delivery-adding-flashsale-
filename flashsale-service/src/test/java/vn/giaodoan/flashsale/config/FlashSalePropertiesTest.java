package vn.giaodoan.flashsale.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

/**
 * Thuộc tính {@code app.flashsale.*} (tasks.md T008; research.md D191, D194, D200, D204; FR-301): giá trị đã chốt là mặc
 * định, giá trị sai làm ngữ cảnh không khởi động, đổi được bằng biến môi trường.
 */
class FlashSalePropertiesTest {

    private static FlashSaleProperties bind(Map<String, String> source) {
        return new Binder(new MapConfigurationPropertySource(source)).bindOrCreate("app.flashsale",
                FlashSaleProperties.class);
    }

    /** Nạp application.yml thật rồi giải biến môi trường như Spring Boot, để kiểm giá trị mặc định đã chốt. */
    private static FlashSaleProperties bindApplicationYml(Map<String, Object> environmentVariables) throws IOException {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("test-env", environmentVariables));
        for (PropertySource<?> source : new YamlPropertySourceLoader().load("application",
                new ClassPathResource("application.yml"))) {
            environment.getPropertySources().addLast(source);
        }
        return Binder.get(environment).bindOrCreate("app.flashsale", FlashSaleProperties.class);
    }

    @Test
    void hardCodedDefaultsAreTheValuesTheStudentApproved() {
        FlashSaleProperties properties = bind(Map.of());

        assertThat(properties.lifecycle().enabled()).isTrue();
        assertThat(properties.lifecycle().interval()).isEqualTo(Duration.ofSeconds(5));
        assertThat(properties.lifecycle().preloadWindow()).isEqualTo(Duration.ofMinutes(5));
        assertThat(properties.lifecycle().batchSize()).isEqualTo(20);
        assertThat(properties.lifecycle().lookupBatchSize()).isEqualTo(31);
        assertThat(properties.lifecycle().keyTtlAfterEnd()).isEqualTo(Duration.ofDays(1));
        assertThat(properties.publicView().scheduledLimit()).isEqualTo(10);
        assertThat(properties.paging().defaultSize()).isEqualTo(20);
        assertThat(properties.paging().maxSize()).isEqualTo(100);
    }

    @Test
    void applicationYmlCarriesTheSameDefaults() throws IOException {
        FlashSaleProperties properties = bindApplicationYml(Map.of());

        assertThat(properties.lifecycle().enabled()).isTrue();
        assertThat(properties.lifecycle().interval()).isEqualTo(Duration.ofSeconds(5));
        assertThat(properties.lifecycle().preloadWindow()).isEqualTo(Duration.ofMinutes(5));
        assertThat(properties.lifecycle().batchSize()).isEqualTo(20);
        assertThat(properties.lifecycle().lookupBatchSize()).isEqualTo(31);
        assertThat(properties.lifecycle().keyTtlAfterEnd()).isEqualTo(Duration.ofDays(1));
        assertThat(properties.publicView().scheduledLimit()).isEqualTo(10);
        assertThat(properties.paging().defaultSize()).isEqualTo(20);
        assertThat(properties.paging().maxSize()).isEqualTo(100);
    }

    @Test
    void environmentVariablesOverrideIntervalAndPreloadWindow() throws IOException {
        FlashSaleProperties properties = bindApplicationYml(
                Map.of("FLASHSALE_LIFECYCLE_INTERVAL", "10s", "FLASHSALE_PRELOAD_WINDOW", "10m"));

        assertThat(properties.lifecycle().interval()).isEqualTo(Duration.ofSeconds(10));
        assertThat(properties.lifecycle().preloadWindow()).isEqualTo(Duration.ofMinutes(10));
    }

    @Test
    void configuredValuesAreBound() {
        FlashSaleProperties properties = bind(Map.of(
                "app.flashsale.lifecycle.enabled", "false",
                "app.flashsale.lifecycle.interval", "200ms",
                "app.flashsale.lifecycle.preload-window", "90s",
                "app.flashsale.lifecycle.batch-size", "2",
                "app.flashsale.lifecycle.lookup-batch-size", "5",
                "app.flashsale.lifecycle.key-ttl-after-end", "2d",
                "app.flashsale.public.scheduled-limit", "3",
                "app.flashsale.paging.default-size", "5",
                "app.flashsale.paging.max-size", "50"));

        assertThat(properties.lifecycle().enabled()).isFalse();
        assertThat(properties.lifecycle().interval()).isEqualTo(Duration.ofMillis(200));
        assertThat(properties.lifecycle().preloadWindow()).isEqualTo(Duration.ofSeconds(90));
        assertThat(properties.lifecycle().batchSize()).isEqualTo(2);
        assertThat(properties.lifecycle().lookupBatchSize()).isEqualTo(5);
        assertThat(properties.lifecycle().keyTtlAfterEnd()).isEqualTo(Duration.ofDays(2));
        assertThat(properties.publicView().scheduledLimit()).isEqualTo(3);
        assertThat(properties.paging().defaultSize()).isEqualTo(5);
        assertThat(properties.paging().maxSize()).isEqualTo(50);
    }

    @ParameterizedTest
    @CsvSource({
            "app.flashsale.lifecycle.interval, 0s",
            "app.flashsale.lifecycle.interval, -1s",
            "app.flashsale.lifecycle.preload-window, 0s",
            "app.flashsale.lifecycle.preload-window, -5m",
            "app.flashsale.lifecycle.key-ttl-after-end, 0s",
            "app.flashsale.lifecycle.key-ttl-after-end, -1d",
            "app.flashsale.lifecycle.batch-size, 0",
            "app.flashsale.lifecycle.batch-size, -3",
            "app.flashsale.lifecycle.lookup-batch-size, 0",
            "app.flashsale.lifecycle.lookup-batch-size, 32",
            "app.flashsale.public.scheduled-limit, 0",
            "app.flashsale.public.scheduled-limit, 51",
            "app.flashsale.paging.default-size, 0",
            "app.flashsale.paging.max-size, 0",
    })
    void anInvalidValueStopsTheBinding(String key, String value) {
        assertThatThrownBy(() -> bind(Map.of(key, value)))
                .isInstanceOf(BindException.class)
                .rootCause()
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(key.substring("app.flashsale.".length()));
    }

    @Test
    void aDefaultPageSizeAboveTheMaximumStopsTheBinding() {
        assertThatThrownBy(() -> bind(Map.of(
                "app.flashsale.paging.default-size", "30", "app.flashsale.paging.max-size", "20")))
                .isInstanceOf(BindException.class)
                .rootCause()
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("paging.default-size");
    }

    @Test
    void theLookupBatchSizeAtTheContractLimitOfThirtyOneIsAccepted() {
        assertThat(bind(Map.of("app.flashsale.lifecycle.lookup-batch-size", "31")).lifecycle().lookupBatchSize())
                .isEqualTo(31);
        assertThat(bind(Map.of("app.flashsale.lifecycle.lookup-batch-size", "1")).lifecycle().lookupBatchSize())
                .isEqualTo(1);
    }

    // ----- nhóm purchase (tính năng 014, T002; FR-108, FR-401; contracts/config-delta.md mục 1) -----

    private static void assertPurchaseDefaults(FlashSaleProperties.Purchase purchase) {
        assertThat(purchase.hold()).isEqualTo(Duration.ofMinutes(5));
        assertThat(purchase.maxConcurrent()).isEqualTo(20);
        assertThat(purchase.readback().lockTimeout()).isEqualTo(Duration.ofSeconds(1));
        assertThat(purchase.readback().attempts()).isEqualTo(2);
        assertThat(purchase.readback().backoff()).isEqualTo(Duration.ofMillis(100));
    }

    @Test
    void purchaseHardCodedDefaultsAreTheValuesTheStudentApproved() {
        assertPurchaseDefaults(bind(Map.of()).purchase());
    }

    @Test
    void applicationYmlCarriesTheSamePurchaseDefaults() throws IOException {
        assertPurchaseDefaults(bindApplicationYml(Map.of()).purchase());
    }

    @Test
    void environmentVariablesOverrideThePurchaseValues() throws IOException {
        FlashSaleProperties.Purchase purchase = bindApplicationYml(Map.of(
                "FLASHSALE_RESERVATION_HOLD", "1m",
                "FLASHSALE_PURCHASE_MAX_CONCURRENT", "7",
                "FLASHSALE_READBACK_LOCK_TIMEOUT", "3s")).purchase();

        assertThat(purchase.hold()).isEqualTo(Duration.ofMinutes(1));
        assertThat(purchase.maxConcurrent()).isEqualTo(7);
        assertThat(purchase.readback().lockTimeout()).isEqualTo(Duration.ofSeconds(3));
    }

    @Test
    void configuredPurchaseValuesAreBoundIncludingAZeroBackoff() {
        FlashSaleProperties.Purchase purchase = bind(Map.of(
                "app.flashsale.purchase.hold", "90s",
                "app.flashsale.purchase.max-concurrent", "1",
                "app.flashsale.purchase.readback.lock-timeout", "200ms",
                "app.flashsale.purchase.readback.attempts", "1",
                "app.flashsale.purchase.readback.backoff", "0ms")).purchase();

        assertThat(purchase.hold()).isEqualTo(Duration.ofSeconds(90));
        assertThat(purchase.maxConcurrent()).isEqualTo(1);
        assertThat(purchase.readback().lockTimeout()).isEqualTo(Duration.ofMillis(200));
        assertThat(purchase.readback().attempts()).isEqualTo(1);
        assertThat(purchase.readback().backoff()).isEqualTo(Duration.ZERO);
    }

    @ParameterizedTest
    @CsvSource({
            "app.flashsale.purchase.hold, 0s",
            "app.flashsale.purchase.hold, -1m",
            "app.flashsale.purchase.max-concurrent, 0",
            "app.flashsale.purchase.max-concurrent, -1",
            "app.flashsale.purchase.readback.lock-timeout, 0s",
            "app.flashsale.purchase.readback.lock-timeout, -1s",
            "app.flashsale.purchase.readback.attempts, 0",
            "app.flashsale.purchase.readback.backoff, -1ms",
    })
    void anInvalidPurchaseValueStopsTheBinding(String key, String value) {
        assertThatThrownBy(() -> bind(Map.of(key, value)))
                .isInstanceOf(BindException.class)
                .rootCause()
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(key.substring("app.flashsale.".length()));
    }
}
