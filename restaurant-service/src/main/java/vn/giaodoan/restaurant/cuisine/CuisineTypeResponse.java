package vn.giaodoan.restaurant.cuisine;

/**
 * Một loại hình quán trong danh sách công khai (contracts/restaurant-api.md mục 1). Không lộ {@code is_active}.
 */
public record CuisineTypeResponse(Short id, String name, String slug, String icon, Short displayOrder) {

    public static CuisineTypeResponse from(CuisineType type) {
        return new CuisineTypeResponse(type.getId(), type.getName(), type.getSlug(), type.getIcon(),
                type.getDisplayOrder());
    }
}
