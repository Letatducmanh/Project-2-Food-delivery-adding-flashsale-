package vn.giaodoan.restaurant.menu;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

/**
 * Dựng {@link DishView} từ thực thể và tên danh mục (không bao giờ đưa khóa ảnh ra ngoài). Dùng lại ở các đường của chủ
 * quán (thêm, xem, sửa, đổi giá, đổi danh mục, còn món).
 */
@Component
public class DishViewMapper {

    private final MenuCategoryRepository categories;

    public DishViewMapper(MenuCategoryRepository categories) {
        this.categories = categories;
    }

    /** Dựng view khi đã biết tên danh mục ({@code null} khi món không có danh mục). */
    public DishView toView(Dish dish, String categoryName) {
        return new DishView(dish.getId(), dish.getVersion(), dish.getRestaurantId(), dish.getName(),
                dish.getDescription(), dish.getPrice(), dish.getCategoryId(),
                dish.getCategoryId() == null ? null : categoryName, dish.getApprovalStatus(), dish.getReviewNote(),
                dish.getReviewedBy(), text(dish.getReviewedAt()), dish.isAvailable(), text(dish.getSubmittedAt()),
                text(dish.getCreatedAt()), text(dish.getUpdatedAt()));
    }

    /** Tra tên danh mục của một món rồi dựng view. */
    public DishView toView(Dish dish) {
        String name = dish.getCategoryId() == null ? null
                : categories.findById(dish.getCategoryId()).map(MenuCategory::getName).orElse(null);
        return toView(dish, name);
    }

    /** Dựng view cho nhiều món bằng MỘT truy vấn danh mục, giữ nguyên thứ tự đầu vào. */
    public List<DishView> toViews(List<Dish> dishes) {
        List<Long> categoryIds = dishes.stream().map(Dish::getCategoryId).filter(java.util.Objects::nonNull).distinct()
                .toList();
        Map<Long, String> names = categoryIds.isEmpty() ? Map.of()
                : categories.findAllById(categoryIds).stream()
                        .collect(Collectors.toMap(MenuCategory::getId, MenuCategory::getName, (a, b) -> a));
        return dishes.stream()
                .map(dish -> toView(dish, dish.getCategoryId() == null ? null : names.get(dish.getCategoryId())))
                .toList();
    }

    private static String text(Instant instant) {
        return instant == null ? null : instant.toString();
    }
}
