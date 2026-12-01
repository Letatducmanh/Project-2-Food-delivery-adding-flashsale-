package vn.giaodoan.restaurant.menu;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MenuCategoryRepository extends JpaRepository<MenuCategory, Long> {

    /** Danh mục của một quán theo thứ tự hiển thị rồi {@code id} (FR-008, FR-009; không phân trang). */
    List<MenuCategory> findByRestaurantIdOrderByDisplayOrderAscIdAsc(Long restaurantId);

    /** Danh mục theo cặp {@code (id, restaurantId)}: không khớp nghĩa là không thuộc quán đó. */
    Optional<MenuCategory> findByIdAndRestaurantId(Long id, Long restaurantId);

    /** {@code display_order} lớn nhất của quán; {@code null} khi quán chưa có danh mục. */
    @Query("select max(c.displayOrder) from MenuCategory c where c.restaurantId = :restaurantId")
    Short findMaxDisplayOrder(@Param("restaurantId") Long restaurantId);

    /** Có danh mục trùng tên không phân biệt hoa thường trong cùng quán (kiểm sớm khi tạo). */
    @Query("select count(c) > 0 from MenuCategory c where c.restaurantId = :restaurantId "
            + "and lower(c.name) = lower(:name)")
    boolean existsByNameIgnoreCase(@Param("restaurantId") Long restaurantId, @Param("name") String name);

    /** Như {@link #existsByNameIgnoreCase} nhưng bỏ qua một danh mục (chính nó khi đổi tên). */
    @Query("select count(c) > 0 from MenuCategory c where c.restaurantId = :restaurantId "
            + "and lower(c.name) = lower(:name) and c.id <> :excludeId")
    boolean existsByNameIgnoreCaseExcluding(@Param("restaurantId") Long restaurantId, @Param("name") String name,
            @Param("excludeId") Long excludeId);

    /**
     * Xóa hàng loạt theo {@code (id, restaurantId)}: cơ sở dữ liệu tự chạy {@code ON DELETE SET NULL (category_id)} của
     * {@code fk_dishes_category}, không nạp từng món và không đổi trạng thái hay {@code submitted_at} của món (FR-010).
     * Trả số dòng đã xóa (0 nghĩa là không thuộc quán hoặc không tồn tại).
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from MenuCategory c where c.id = :id and c.restaurantId = :restaurantId")
    int deleteByIdAndRestaurantId(@Param("id") Long id, @Param("restaurantId") Long restaurantId);
}
