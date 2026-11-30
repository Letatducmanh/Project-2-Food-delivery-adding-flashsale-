package vn.giaodoan.restaurant.menu;

/** Danh mục trong phản hồi (contracts/menu-api.md mục 0). */
public record CategoryView(long id, String name, int displayOrder) {

    static CategoryView of(MenuCategory category) {
        return new CategoryView(category.getId(), category.getName(), category.getDisplayOrder());
    }
}
