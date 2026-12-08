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

        /** Món đã duyệt và chưa xóa (còn hiển thị được), chưa xét còn món hay hết. */
        public boolean listed() {
            return "APPROVED".equals(approvalStatus) && !deleted;
        }

        /** Món bán được trong giỏ của quán {@code cartRestaurantId} (data-model.md mục 5). */
        public boolean sellableIn(long cartRestaurantId) {
            return restaurantId == cartRestaurantId && listed() && available;
        }

        /** Đường ảnh công khai của món, hoặc {@code null} khi món không có ảnh (research.md D85). */
        public String imageUrl() {
            return hasImage ? "/api/restaurant-service/dishes/" + id + "/image" : null;
        }
    }

    /**
     * Một quán. {@code approvalStatus}: {@code PENDING}, {@code APPROVED}, {@code REJECTED}; {@code operatingStatus}:
     * {@code OPEN}, {@code PAUSED}; {@code ownerId} là mã chủ quán (lưu vào {@code orders.merchant_id}).
     */
    public record Restaurant(long id, String name, long ownerId, String approvalStatus, String operatingStatus,
            long deliveryFee) {

        public boolean approved() {
            return "APPROVED".equals(approvalStatus);
        }

        /** Quán nhận đơn: đã duyệt và đang mở (data-model.md mục 5). */
        public boolean acceptingOrders() {
            return approved() && "OPEN".equals(operatingStatus);
        }
    }

    public Optional<Dish> dish(long id) {
        return dishes.stream().filter(dish -> dish.id() == id).findFirst();
    }

    public Optional<Restaurant> restaurant(long id) {
        return restaurants.stream().filter(restaurant -> restaurant.id() == id).findFirst();
    }
}
