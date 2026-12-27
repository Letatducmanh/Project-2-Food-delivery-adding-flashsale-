package vn.giaodoan.flashsale.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/** {@code app.flashsale.reconcile.*} (tính năng 015, T087; research.md D242; FR-301, FR-401). */
class ReconciliationPropertiesTest {

    private static final ReservationSweepProperties SWEEP =
            new ReservationSweepProperties(true, Duration.ofSeconds(10), Duration.ofSeconds(30), 50);

    private static ReconciliationProperties bind(Map<String, String> values) {
        return new Binder(new MapConfigurationPropertySource(values))
                .bindOrCreate("app.flashsale.reconcile", Bindable.of(ReconciliationProperties.class));
    }

    @Test
    void theDefaultsAreTheApprovedValues() {
        ReconciliationProperties defaults = bind(Map.of());

        assertThat(defaults.enabled()).isTrue();
        assertThat(defaults.interval()).isEqualTo(Duration.ofSeconds(30));
        assertThat(defaults.buffer()).isEqualTo(Duration.ofMinutes(2));
        assertThat(defaults.batchSize()).isEqualTo(10);
    }

    @Test
    void aNonPositiveIntervalOrAnEmptyPageIsRefused() {
        assertThatThrownBy(() -> new ReconciliationProperties(true, Duration.ZERO, Duration.ofMinutes(2), 10))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ReconciliationProperties(true, Duration.ofSeconds(-1), Duration.ofMinutes(2), 10))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ReconciliationProperties(true, Duration.ofSeconds(30), Duration.ofMinutes(2), 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theBufferMustOutlastTheSweepPath() {
        // Ân hạn 30 giây + nhịp 10 giây + 30 giây = 70 giây
        assertThatThrownBy(() -> ReconciliationProperties.requireBufferCoversSweep(Duration.ofSeconds(69), SWEEP))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("app.flashsale.reconcile.buffer");
        assertThatCode(() -> ReconciliationProperties.requireBufferCoversSweep(Duration.ofSeconds(70), SWEEP))
                .doesNotThrowAnyException();
    }
}
