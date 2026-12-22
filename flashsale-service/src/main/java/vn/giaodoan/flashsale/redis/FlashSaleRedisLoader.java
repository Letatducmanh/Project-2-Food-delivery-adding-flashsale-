package vn.giaodoan.flashsale.redis;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Thao tác Redis ở mức thấp của việc nạp suất (research.md D194, D195): chạy hai script Lua không ghi đè, đọc
 * {@code fs:session} để so với database, xác định món đã nạp đủ bằng một pipeline {@code EXISTS}, xóa khóa. KHÔNG bắt lỗi
 * Redis: lỗi (hết giờ, mất kết nối) nổi lên cho {@code SessionLoader} đổi thành {@code LoadFailedException}.
 */
@Component
public class FlashSaleRedisLoader {

    /** Các trường của {@code fs:session} cần so với database khi kiểm lệch. */
    static final List<Object> SESSION_FIELDS = List.of("name", "startAt", "endAt");

    private final StringRedisTemplate redis;

    public FlashSaleRedisLoader(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /** Tạo {@code fs:session:{id}} nếu CHƯA có; trả {@code true} nếu vừa tạo, {@code false} nếu đã có (không ghi gì). */
    public boolean loadSession(long sessionId, Map<String, String> fields, long expireAtMillis) {
        Long created = redis.execute(FlashSaleScripts.LOAD_SESSION, List.of(FlashSaleKeys.session(sessionId)),
                args(expireAtMillis, null, fields));
        return created != null && created == 1L;
    }

    /**
     * Tạo {@code fs:item:{id}} và {@code fs:stock:{id}} nếu CHƯA có (từng khóa riêng). Trả {@code 0} đã đủ, {@code 1} chỉ tạo
     * hash, {@code 2} chỉ tạo stock, {@code 3} tạo cả hai. Không bao giờ đổi một khóa đã có.
     */
    public int loadItem(long itemId, Map<String, String> fields, long initialStock, long expireAtMillis) {
        Long made = redis.execute(FlashSaleScripts.LOAD_ITEM,
                List.of(FlashSaleKeys.item(itemId), FlashSaleKeys.stock(itemId)),
                args(expireAtMillis, Long.toString(initialStock), fields));
        return made == null ? 0 : made.intValue();
    }

    /**
     * {@code name}, {@code startAt}, {@code endAt} của {@code fs:session:{id}} theo thứ tự đó, hoặc {@code null} nếu khóa không
     * tồn tại.
     */
    public List<String> readSession(long sessionId) {
        List<Object> values = redis.opsForHash().multiGet(FlashSaleKeys.session(sessionId), SESSION_FIELDS);
        if (values.stream().allMatch(value -> value == null)) {
            return null;
        }
        return values.stream().map(value -> value == null ? null : value.toString()).toList();
    }

    /**
     * Mã các món đã nạp ĐỦ (có cả {@code fs:item} và {@code fs:stock}), bằng một pipeline {@code EXISTS}. Thiếu một trong hai
     * khóa thì không tính là đã nạp.
     */
    public Set<Long> fullyLoaded(List<Long> itemIds) {
        Set<Long> loaded = new LinkedHashSet<>();
        if (itemIds.isEmpty()) {
            return loaded;
        }
        List<Object> results = redis.executePipelined((RedisCallback<Object>) connection -> {
            for (long id : itemIds) {
                connection.keyCommands().exists(bytes(FlashSaleKeys.item(id)));
                connection.keyCommands().exists(bytes(FlashSaleKeys.stock(id)));
            }
            return null;
        });
        for (int i = 0; i < itemIds.size(); i++) {
            if (isTrue(results.get(2 * i)) && isTrue(results.get(2 * i + 1))) {
                loaded.add(itemIds.get(i));
            }
        }
        return loaded;
    }

    /** Xóa các khóa (một lần). Khóa không tồn tại bị bỏ qua. */
    public void delete(Collection<String> keys) {
        if (!keys.isEmpty()) {
            redis.delete(keys);
        }
    }

    private static boolean isTrue(Object result) {
        return result instanceof Boolean flag ? flag : result instanceof Number number && number.longValue() > 0;
    }

    private static byte[] bytes(String key) {
        return key.getBytes(StandardCharsets.UTF_8);
    }

    /** {@code ARGV}: hạn tuyệt đối, (số suất ban đầu nếu có), rồi các cặp trường, giá trị. */
    private static Object[] args(long expireAtMillis, String initialStock, Map<String, String> fields) {
        List<Object> args = new ArrayList<>();
        args.add(Long.toString(expireAtMillis));
        if (initialStock != null) {
            args.add(initialStock);
        }
        fields.forEach((name, value) -> {
            args.add(name);
            args.add(value);
        });
        return args.toArray();
    }
}
