package vn.giaodoan.restaurant.admin;

import vn.giaodoan.restaurant.menu.DishStatus;
import vn.giaodoan.restaurant.menu.DishView;
import vn.giaodoan.restaurant.restaurant.Restaurant;

/**
 * Chi tiết một món cho Admin (contracts/admin-dish-api.md mục 0): mọi trường của {@link DishView} cộng
 * {@code requestType} và thông tin quán (gồm số điện thoại, địa chỉ vì Admin cần để duyệt, FR-027). Không có URL hay khóa
 * ảnh.
 */
public record AdminDishView(
        Long id,
        Integer version,
        Long restaurantId,
        String name,
        String description,
        long price,
        Long categoryId,
        String categoryName,
        DishStatus approvalStatus,
        String reviewNote,
        Long reviewedBy,
        String reviewedAt,
        boolean available,
        String submittedAt,
        String createdAt,
        String updatedAt,
        DishRequestType requestType,
        RestaurantInfo restaurant) {

    /** Thông tin quán chứa món. */
    public record RestaurantInfo(Long id, String name, Long ownerId, String phone, String street, String ward,
            String province) {

        public static RestaurantInfo from(Restaurant restaurant) {
            return new RestaurantInfo(restaurant.getId(), restaurant.getName(), restaurant.getOwnerId(),
                    restaurant.getPhone(), restaurant.getStreet(), restaurant.getWard(), restaurant.getProvince());
        }

        /** Không ghi số điện thoại hay địa chỉ. */
        @Override
        public String toString() {
            return "RestaurantInfo[id=" + id + ", ownerId=" + ownerId + "]";
        }
    }

    public static AdminDishView of(DishView dish, DishRequestType requestType, Restaurant restaurant) {
        return new AdminDishView(dish.id(), dish.version(), dish.restaurantId(), dish.name(), dish.description(),
                dish.price(), dish.categoryId(), dish.categoryName(), dish.approvalStatus(), dish.reviewNote(),
                dish.reviewedBy(), dish.reviewedAt(), dish.available(), dish.submittedAt(), dish.createdAt(),
                dish.updatedAt(), requestType, RestaurantInfo.from(restaurant));
    }

    /**
     * Chỉ ghi mã, phiên bản, quán và trạng thái: Spring ghi {@code toString()} của thân phản hồi ở DEBUG. JSON trả ra
     * không đổi.
     */
    @Override
    public String toString() {
        return "AdminDishView[id=" + id + ", version=" + version + ", restaurantId=" + restaurantId
                + ", approvalStatus=" + approvalStatus + "]";
    }
}
