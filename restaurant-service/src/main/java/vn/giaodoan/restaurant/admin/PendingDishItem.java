package vn.giaodoan.restaurant.admin;

import vn.giaodoan.restaurant.menu.PendingDishRow;

/**
 * Một món trong hàng chờ của Admin (contracts/admin-dish-api.md mục 0). {@code submittedAt} là thời điểm gửi gần nhất
 * (ISO-8601 UTC). Không có số điện thoại, địa chỉ hay ảnh.
 */
public record PendingDishItem(Long id, String name, long price, Long restaurantId, String restaurantName,
        String submittedAt, DishRequestType requestType) {

    public static PendingDishItem from(PendingDishRow row) {
        return new PendingDishItem(row.id(), row.name(), row.price(), row.restaurantId(), row.restaurantName(),
                row.submittedAt().toString(), DishRequestType.of(row.resubmitted()));
    }
}
