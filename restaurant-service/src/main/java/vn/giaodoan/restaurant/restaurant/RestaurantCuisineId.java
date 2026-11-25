package vn.giaodoan.restaurant.restaurant;

import java.io.Serializable;
import java.util.Objects;

/** Khóa ghép {@code (restaurant_id, cuisine_type_id)} của {@code restaurant_cuisines}. */
public class RestaurantCuisineId implements Serializable {

    private Long restaurantId;
    private Short cuisineTypeId;

    public RestaurantCuisineId() {
    }

    public RestaurantCuisineId(Long restaurantId, Short cuisineTypeId) {
        this.restaurantId = restaurantId;
        this.cuisineTypeId = cuisineTypeId;
    }

    public Long getRestaurantId() {
        return restaurantId;
    }

    public Short getCuisineTypeId() {
        return cuisineTypeId;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof RestaurantCuisineId that
                && Objects.equals(restaurantId, that.restaurantId)
                && Objects.equals(cuisineTypeId, that.cuisineTypeId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(restaurantId, cuisineTypeId);
    }
}
