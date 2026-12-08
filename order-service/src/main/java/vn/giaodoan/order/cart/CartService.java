package vn.giaodoan.order.cart;

import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import vn.giaodoan.order.order.OrderPricing;
import vn.giaodoan.order.restaurant.OrderLookupResult;
import vn.giaodoan.order.restaurant.RestaurantLookup;
import vn.giaodoan.order.web.ApiException;
import vn.giaodoan.order.web.ErrorCode;

/**
 * Giỏ hàng (UC13, contracts/cart-api.md): ghép giỏ trong Redis ({@link CartStore}) với giá, tên, tình trạng mới của
 * restaurant-service ({@link RestaurantLookup}); tiền tính bằng {@link OrderPricing}.
 */
@Service
public class CartService {

    public static final String DISH_NOT_FOUND_MESSAGE = "Không tìm thấy món";
    public static final String NOT_ACCEPTING_MESSAGE = "Quán hiện không nhận đơn";
    public static final String DISH_UNAVAILABLE_MESSAGE = "Món đã hết hoặc không còn bán";

    private final CartStore store;
    private final RestaurantLookup restaurants;

    CartService(CartStore store, RestaurantLookup restaurants) {
        this.store = store;
        this.restaurants = restaurants;
    }

    /** Giỏ hiện tại với giá mới. Giỏ trống thì không gọi restaurant-service. */
    public CartView view(long customerId) {
        CartContents contents = store.read(customerId);
        if (contents.isEmpty()) {
            return CartView.EMPTY;
        }
        return build(contents, restaurants.findLookup(dishIds(contents)));
    }

    /**
     * Thêm món, theo thứ tự kiểm của cart-api mục 3: một lời gọi {@code order-lookup} cho món mới và các món đang có trong
     * giỏ (để có tên quán hiện tại khi báo trùng quán), rồi món, quán, tình trạng, rồi script Lua.
     */
    public CartView add(long customerId, long dishId, int quantity, String note, boolean replaceCart) {
        CartContents current = store.read(customerId);
        Set<Long> ids = new LinkedHashSet<>();
        ids.add(dishId);
        ids.addAll(dishIds(current));
        OrderLookupResult lookup = restaurants.findLookup(ids);

        OrderLookupResult.Dish dish = lookup.dish(dishId).filter(OrderLookupResult.Dish::listed)
                .orElseThrow(CartService::dishNotFound);
        OrderLookupResult.Restaurant restaurant = lookup.restaurant(dish.restaurantId())
                .filter(OrderLookupResult.Restaurant::approved)
                .orElseThrow(CartService::dishNotFound);
        if (!restaurant.acceptingOrders()) {
            throw notAcceptingOrders();
        }
        if (!dish.available()) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.DISH_UNAVAILABLE, DISH_UNAVAILABLE_MESSAGE);
        }
        try {
            store.add(customerId, restaurant.id(), dishId, note, quantity, replaceCart);
        } catch (CartStore.RestaurantConflictException ex) {
            Map<String, Object> currentRestaurant = new LinkedHashMap<>();
            currentRestaurant.put("id", ex.currentRestaurantId());
            currentRestaurant.put("name", lookup.restaurant(ex.currentRestaurantId())
                    .map(OrderLookupResult.Restaurant::name).orElse(null));
            throw new ApiException(ex.status(), ex.code(), ex.getMessage(), List.of(),
                    Map.of("currentRestaurant", currentRestaurant));
        }
        CartContents after = store.read(customerId);
        return build(after, ids.containsAll(dishIds(after)) ? lookup : restaurants.findLookup(dishIds(after)));
    }

    /** Đổi số lượng và/hoặc ghi chú của dòng {@code lineId}; không kiểm món (cart-api mục 4). */
    public CartView update(long customerId, String lineId, Integer quantity, boolean changeNote, String note) {
        LineId.Key line = LineId.decode(lineId).orElseThrow(CartStore::lineNotFound);
        store.update(customerId, line, quantity, changeNote, note);
        return view(customerId);
    }

    public CartView removeLine(long customerId, String lineId) {
        LineId.Key line = LineId.decode(lineId).orElseThrow(CartStore::lineNotFound);
        store.removeLine(customerId, line);
        return view(customerId);
    }

    public void clear(long customerId) {
        store.clear(customerId);
    }

    /**
     * Ghép giỏ với kết quả tra cứu. Món bán được: có trong kết quả, thuộc quán của giỏ, đã duyệt, chưa xóa, còn món
     * (data-model.md mục 5). Quán không có trong kết quả thì tên {@code null}, không nhận đơn, phí 0.
     */
    public CartView build(CartContents contents, OrderLookupResult lookup) {
        if (contents.isEmpty()) {
            return CartView.EMPTY;
        }
        long restaurantId = contents.restaurantId() == null ? 0 : contents.restaurantId();
        Optional<OrderLookupResult.Restaurant> restaurant = lookup.restaurant(restaurantId);
        long shippingFee = restaurant.map(OrderLookupResult.Restaurant::deliveryFee).orElse(0L);
        CartView.Restaurant restaurantView = restaurant
                .map(r -> new CartView.Restaurant(r.id(), r.name(), r.acceptingOrders(), r.deliveryFee()))
                .orElse(new CartView.Restaurant(restaurantId, null, false, 0));

        List<CartView.Item> items = new ArrayList<>(contents.lines().size());
        long subtotal = 0;
        for (CartLine line : contents.lines()) {
            Optional<OrderLookupResult.Dish> dish = lookup.dish(line.dishId());
            boolean sellable = dish.map(d -> d.sellableIn(restaurantId)).orElse(false);
            Long unitPrice = sellable ? dish.get().price() : null;
            Long lineTotal = sellable ? OrderPricing.lineTotal(unitPrice, line.quantity()) : null;
            if (lineTotal != null) {
                subtotal = Math.addExact(subtotal, lineTotal);
            }
            items.add(new CartView.Item(line.lineId(), line.dishId(),
                    dish.map(OrderLookupResult.Dish::name).orElse(null),
                    dish.map(OrderLookupResult.Dish::imageUrl).orElse(null),
                    line.note(), line.quantity(), unitPrice, lineTotal, sellable));
        }
        return new CartView(restaurantView, items, items.size(), subtotal, shippingFee,
                OrderPricing.total(subtotal, shippingFee),
                contents.expiresAt() == null ? null : contents.expiresAt().truncatedTo(ChronoUnit.SECONDS));
    }

    public static Set<Long> dishIds(CartContents contents) {
        Set<Long> ids = new LinkedHashSet<>();
        contents.lines().forEach(line -> ids.add(line.dishId()));
        return ids;
    }

    private static ApiException dishNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, ErrorCode.DISH_NOT_FOUND, DISH_NOT_FOUND_MESSAGE);
    }

    public static ApiException notAcceptingOrders() {
        return new ApiException(HttpStatus.CONFLICT, ErrorCode.RESTAURANT_NOT_ACCEPTING_ORDERS, NOT_ACCEPTING_MESSAGE);
    }
}
