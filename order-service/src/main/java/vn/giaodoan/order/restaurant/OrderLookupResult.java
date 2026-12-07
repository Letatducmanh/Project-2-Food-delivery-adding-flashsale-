package vn.giaodoan.order.restaurant;

import java.util.List;
import java.util.Optional;

/**
 * Kết quả của {@code GET /internal/order-lookup} ở restaurant-service (contracts/restaurant-internal-api.md): trạng thái
 * THÔ của món và quán. order-service tự quyết món còn bán được không. Món không tồn tại thì vắng mặt.
 */
public record OrderLookupResult(List<Dish> dishes, List<Restaurant> restaurants) {

    public OrderLookupResult {
        dishes = dishes == null ? List.of() : List.copyOf(dishes);
        restaurants = restaurants == null ? List.of() : List.copyOf(restaurants);
    }

    /**
     * Một món. {@code approvalStatus}: {@code PENDING}, {@code APPROVED}, {@code REJECTED}, {@code REMOVED};
     * {@code deleted}: đã xóa mềm; {@code available}: còn món; {@code hasImage}: có ảnh.
     */
    public record Dish(long id, long restaurantId, String name, long price, String approvalStatus, boolean deleted,
            boolean available, boolean hasImage) {
    }

    /**
     * Một quán. {@code approvalStatus}: {@code PENDING}, {@code APPROVED}, {@code REJECTED}; {@code operatingStatus}:
     * {@code OPEN}, {@code PAUSED}; {@code ownerId} là mã chủ quán (lưu vào {@code orders.merchant_id}).
     */
    public record Restaurant(long id, String name, long ownerId, String approvalStatus, String operatingStatus,
            long deliveryFee) {
    }

    public Optional<Dish> dish(long id) {
        return dishes.stream().filter(dish -> dish.id() == id).findFirst();
    }

    public Optional<Restaurant> restaurant(long id) {
        return restaurants.stream().filter(restaurant -> restaurant.id() == id).findFirst();
    }
}
