package vn.giaodoan.restaurant.restaurant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

/**
 * Loại hình của nhà hàng (bảng {@code restaurant_cuisines}, V1): 1 hoặc 2 dòng mỗi quán. {@code position} là 1 (chính)
 * hoặc 2 (phụ) với {@code UNIQUE (restaurant_id, position)}. Không {@code @ManyToOne} và không {@code orphanRemoval}:
 * đổi loại hình bằng xóa hàng loạt rồi thêm lại (data-model.md mục 5), vì Hibernate flush INSERT trước DELETE sẽ vi
 * phạm {@code uq_restaurant_cuisines_position} nếu thay phần tử trong tập hợp.
 */
@Entity
@Table(name = "restaurant_cuisines")
@IdClass(RestaurantCuisineId.class)
public class RestaurantCuisine {

    @Id
    @Column(name = "restaurant_id", nullable = false)
    private Long restaurantId;

    @Id
    @Column(name = "cuisine_type_id", nullable = false)
    private Short cuisineTypeId;

    /** SMALLINT, CHECK {@code IN (1, 2)}. */
    @Column(name = "position", nullable = false)
    private Short position;

    protected RestaurantCuisine() {
    }

    public RestaurantCuisine(Long restaurantId, Short cuisineTypeId, Short position) {
        this.restaurantId = restaurantId;
        this.cuisineTypeId = cuisineTypeId;
        this.position = position;
    }

    public Long getRestaurantId() {
        return restaurantId;
    }

    public Short getCuisineTypeId() {
        return cuisineTypeId;
    }

    public Short getPosition() {
        return position;
    }
}
