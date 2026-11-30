package vn.giaodoan.restaurant.menu;

import vn.giaodoan.restaurant.restaurant.Restaurant;

/** Món cùng quán chứa món ({@link DishRepository#findWithRestaurant}). */
public record DishWithRestaurant(Dish dish, Restaurant restaurant) {

    /** Không ghi dữ liệu của món hay quán (tránh lọt vào log). */
    @Override
    public String toString() {
        return "DishWithRestaurant[dishId=" + dish.getId() + ", restaurantId=" + restaurant.getId() + "]";
    }
}
