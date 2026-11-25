package vn.giaodoan.restaurant.cuisine;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Loại hình quán (bảng {@code cuisine_types}, 12 dòng nạp ở V2). Chỉ đọc ở tính năng 004. {@code id} và
 * {@code display_order} là SMALLINT nên phải là {@code Short}: {@code Integer} làm Hibernate {@code validate} báo lỗi.
 */
@Entity
@Table(name = "cuisine_types")
public class CuisineType {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Short id;

    @Column(name = "name", nullable = false, length = 50)
    private String name;

    @Column(name = "slug", nullable = false, length = 50)
    private String slug;

    @Column(name = "icon", nullable = false, length = 100)
    private String icon;

    @Column(name = "display_order", nullable = false)
    private Short displayOrder;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    protected CuisineType() {
    }

    public Short getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getSlug() {
        return slug;
    }

    public String getIcon() {
        return icon;
    }

    public Short getDisplayOrder() {
        return displayOrder;
    }

    public boolean isActive() {
        return active;
    }
}
