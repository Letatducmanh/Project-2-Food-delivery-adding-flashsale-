package vn.giaodoan.restaurant.menu;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

/**
 * Danh mục món của một quán (bảng {@code menu_categories}, V1; data-model.md mục 4). Khác loại hình quán. Tên không trùng
 * trong một quán, không phân biệt hoa thường ({@code uq_menu_categories_name_ci}, V3). Không {@code @Version}: bảng không
 * có cột {@code version}; trùng tên và thứ tự đồng thời được bảo vệ bằng khóa dòng nhà hàng và ràng buộc duy nhất.
 */
@Entity
@Table(name = "menu_categories")
public class MenuCategory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Cùng database với {@code restaurants}; giữ {@code Long}, không {@code @ManyToOne} (như {@code RestaurantDocument}). */
    @Column(name = "restaurant_id", nullable = false)
    private Long restaurantId;

    /** Đã bỏ khoảng trắng hai đầu và chuẩn hóa NFC; {@code VARCHAR(100)}. */
    @Column(name = "name", nullable = false, length = 100)
    private String name;

    /** {@code SMALLINT NOT NULL DEFAULT 0}: phải là {@code Short} (Integer làm Hibernate validate lỗi). */
    @Column(name = "display_order", nullable = false)
    private Short displayOrder;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected MenuCategory() {
    }

    public static MenuCategory create(Long restaurantId, String name, short displayOrder, Instant now) {
        MenuCategory category = new MenuCategory();
        category.restaurantId = restaurantId;
        category.name = name;
        category.displayOrder = displayOrder;
        category.createdAt = now;
        category.updatedAt = now;
        return category;
    }

    @PreUpdate
    void touchUpdatedAt() {
        this.updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public Long getRestaurantId() {
        return restaurantId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public short getDisplayOrder() {
        return displayOrder;
    }

    public void setDisplayOrder(short displayOrder) {
        this.displayOrder = displayOrder;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
