package vn.giaodoan.restaurant.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Map;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/** Thuộc tính {@code app.public-cache.*} (tính năng 006, research.md D40): mặc định và TTL từ 1 mili giây trở lên. */
class PublicCachePropertiesTest {

    private static PublicCacheProperties bind(Map<String, String> source) {
        return new Binder(new MapConfigurationPropertySource(source))
                .bindOrCreate("app.public-cache", PublicCacheProperties.class);
    }

    @Test
    void defaultsAreTenMinutesAndTwentyFourHours() {
        PublicCacheProperties properties = bind(Map.of());

        assertThat(properties.restaurantTtl()).isEqualTo(Duration.ofMinutes(10));
        assertThat(properties.cuisineTypesTtl()).isEqualTo(Duration.ofHours(24));
    }

    @Test
    void configuredValuesAreBound() {
        PublicCacheProperties properties = bind(Map.of(
                "app.public-cache.restaurant-ttl", "90s",
                "app.public-cache.cuisine-types-ttl", "2h"));

        assertThat(properties.restaurantTtl()).isEqualTo(Duration.ofSeconds(90));
        assertThat(properties.cuisineTypesTtl()).isEqualTo(Duration.ofHours(2));
    }

    @ParameterizedTest(name = "{0} = {1} bị từ chối")
    @CsvSource({
            "restaurant-ttl, 0s",
            "restaurant-ttl, -1s",
            "cuisine-types-ttl, 0s",
            "cuisine-types-ttl, -24h",
            "restaurant-ttl, 500us",
            "cuisine-types-ttl, 500us",
    })
    void aTtlThatIsNotPositiveStopsTheBinding(String name, String value) {
        assertThatThrownBy(() -> bind(Map.of("app.public-cache." + name, value)))
                .isInstanceOf(BindException.class)
                .rootCause()
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("app.public-cache." + name);
    }
}
