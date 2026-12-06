package vn.giaodoan.restaurant.publicview;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.annotation.DirtiesContext;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.support.RedisTestSupport;
import vn.giaodoan.restaurant.support.RestaurantIntegrationTest;

/**
 * Thời gian sống của đệm chi tiết và thực đơn lấy từ {@code app.public-cache.restaurant-ttl} (tính năng 006, FR-019).
 * Lớp riêng vì cần ngữ cảnh Spring với cấu hình khác; mặc định 10 phút được kiểm ở {@link PublicCacheTest}.
 */
@TestPropertySource(properties = "app.public-cache.restaurant-ttl=90s")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class PublicCacheTtlTest extends RestaurantIntegrationTest {

    @Test
    void theTimeToLiveComesFromTheConfiguration() {
        long id = fixtures().restaurant(1).approval(ApprovalStatus.APPROVED).create().restaurant().getId();

        assertThat(get("/restaurants/" + id, Identity.anonymous()).status()).isEqualTo(200);
        assertThat(get("/restaurants/" + id + "/menu", Identity.anonymous()).status()).isEqualTo(200);

        assertThat(RedisTestSupport.ttlMillis("restaurant:detail::" + id)).isGreaterThan(60_000)
                .isLessThanOrEqualTo(90_000);
        assertThat(RedisTestSupport.ttlMillis("restaurant:menu::" + id)).isGreaterThan(60_000)
                .isLessThanOrEqualTo(90_000);
    }
}
