package vn.giaodoan.flashsale.lifecycle;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import vn.giaodoan.flashsale.config.FlashSaleProperties;
import vn.giaodoan.flashsale.item.FlashSaleItem;
import vn.giaodoan.flashsale.item.FlashSaleItemRepository;
import vn.giaodoan.flashsale.item.ItemStatus;
import vn.giaodoan.flashsale.redis.FlashSaleKeys;
import vn.giaodoan.flashsale.redis.FlashSaleRedisLoader;
import vn.giaodoan.flashsale.restaurant.OrderLookupResult;
import vn.giaodoan.flashsale.restaurant.RestaurantLookup;
import vn.giaodoan.flashsale.restaurant.RestaurantUnavailableException;
import vn.giaodoan.flashsale.session.FlashSaleSession;
import vn.giaodoan.flashsale.web.ApiException;

/**
 * Nạp suất của một phiên {@code SCHEDULED} vào Redis (UC39; FR-302–FR-304, FR-312, FR-316; research.md D194, D195, D197).
 * Idempotent và KHÔNG ghi đè: chạy lại bao nhiêu lần cũng không đặt lại {@code fs:stock} đang có. Các bước:
 * <ol>
 * <li>làm mới nếu {@code fs:session} lệch database (xóa mọi khóa của phiên rồi nạp lại giá trị mới);</li>
 * <li>đọc các đăng ký {@code APPROVED} từ database (phiên có thể không có món nào, FR-314);</li>
 * <li>một pipeline {@code EXISTS} xác định món đã nạp ĐỦ hai khóa: món đó KHÔNG gọi order-lookup và KHÔNG ghi;</li>
 * <li>các món còn lại: chia mã món thành lô {@code lookup-batch-size} (tối đa 31), gọi tuần tự, gom kết quả vào bộ nhớ;
 * lô nào lỗi thì {@link LoadFailedException} và CHƯA ghi gì vào Redis;</li>
 * <li>lọc món đủ điều kiện: món còn {@code APPROVED}, chưa xóa mềm, thuộc đúng quán, quán còn {@code APPROVED} (KHÔNG xét
 * {@code available}, {@code operatingStatus}: FR-213); món trượt bị bỏ qua, đăng ký KHÔNG đổi;</li>
 * <li>ghi {@code fs:session} rồi từng món bằng script Lua nguyên tử.</li>
 * </ol>
 * Redis lỗi ở bất kỳ bước nào cũng là {@link LoadFailedException}; phần đã ghi giữ nguyên (lượt sau bỏ qua chúng nhờ bước 3).
 */
@Component
public class SessionLoader {

    private static final Logger log = LoggerFactory.getLogger(SessionLoader.class);

    private final FlashSaleItemRepository items;
    private final JdbcTemplate jdbc;
    private final FlashSaleRedisLoader redisLoader;
    private final RestaurantLookup restaurantLookup;
    private final FlashSaleProperties properties;

    public SessionLoader(FlashSaleItemRepository items, JdbcTemplate jdbc, FlashSaleRedisLoader redisLoader,
            RestaurantLookup restaurantLookup, FlashSaleProperties properties) {
        this.items = items;
        this.jdbc = jdbc;
        this.redisLoader = redisLoader;
        this.restaurantLookup = restaurantLookup;
        this.properties = properties;
    }

    /**
     * @param session phiên đang {@code SCHEDULED} cần nạp
     * @param now     thời điểm của đồng hồ service (không đọc đồng hồ ở đây để test ghim được)
     * @throws LoadFailedException Redis hoặc restaurant-service lỗi: phiên giữ {@code SCHEDULED}, làm lại ở lượt sau
     */
    public LoadResult load(FlashSaleSession session, Instant now) {
        long sessionId = session.getId();
        long expireAt = FlashSaleKeys.expireAtMillis(session.getEndAt(), properties.lifecycle().keyTtlAfterEnd());

        refreshIfStale(session);

        // Lỗi database ở các lệnh đọc sau KHÔNG bị đổi thành LoadFailedException: nổi lên như lỗi thường (runOnce bắt theo từng phiên)
        List<FlashSaleItem> approved = items.findBySessionIdAndStatusOrderByIdAsc(sessionId, ItemStatus.APPROVED);
        Set<Long> loaded = new LinkedHashSet<>(
                redis(sessionId, () -> redisLoader.fullyLoaded(approved.stream().map(FlashSaleItem::getId).toList())));
        List<FlashSaleItem> toLoad = approved.stream().filter(item -> !loaded.contains(item.getId())).toList();

        LookupData lookup = lookupInBatches(toLoad);

        Set<Long> skipped = new LinkedHashSet<>();
        List<FlashSaleItem> eligible = new ArrayList<>();
        for (FlashSaleItem item : toLoad) {
            String reason = skipReason(item, lookup);
            if (reason == null) {
                eligible.add(item);
            } else {
                skipped.add(item.getId());
                log.info("Bỏ qua đăng ký {} của phiên {} khi nạp: {}", item.getId(), sessionId, reason);
            }
        }

        if (expireAt <= now.toEpochMilli()) {
            // Quá hạn sống của khóa (giờ kết thúc cộng thời hạn): không nạp nữa (D195)
            return new LoadResult(loaded, skipped, 0);
        }
        int written = redis(sessionId, () -> redisLoader.loadSession(sessionId, sessionFields(session), expireAt)) ? 1 : 0;
        for (FlashSaleItem item : eligible) {
            int made = redis(sessionId, () -> redisLoader.loadItem(item.getId(), itemFields(item),
                    item.getTotalQuantity() - item.getSoldQuantity(), expireAt));
            if (made == 1 || made == 2) {
                log.warn("Nạp vá khóa Redis dở dang của đăng ký {} (phiên {}): thiếu {}", item.getId(), sessionId,
                        made == 1 ? "fs:item" : "fs:stock");
            }
            if (made > 0) {
                written++;
            }
            loaded.add(item.getId());
        }
        return new LoadResult(loaded, skipped, written);
    }

    /**
     * Chạy một lệnh Redis: lỗi của Redis (hết giờ, mất kết nối, lệnh lỗi) là {@link LoadFailedException}; chỉ bọc đúng lệnh
     * Redis nên lỗi database không bị nuốt vào đây.
     */
    private static <T> T redis(long sessionId, java.util.function.Supplier<T> command) {
        try {
            return command.get();
        } catch (DataAccessException ex) {
            // Chỉ tên lớp ngoại lệ: không đưa thông điệp của Redis ra nhật ký hay ngoại lệ
            throw new LoadFailedException("Redis lỗi khi nạp phiên " + sessionId + " (" + ex.getClass().getSimpleName()
                    + ")", ex);
        }
    }

    // ---------------------------------------------------------------- bước 1: làm mới nếu lệch

    /**
     * {@code fs:session} có và lệch database ({@code name}, {@code startAt}, {@code endAt}) nghĩa là Admin đã sửa phiên:
     * xóa mọi khóa của phiên (kể cả khóa của đăng ký không còn {@code APPROVED}); các bước sau nạp lại giá trị mới. Phiên
     * {@code SCHEDULED} chưa bán được suất nào nên xóa không mất thông tin (D197).
     */
    private void refreshIfStale(FlashSaleSession session) {
        List<String> cached = redis(session.getId(), () -> redisLoader.readSession(session.getId()));
        if (cached == null) {
            return;
        }
        boolean matches = session.getName().equals(cached.get(0))
                && Long.toString(session.getStartAt().toEpochMilli()).equals(cached.get(1))
                && Long.toString(session.getEndAt().toEpochMilli()).equals(cached.get(2));
        if (matches) {
            return;
        }
        List<String> keys = new ArrayList<>();
        keys.add(FlashSaleKeys.session(session.getId()));
        for (long itemId : jdbc.queryForList("SELECT id FROM flash_sale_items WHERE session_id = ?", Long.class,
                session.getId())) {
            keys.add(FlashSaleKeys.item(itemId));
            keys.add(FlashSaleKeys.stock(itemId));
            keys.add(FlashSaleKeys.buyers(itemId));
        }
        redis(session.getId(), () -> {
            redisLoader.delete(keys);
            return null;
        });
        log.info("Làm mới khóa Redis của phiên {}: fs:session lệch database", session.getId());
    }

    // ---------------------------------------------------------------- bước 4: lookup theo lô

    private record LookupData(Map<Long, OrderLookupResult.Dish> dishes,
            Map<Long, OrderLookupResult.Restaurant> restaurants) {
    }

    /**
     * Hỏi order-lookup cho mã món của các đăng ký cần nạp, chia lô {@code lookup-batch-size} (tối đa 31: 32 mã trở lên bị trả
     * {@code 400}), gọi TUẦN TỰ, gom vào bộ nhớ. Lô nào lỗi (restaurant-service không dùng được, hoặc lỗi hợp đồng 4xx) thì
     * {@link LoadFailedException}; lúc đó chưa ghi gì vào Redis.
     */
    private LookupData lookupInBatches(List<FlashSaleItem> toLoad) {
        Map<Long, OrderLookupResult.Dish> dishes = new HashMap<>();
        Map<Long, OrderLookupResult.Restaurant> restaurants = new HashMap<>();
        List<Long> dishIds = toLoad.stream().map(FlashSaleItem::getDishId).distinct().toList();
        int batchSize = properties.lifecycle().lookupBatchSize();
        for (int from = 0; from < dishIds.size(); from += batchSize) {
            List<Long> batch = dishIds.subList(from, Math.min(from + batchSize, dishIds.size()));
            try {
                OrderLookupResult result = restaurantLookup.lookup(batch);
                result.dishes().forEach(dish -> dishes.put(dish.id(), dish));
                result.restaurants().forEach(restaurant -> restaurants.put(restaurant.id(), restaurant));
            } catch (RestaurantUnavailableException | ApiException ex) {
                throw new LoadFailedException("order-lookup không dùng được khi nạp (" + ex.getClass().getSimpleName()
                        + ")", ex);
            }
        }
        return new LookupData(dishes, restaurants);
    }

    // ---------------------------------------------------------------- bước 5: lọc

    /** Lý do bỏ qua, hoặc {@code null} nếu món đủ điều kiện (chỉ xét duyệt, xóa mềm, quán; không xét còn món hay tạm nghỉ). */
    private static String skipReason(FlashSaleItem item, LookupData lookup) {
        OrderLookupResult.Dish dish = lookup.dishes().get(item.getDishId());
        if (dish == null) {
            return "DISH_MISSING";
        }
        if (!dish.listed() || dish.restaurantId() != item.getRestaurantId()) {
            return "DISH_NOT_LISTED";
        }
        OrderLookupResult.Restaurant restaurant = lookup.restaurants().get(dish.restaurantId());
        if (restaurant == null || !restaurant.approved()) {
            return "RESTAURANT_NOT_APPROVED";
        }
        return null;
    }

    // ---------------------------------------------------------------- bước 6: dữ liệu ghi

    private static Map<String, String> sessionFields(FlashSaleSession session) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("name", session.getName());
        fields.put("startAt", Long.toString(session.getStartAt().toEpochMilli()));
        fields.put("endAt", Long.toString(session.getEndAt().toEpochMilli()));
        return fields;
    }

    private static Map<String, String> itemFields(FlashSaleItem item) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("sessionId", Long.toString(item.getSessionId()));
        fields.put("dishId", Long.toString(item.getDishId()));
        fields.put("dishName", item.getDishName());
        fields.put("restaurantId", Long.toString(item.getRestaurantId()));
        fields.put("salePrice", Long.toString(item.getSalePrice()));
        fields.put("originalPrice", Long.toString(item.getOriginalPrice()));
        fields.put("totalQuantity", Integer.toString(item.getTotalQuantity()));
        fields.put("maxPerCustomer", Integer.toString(item.getMaxPerCustomer()));
        fields.put("status", ItemStatus.APPROVED.name());
        return fields;
    }
}
