package vn.giaodoan.flashsale.lifecycle;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import vn.giaodoan.flashsale.config.FlashSaleProperties;
import vn.giaodoan.flashsale.item.FlashSaleItemRepository;
import vn.giaodoan.flashsale.redis.FlashSaleKeys;
import vn.giaodoan.flashsale.redis.FlashSaleRedisLoader;
import vn.giaodoan.flashsale.restaurant.RestaurantLookup;
import vn.giaodoan.flashsale.session.FlashSaleSession;
import vn.giaodoan.flashsale.session.FlashSaleSessionRepository;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;

/**
 * Nền chung cho test của {@link SessionLoader} (dải 4a của Phase 4): một phiên {@code SCHEDULED}
 * {@code [2030-01-03T05:00Z, 06:00Z)}, đồng hồ ghim {@code 2030-01-01T00:00Z} (ngày xa để hạn tuyệt đối của khóa Redis, tính theo đồng hồ THẬT của Redis, luôn ở tương lai), restaurant-service giả. Tạo món đã duyệt kèm
 * món và quán tương ứng ở máy chủ giả. Hạn tuyệt đối của khóa Redis là giờ kết thúc cộng {@code key-ttl-after-end}.
 */
public abstract class LoadTestBase extends FlashSaleIntegrationTest {

    protected static final Instant NOW = Instant.parse("2030-01-01T00:00:00Z");
    protected static final Instant START = Instant.parse("2030-01-03T05:00:00Z");
    protected static final Instant END = Instant.parse("2030-01-03T06:00:00Z");
    protected static final long MERCHANT = 77;
    protected static final long RESTAURANT_ID = 144;

    @Autowired
    protected SessionLoader loader;

    /** Bộ lập lịch (bean thật; scheduler tắt ở profile test nên test gọi {@code runOnce} trực tiếp). Dùng ở dải 4b. */
    @Autowired
    protected LifecycleService lifecycle;

    @Autowired
    protected FlashSaleSessionRepository sessionRepository;

    @Autowired
    protected FlashSaleItemRepository itemRepository;

    @Autowired
    protected FlashSaleRedisLoader redisLoader;

    @Autowired
    protected RestaurantLookup restaurantLookup;

    @Autowired
    protected FlashSaleProperties properties;

    protected long sessionId;

    @BeforeEach
    void seedSession() {
        clock.setInstant(NOW);
        sessionId = fixtures.insertSession("Flash Sale trưa", START, END, "SCHEDULED");
        RESTAURANT.putOpenRestaurant(RESTAURANT_ID, "Bún Chả Hàng Mành", MERCHANT, 15_000);
    }

    /** Đăng ký {@code APPROVED} của món {@code dishId} (quán mặc định) kèm món bán được ở máy chủ giả; trả mã đăng ký. */
    protected long approvedItem(long dishId, int quantity) {
        RESTAURANT.putSellableDish(dishId, RESTAURANT_ID, "Món " + dishId, 50_000);
        return fixtures.insertItem(sessionId, dishId, RESTAURANT_ID, MERCHANT, quantity, "APPROVED");
    }

    protected FlashSaleSession session() {
        return sessionRepository.findById(sessionId).orElseThrow();
    }

    protected LoadResult load() {
        return loader.load(session(), NOW);
    }

    /** Một bộ nạp MỚI (mô phỏng service khởi động lại): cùng cấu hình, không giữ trạng thái nào của bộ cũ. */
    protected SessionLoader freshLoader() {
        return new SessionLoader(itemRepository, jdbc, redisLoader, restaurantLookup, properties);
    }

    /** Hạn tuyệt đối mong đợi (mili giây epoch) của khóa Redis của phiên. */
    protected long expectedExpireAtMillis() {
        return FlashSaleKeys.expireAtMillis(END, Duration.ofDays(1));
    }

    /** Thời gian còn sống (mili giây) của khóa. */
    protected Long expireTimeOf(String key) {
        return redis.getExpire(key, java.util.concurrent.TimeUnit.MILLISECONDS);
    }
}
