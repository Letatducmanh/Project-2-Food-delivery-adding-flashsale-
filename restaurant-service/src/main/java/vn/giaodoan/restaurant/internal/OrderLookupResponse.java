package vn.giaodoan.restaurant.internal;

import java.util.List;

/**
 * Phản hồi của {@code GET /internal/order-lookup} (tính năng 008, specs/008-order-service/contracts/restaurant-internal-api.md):
 * trạng thái THÔ của món và quán để order-service tự quyết món còn bán được không. Không có khóa tệp ảnh, số điện thoại,
 * địa chỉ quán.
 */
public record OrderLookupResponse(List<DishItem> dishes, List<RestaurantItem> restaurants) {

    /**
     * Một món. {@code deleted}: đã xóa mềm; {@code available}: còn món ({@code is_available}); {@code hasImage}: có ảnh
     * (order-service dựng đường ảnh công khai từ {@code id}, không cần khóa tệp).
     */
    public record DishItem(long id, long restaurantId, String name, long price, String approvalStatus, boolean deleted,
            boolean available, boolean hasImage) {
    }

    /** Một quán có ít nhất một món trong {@code dishes}, kể cả quán chưa duyệt. */
    public record RestaurantItem(long id, String name, long ownerId, String approvalStatus, String operatingStatus,
            long deliveryFee) {
    }
}
