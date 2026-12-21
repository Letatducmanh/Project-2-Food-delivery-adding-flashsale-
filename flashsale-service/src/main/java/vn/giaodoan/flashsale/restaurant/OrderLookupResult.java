package vn.giaodoan.flashsale.restaurant;

import java.util.List;
import java.util.Optional;

/**
 * Kết quả của {@code GET /internal/order-lookup} ở restaurant-service (specs/008-order-service/contracts/
 * restaurant-internal-api.md): trạng thái THÔ của món và quán. flashsale-service chỉ dùng trạng thái duyệt, xóa mềm, giá,
 * ảnh của món và tên, chủ, trạng thái duyệt của quán; KHÔNG dùng {@code available}, {@code operatingStatus},
 * {@code deliveryFee} (FR-213). Món không tồn tại thì vắng mặt.
 */
public record OrderLookupResult(List<Dish> dishes, List<Restaurant> restaurants) {

    public OrderLookupResult {
        dishes = dishes == null ? List.of() : List.copyOf(dishes);
        restaurants = restaurants == null ? List.of() : List.copyOf(restaurants);
    }

    /**
     * Một món. {@code approvalStatus}: {@code PENDING}, {@code APPROVED}, {@code REJECTED}, {@code REMOVED};
     * {@code deleted}: đã xóa mềm; {@code available}: còn món (không xét ở flashsale-service); {@code hasImage}: có ảnh.
     */
    public record Dish(long id, long restaurantId, String name, long price, String approvalStatus, boolean deleted,
            boolean available, boolean hasImage) {

        /** Món đã duyệt và chưa xóa mềm (đủ điều kiện đăng ký và nạp); CHƯA xét còn món hay hết (FR-213). */
        public boolean listed() {
            return "APPROVED".equals(approvalStatus) && !deleted;
        }

        /** Đường ảnh công khai của món, hoặc {@code null} khi món không có ảnh (như order-service, A4). */
        public String imageUrl() {
            return hasImage ? "/api/restaurant-service/dishes/" + id + "/image" : null;
        }
    }

    /**
     * Một quán. {@code approvalStatus}: {@code PENDING}, {@code APPROVED}, {@code REJECTED}; {@code ownerId} là mã chủ quán
     * (so với {@code X-User-Id} khi đăng ký). {@code operatingStatus} và {@code deliveryFee} có trong phản hồi nhưng KHÔNG
     * được dùng.
     */
    public record Restaurant(long id, String name, long ownerId, String approvalStatus, String operatingStatus,
            long deliveryFee) {

        public boolean approved() {
            return "APPROVED".equals(approvalStatus);
        }
    }

    public Optional<Dish> dish(long id) {
        return dishes.stream().filter(dish -> dish.id() == id).findFirst();
    }

    public Optional<Restaurant> restaurant(long id) {
        return restaurants.stream().filter(restaurant -> restaurant.id() == id).findFirst();
    }
}
