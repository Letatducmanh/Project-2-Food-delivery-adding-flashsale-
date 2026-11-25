package vn.giaodoan.restaurant.restaurant;

/** Một loại hình của quán trong {@link RestaurantView} (contracts/restaurant-api.md mục 0). {@code position}: 1 là chính. */
public record CuisineView(Short id, String name, String slug, String icon, Short position) {
}
