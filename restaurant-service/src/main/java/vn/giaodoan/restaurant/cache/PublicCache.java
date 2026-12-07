package vn.giaodoan.restaurant.cache;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Đọc qua đệm (Cache-Aside) cho đường đọc công khai (data-model.md mục 3.2; research.md D38, D48). Redis là phần tùy
 * chọn: lệnh Redis lỗi hoặc quá thời hạn chờ thì đọc database, trả kết quả và <b>không đụng Redis nữa</b> trong lượt
 * đó, nên mỗi lượt đọc chịu tối đa một lần chờ (ngoại lệ đã biết ở FR-022: D46).
 *
 * <p>Bản hỏng thì xóa rồi đọc database. Không tìm thấy thì không ghi đệm. Ngoại lệ của {@code loader} (database) không
 * bị bắt ở đây. Mỗi thao tác Redis lỗi ghi đúng một dòng {@code WARN}, không in giá trị.
 */
@Component
public class PublicCache {

    private static final Logger log = LoggerFactory.getLogger(PublicCache.class);

    private final StringRedisTemplate redis;
    /** Phong bì phiên bản 1: thực đơn và danh sách loại hình. */
    private final CacheEnvelope envelopeV1;
    /** Phong bì phiên bản 2: chi tiết quán (tính năng 007). */
    private final CacheEnvelope envelopeV2;

    public PublicCache(StringRedisTemplate redis, JsonMapper json) {
        this.redis = redis;
        this.envelopeV1 = new CacheEnvelope(json, 1);
        this.envelopeV2 = new CacheEnvelope(json, 2);
    }

    /** Phong bì theo loại khóa dữ liệu; số phiên bản do {@link PublicCacheKeys#envelopeVersion} quyết định. */
    private CacheEnvelope envelopeFor(String dataKey) {
        return PublicCacheKeys.envelopeVersion(dataKey) == 2 ? envelopeV2 : envelopeV1;
    }

    /**
     * Đọc dữ liệu của một quán, có số thế hệ (FR-022a). Số thế hệ được đọc cùng lệnh {@code MGET}, tức <b>trước</b> khi
     * {@code loader} đọc database; việc nạp chạy bằng script chỉ ghi khi số đó chưa đổi.
     *
     * @param dataKey  khóa dữ liệu của quán ({@link PublicCacheKeys#detail} hoặc {@link PublicCacheKeys#menu})
     * @param complete kiểm các trường bắt buộc của bản đệm
     * @param loader   đọc database; rỗng nghĩa là không tìm thấy
     */
    public <T> Optional<T> readRestaurant(long restaurantId, String dataKey, TypeReference<T> type,
            Predicate<? super T> complete, Duration ttl, Supplier<Optional<T>> loader) {
        String generationKey = PublicCacheKeys.generation(restaurantId);
        List<String> values;
        try {
            values = redis.opsForValue().multiGet(Arrays.asList(dataKey, generationKey));
        } catch (RuntimeException e) {
            warn(log, "read", PublicCacheKeys.kind(dataKey), restaurantId, e);
            return loader.get();
        }
        String cached = values.get(0);
        String generation = values.get(1) == null ? "0" : values.get(1);
        CacheEnvelope envelope = envelopeFor(dataKey);

        if (cached != null) {
            Optional<T> usable = envelope.unwrap(cached, type, complete);
            if (usable.isPresent()) {
                return usable;
            }
            if (!deleteBroken(dataKey, restaurantId)) {
                return loader.get();
            }
        }

        Optional<T> loaded = loader.get();
        if (loaded.isPresent()) {
            String value = envelope.wrap(loaded.get());
            try {
                redis.execute(CacheScripts.POPULATE, List.of(generationKey, dataKey), generation, value,
                        Long.toString(ttl.toMillis()));
            } catch (RuntimeException e) {
                warn(log, "populate", PublicCacheKeys.kind(dataKey), restaurantId, e);
            }
        }
        return loaded;
    }

    /**
     * Cùng luồng nhưng không có số thế hệ, cho dữ liệu không gắn với một quán (danh sách loại hình); nạp bằng
     * {@code SET} kèm thời gian sống.
     */
    public <T> Optional<T> read(String dataKey, TypeReference<T> type, Predicate<? super T> complete, Duration ttl,
            Supplier<Optional<T>> loader) {
        String cached;
        try {
            cached = redis.opsForValue().get(dataKey);
        } catch (RuntimeException e) {
            warn(log, "read", PublicCacheKeys.kind(dataKey), null, e);
            return loader.get();
        }
        CacheEnvelope envelope = envelopeFor(dataKey);

        if (cached != null) {
            Optional<T> usable = envelope.unwrap(cached, type, complete);
            if (usable.isPresent()) {
                return usable;
            }
            if (!deleteBroken(dataKey, null)) {
                return loader.get();
            }
        }

        Optional<T> loaded = loader.get();
        if (loaded.isPresent()) {
            String value = envelope.wrap(loaded.get());
            try {
                redis.opsForValue().set(dataKey, value, ttl);
            } catch (RuntimeException e) {
                warn(log, "populate", PublicCacheKeys.kind(dataKey), null, e);
            }
        }
        return loaded;
    }

    /** Xóa bản đệm hỏng; {@code false} khi xóa lỗi (người gọi không đụng Redis nữa). */
    private boolean deleteBroken(String dataKey, Long restaurantId) {
        try {
            redis.delete(dataKey);
            return true;
        } catch (RuntimeException e) {
            warn(log, "delete", PublicCacheKeys.kind(dataKey), restaurantId, e);
            return false;
        }
    }

    /**
     * Một dòng {@code WARN} cho một thao tác Redis lỗi (research.md D48): loại thao tác, loại khóa, mã quán, tên lớp
     * ngoại lệ gốc. Không in giá trị, thông điệp ngoại lệ hay stack trace.
     */
    static void warn(Logger logger, String operation, String keyKind, Long restaurantId, RuntimeException error) {
        logger.warn("Redis lỗi: thao tác={}, khóa={}, quán={}, lỗi={}", operation, keyKind,
                restaurantId == null ? "-" : restaurantId,
                NestedExceptionUtils.getMostSpecificCause(error).getClass().getSimpleName());
    }
}
