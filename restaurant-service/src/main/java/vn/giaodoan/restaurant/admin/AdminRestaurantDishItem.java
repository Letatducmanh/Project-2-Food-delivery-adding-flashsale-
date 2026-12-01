package vn.giaodoan.restaurant.admin;

import vn.giaodoan.restaurant.menu.Dish;
import vn.giaodoan.restaurant.menu.DishStatus;

/**
 * Một món trong danh sách món của một quán cho Admin (contracts/admin-dish-api.md mục 0, đường 18). Không có mô tả, ảnh
 * hay thông tin quán. {@code updatedAt} là ISO-8601 UTC.
 */
public record AdminRestaurantDishItem(Long id, String name, long price, DishStatus approvalStatus, boolean available,
        String updatedAt) {

    public static AdminRestaurantDishItem from(Dish dish) {
        return new AdminRestaurantDishItem(dish.getId(), dish.getName(), dish.getPrice(), dish.getApprovalStatus(),
                dish.isAvailable(), dish.getUpdatedAt().toString());
    }
}
