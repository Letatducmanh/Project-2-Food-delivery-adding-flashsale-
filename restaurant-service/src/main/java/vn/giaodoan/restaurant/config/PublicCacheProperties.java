package vn.giaodoan.restaurant.config;

import java.time.Duration;

import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Thuộc tính {@code app.public-cache.*}: thời gian sống của đệm đường đọc công khai (research.md D40).
 *
 * @param restaurantTtl   thời gian sống của đệm chi tiết quán và thực đơn (mặc định 10 phút); từ 1 mili giây trở lên
 * @param cuisineTypesTtl thời gian sống của đệm danh sách loại hình (mặc định 24 giờ); từ 1 mili giây trở lên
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

    /** Redis nhận thời gian sống tính bằng mili giây, nên giá trị dưới 1 mili giây cũng bị từ chối. */
    private static void requirePositive(Duration ttl, String name) {
        if (ttl != null && ttl.toMillis() < 1) {
            throw new IllegalArgumentException(name + " phải từ 1 mili giây trở lên");
        }
    }
}
