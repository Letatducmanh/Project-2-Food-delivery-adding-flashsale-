package vn.giaodoan.restaurant.config;

import java.time.Duration;

import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Thuộc tính {@code app.public-cache.*}: thời gian sống của đệm đường đọc công khai (research.md D40).
 *
 * @param restaurantTtl   thời gian sống của đệm chi tiết quán và thực đơn (mặc định 10 phút); phải dương
 * @param cuisineTypesTtl thời gian sống của đệm danh sách loại hình (mặc định 24 giờ); phải dương
 */
@ConfigurationProperties("app.public-cache")
@Validated
public record PublicCacheProperties(
        @DefaultValue("10m") @NotNull Duration restaurantTtl,
        @DefaultValue("24h") @NotNull Duration cuisineTypesTtl) {

    public PublicCacheProperties {
        requirePositive(restaurantTtl, "app.public-cache.restaurant-ttl");
        requirePositive(cuisineTypesTtl, "app.public-cache.cuisine-types-ttl");
    }

    private static void requirePositive(Duration ttl, String name) {
        if (ttl != null && (ttl.isZero() || ttl.isNegative())) {
            throw new IllegalArgumentException(name + " phải dương");
        }
    }
}
