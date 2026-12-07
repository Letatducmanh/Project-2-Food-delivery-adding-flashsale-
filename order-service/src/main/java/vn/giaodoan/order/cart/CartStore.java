package vn.giaodoan.order.cart;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import vn.giaodoan.order.web.ApiException;
import vn.giaodoan.order.web.ErrorCode;

/**
 * Giỏ hàng trong Redis (research.md D92): HASH {@code cart:{customerId}}. Mọi thao tác ghi là một script Lua của
 * {@link CartScripts} (kiểm luật một quán, gộp dòng, ≤ {@value #MAX_QUANTITY}, ≤ {@value #MAX_LINES} dòng, đặt lại hạn
 * {@value #TTL_SECONDS} giây); đọc bằng {@code HGETALL} không gia hạn; xóa cả giỏ bằng {@code DEL}. Redis lỗi thì báo
 * {@link CartStoreUnavailableException}.
 *
 * <p>Lớp này không kiểm món hay quán: việc đó của {@link CartService}. Số lượng đầu vào (1–99) và ghi chú đã chuẩn hóa
 * do lớp gọi bảo đảm.
 */
@Component
public class CartStore {

    public static final int MAX_LINES = 30;
    public static final int MAX_QUANTITY = 99;
    public static final long TTL_SECONDS = 86_400;

    private static final String RESTAURANT_FIELD = "restaurant";
    private static final Comparator<CartLine> LINE_ORDER = Comparator.comparingLong(CartLine::dishId)
            .thenComparing(CartLine::note, Comparator.nullsFirst(Comparator.naturalOrder()));

    private final StringRedisTemplate redis;
    private final Clock clock;

    CartStore(StringRedisTemplate redis, Clock clock) {
        this.redis = redis;
        this.clock = clock;
    }

    /** Thêm vào giỏ khi quán khác mà không thay giỏ: {@code 409 CART_RESTAURANT_CONFLICT}, kèm mã quán đang có trong giỏ. */
    public static class RestaurantConflictException extends ApiException {

        private final long currentRestaurantId;

        RestaurantConflictException(long currentRestaurantId) {
            super(HttpStatus.CONFLICT, ErrorCode.CART_RESTAURANT_CONFLICT, CONFLICT_MESSAGE);
            this.currentRestaurantId = currentRestaurantId;
        }

        public long currentRestaurantId() {
            return currentRestaurantId;
        }
    }

    public static final String CONFLICT_MESSAGE = "Giỏ hàng đang có món của quán khác";

    static String key(long customerId) {
        return "cart:" + customerId;
    }

    /** Giỏ hiện tại; không gia hạn. Giỏ không có hoặc đã hết hạn thì rỗng. */
    public CartContents read(long customerId) {
        String key = key(customerId);
        Map<Object, Object> hash = guard(() -> redis.opsForHash().entries(key));
        if (hash.isEmpty()) {
            return CartContents.EMPTY;
        }
        Long ttlMillis = guard(() -> redis.getExpire(key, java.util.concurrent.TimeUnit.MILLISECONDS));
        Long restaurantId = null;
        List<CartLine> lines = new ArrayList<>();
        for (Map.Entry<Object, Object> entry : hash.entrySet()) {
            String field = entry.getKey().toString();
            if (RESTAURANT_FIELD.equals(field)) {
                restaurantId = parseLong(entry.getValue().toString());
                continue;
            }
            Integer quantity = parseInt(entry.getValue().toString());
            if (quantity == null) {
                continue;
            }
            LineId.fromField(field).ifPresent(k -> lines.add(new CartLine(k.dishId(), k.note(), quantity)));
        }
        if (lines.isEmpty()) {
            return CartContents.EMPTY;
        }
        lines.sort(LINE_ORDER);
        Instant expiresAt = ttlMillis != null && ttlMillis > 0 ? clock.instant().plusMillis(ttlMillis) : null;
        return new CartContents(restaurantId, lines, expiresAt);
    }

    /**
     * Thêm món {@code dishId} của quán {@code restaurantId}: cùng món cùng ghi chú thì cộng số lượng.
     *
     * @throws RestaurantConflictException giỏ đang có món của quán khác và {@code replaceCart = false}
     * @throws ApiException {@code 409 CART_QUANTITY_EXCEEDED} hoặc {@code 409 CART_FULL}; giỏ không đổi
     */
    public void add(long customerId, long restaurantId, long dishId, String note, int quantity, boolean replaceCart) {
        String result = run(CartScripts.ADD, customerId, Long.toString(restaurantId), LineId.field(dishId, note),
                Integer.toString(quantity), replaceCart ? "1" : "0", Integer.toString(MAX_LINES),
                Integer.toString(MAX_QUANTITY), Long.toString(TTL_SECONDS));
        check(result);
    }

    /**
     * Đổi dòng {@code line}: số lượng ({@code null} = giữ) và/hoặc ghi chú ({@code changeNote}; {@code newNote = null}
     * bỏ ghi chú). Ghi chú mới trùng dòng khác của cùng món thì gộp.
     *
     * @throws ApiException {@code 404 CART_LINE_NOT_FOUND} hoặc {@code 409 CART_QUANTITY_EXCEEDED}; giỏ không đổi
     */
    public void update(long customerId, LineId.Key line, Integer quantity, boolean changeNote, String newNote) {
        String result = run(CartScripts.UPDATE, customerId, LineId.field(line.dishId(), line.note()),
                quantity == null ? "0" : "1", quantity == null ? "0" : Integer.toString(quantity),
                changeNote ? "1" : "0", LineId.field(line.dishId(), changeNote ? newNote : line.note()),
                Integer.toString(MAX_QUANTITY), Long.toString(TTL_SECONDS));
        check(result);
    }

    /** Xóa một dòng. @throws ApiException {@code 404 CART_LINE_NOT_FOUND} */
    public void removeLine(long customerId, LineId.Key line) {
        check(run(CartScripts.REMOVE_LINE, customerId, LineId.field(line.dishId(), line.note()),
                Long.toString(TTL_SECONDS)));
    }

    /** Loại các dòng chỉ định trong một script (đặt hàng gặp món không còn bán); dòng không có thì bỏ qua. */
    public void removeLines(long customerId, Collection<LineId.Key> lines) {
        List<String> args = new ArrayList<>(lines.size() + 1);
        args.add(Long.toString(TTL_SECONDS));
        for (LineId.Key line : lines) {
            args.add(LineId.field(line.dishId(), line.note()));
        }
        check(run(CartScripts.REMOVE_LINES, customerId, args.toArray(String[]::new)));
    }

    /** Xóa cả giỏ ({@code DEL}); giỏ trống vẫn được. */
    public void clear(long customerId) {
        guard(() -> redis.delete(key(customerId)));
    }

    private String run(RedisScript<String> script, long customerId, String... args) {
        return guard(() -> redis.execute(script, List.of(key(customerId)), (Object[]) args));
    }

    private static void check(String result) {
        if (CartScripts.OK.equals(result)) {
            return;
        }
        if (result != null && result.startsWith(CartScripts.CONFLICT_PREFIX)) {
            Long current = parseLong(result.substring(CartScripts.CONFLICT_PREFIX.length()));
            throw new RestaurantConflictException(current == null ? 0 : current);
        }
        if (CartScripts.QUANTITY_EXCEEDED.equals(result)) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.CART_QUANTITY_EXCEEDED,
                    "Mỗi món trong giỏ tối đa " + MAX_QUANTITY + " phần");
        }
        if (CartScripts.FULL.equals(result)) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.CART_FULL,
                    "Giỏ hàng tối đa " + MAX_LINES + " dòng món");
        }
        if (CartScripts.LINE_NOT_FOUND.equals(result)) {
            throw lineNotFound();
        }
        throw new IllegalStateException("Script giỏ trả kết quả lạ");
    }

    /** {@code 404 CART_LINE_NOT_FOUND}: {@code lineId} sai hoặc không có trong giỏ. */
    public static ApiException lineNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, ErrorCode.CART_LINE_NOT_FOUND, "Không tìm thấy món trong giỏ");
    }

    private static <T> T guard(Supplier<T> call) {
        try {
            return call.get();
        } catch (DataAccessException ex) {
            throw new CartStoreUnavailableException();
        }
    }

    private static Long parseLong(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static Integer parseInt(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
