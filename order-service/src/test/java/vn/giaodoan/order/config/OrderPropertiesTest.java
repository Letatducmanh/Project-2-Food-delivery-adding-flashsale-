package vn.giaodoan.order.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.ZoneId;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/** Thuộc tính {@code app.order.*} (tasks.md T013): mặc định, hạn xác nhận dương, múi giờ hợp lệ. */
class OrderPropertiesTest {

    private static OrderProperties bind(Map<String, String> source) {
        return new Binder(new MapConfigurationPropertySource(source)).bindOrCreate("app.order", OrderProperties.class);
    }

    @Test
    void defaultsAreSevenMinutesAndHoChiMinhCity() {
        OrderProperties properties = bind(Map.of());

        assertThat(properties.confirmTimeout()).isEqualTo(Duration.ofMinutes(7));
        assertThat(properties.codeZone()).isEqualTo(ZoneId.of("Asia/Ho_Chi_Minh"));
    }

    @Test
    void configuredValuesAreBound() {
        OrderProperties properties = bind(Map.of("app.order.confirm-timeout", "90s", "app.order.code-zone", "UTC"));

        assertThat(properties.confirmTimeout()).isEqualTo(Duration.ofSeconds(90));
        assertThat(properties.codeZone()).isEqualTo(ZoneId.of("UTC"));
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

    @ParameterizedTest
    @ValueSource(strings = {"Asia/Khong_Co", "GMT+99"})
    void anInvalidZoneStopsTheBinding(String value) {
        assertThatThrownBy(() -> bind(Map.of("app.order.code-zone", value))).isInstanceOf(BindException.class);
    }
}
