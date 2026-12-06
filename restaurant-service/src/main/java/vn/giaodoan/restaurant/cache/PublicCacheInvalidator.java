package vn.giaodoan.restaurant.cache;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Làm mất hiệu lực đệm của một quán sau khi giao dịch ghi đã commit (data-model.md mục 3.3; research.md D42, D44). Script
 * tăng số thế hệ rồi xóa <b>cả</b> đệm chi tiết và đệm thực đơn. {@code afterCommit} chạy trước khi phương thức
 * {@code @Transactional} trả về, tức trước khi phản hồi được gửi. Rollback thì không chạy.
 *
 * <p>Redis lỗi chỉ ghi {@code WARN}: thao tác nghiệp vụ đã commit và phản hồi không đổi (FR-021).
 */
@Component
public class PublicCacheInvalidator {

    private static final Logger log = LoggerFactory.getLogger(PublicCacheInvalidator.class);

    private final StringRedisTemplate redis;

    public PublicCacheInvalidator(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /**
     * Đăng ký làm mất hiệu lực đệm của quán, chạy sau khi giao dịch hiện tại commit.
     *
     * @throws IllegalStateException khi gọi ngoài giao dịch (lỗi dùng sai, phải lộ ra trong test)
     */
    public void invalidateAfterCommit(long restaurantId) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isSynchronizationActive()) {
            throw new IllegalStateException("invalidateAfterCommit phải được gọi trong một giao dịch");
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                invalidate(restaurantId);
            }
        });
    }

    private void invalidate(long restaurantId) {
        try {
            redis.execute(CacheScripts.INVALIDATE, List.of(PublicCacheKeys.generation(restaurantId),
                    PublicCacheKeys.detail(restaurantId), PublicCacheKeys.menu(restaurantId)));
        } catch (RuntimeException e) {
            PublicCache.warn(log, "invalidate", "restaurant:detail+menu", restaurantId, e);
        }
    }
}
