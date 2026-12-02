package vn.giaodoan.restaurant.cuisine;

import java.util.Objects;
import java.util.stream.Stream;

/**
 * Một loại hình quán trong danh sách công khai (contracts/restaurant-api.md mục 1). Không lộ {@code is_active}.
 */
public record CuisineTypeResponse(Short id, String name, String slug, String icon, Short displayOrder) {

    public static CuisineTypeResponse from(CuisineType type) {
        return new CuisineTypeResponse(type.getId(), type.getName(), type.getSlug(), type.getIcon(),
                type.getDisplayOrder());
    }

    /**
     * Mọi trường đều {@code NOT NULL} ở {@code V1}: bản đệm thiếu một trường là bản hỏng. Hàm tĩnh để không thành một
     * trường JSON.
     */
    static boolean isComplete(CuisineTypeResponse type) {
        return Stream.of(type.id, type.name, type.slug, type.icon, type.displayOrder).allMatch(Objects::nonNull);
    }
}
