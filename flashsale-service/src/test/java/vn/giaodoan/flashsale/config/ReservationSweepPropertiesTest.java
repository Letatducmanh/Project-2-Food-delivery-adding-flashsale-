package vn.giaodoan.flashsale.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

/**
 * Cấu hình của job dự phòng và khoảng chờ thử lại của bên nhận {@code order-events} (tính năng 015, T046; FR-401; research.md
 * D242; contracts/config-delta.md mục 2 và 3).
 */
class ReservationSweepPropertiesTest {

    private static Binder binder(Map<String, String> source) {
        return new Binder(new MapConfigurationPropertySource(source));
    }

    private static ReservationSweepProperties sweep(Binder binder) {
        return binder.bindOrCreate("app.flashsale.sweep", ReservationSweepProperties.class);
    }

    private static OrderEventRetryProperties retry(Binder binder) {
        return binder.bindOrCreate("app.flashsale.order-events", OrderEventRetryProperties.class);
    }

    /** Nạp YAML thật (tệp đầu danh sách thắng) rồi giải biến môi trường như Spring Boot. */
    private static StandardEnvironment environment(Map<String, Object> variables, String... files) throws IOException {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(new MapPropertySource("test-env", variables));
        for (String file : files) {
            for (PropertySource<?> source : new YamlPropertySourceLoader().load(file, new ClassPathResource(file))) {
                environment.getPropertySources().addLast(source);
            }
        }
        ConfigurationPropertySources.attach(environment);
        return environment;
    }

    @Test
    void theDefaultsAreThoseOfTheContract() throws IOException {
        for (Binder binder : List.of(binder(Map.of()), Binder.get(environment(Map.of(), "application.yml")))) {
            ReservationSweepProperties sweep = sweep(binder);
            assertThat(sweep.enabled()).isTrue();
            assertThat(sweep.interval()).isEqualTo(Duration.ofSeconds(10));
            assertThat(sweep.grace()).isEqualTo(Duration.ofSeconds(30));
            assertThat(sweep.batchSize()).isEqualTo(50);
            assertThat(retry(binder).dependencyRetryInterval()).isEqualTo(Duration.ofSeconds(3));
        }
    }

    @Test
    void applicationYmlTakesTheEnvironmentVariablesOfTheContract() throws IOException {
        Binder binder = Binder.get(environment(Map.of("FLASHSALE_SWEEP_INTERVAL", "7s", "FLASHSALE_SWEEP_GRACE", "45s",
                "FLASHSALE_ORDER_EVENTS_RETRY_INTERVAL", "9s"), "application.yml"));

        assertThat(sweep(binder).interval()).isEqualTo(Duration.ofSeconds(7));
        assertThat(sweep(binder).grace()).isEqualTo(Duration.ofSeconds(45));
        assertThat(retry(binder).dependencyRetryInterval()).isEqualTo(Duration.ofSeconds(9));
    }

    @Test
    void theOrderServiceClientHasItsOwnTimeoutsAndNoCircuitInstanceIsDeclared() throws IOException {
        StandardEnvironment environment = environment(Map.of(), "application.yml");

        String client = "spring.cloud.openfeign.client.config.order-service.";
        assertThat(environment.getProperty(client + "connectTimeout")).isEqualTo("1000");
        assertThat(environment.getProperty(client + "readTimeout")).isEqualTo("2000");
        // Mạch được tạo sớm sẽ làm test của restaurant-service thấy hai mạch (T046)
        assertThat(Binder.get(environment).bind("resilience4j.circuitbreaker.instances",
                org.springframework.boot.context.properties.bind.Bindable.mapOf(String.class, Object.class))
                .isBound()).isFalse();
    }

    @Test
    void theTestProfileTurnsTheSweepOff() throws IOException {
        Binder binder = Binder.get(environment(Map.of(), "application-test.yml", "application.yml"));

        assertThat(sweep(binder).enabled()).isFalse();
    }

    @ParameterizedTest
    @CsvSource({"grace, 19s", "grace, 0s", "grace, -30s", "batch-size, 51", "batch-size, 0", "interval, 0s",
            "interval, -1s"})
    void aBadSweepValueDoesNotStart(String key, String value) {
        assertThatThrownBy(() -> sweep(binder(Map.of("app.flashsale.sweep." + key, value))))
                .rootCause().isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("app.flashsale.sweep." + key);
    }

    @Test
    void theBoundaryValuesAreAccepted() {
        ReservationSweepProperties sweep = sweep(binder(Map.of("app.flashsale.sweep.grace", "20s",
                "app.flashsale.sweep.batch-size", "1", "app.flashsale.sweep.interval", "1ms")));

        assertThat(sweep.grace()).isEqualTo(Duration.ofSeconds(20));
        assertThat(sweep.batchSize()).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({"0s", "-3s"})
    void aRetryIntervalThatIsNotPositiveDoesNotStart(String value) {
        assertThatThrownBy(() -> retry(binder(Map.of("app.flashsale.order-events.dependency-retry-interval", value))))
                .rootCause().isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("app.flashsale.order-events.dependency-retry-interval");
    }
}
