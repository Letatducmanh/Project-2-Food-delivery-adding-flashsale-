package vn.giaodoan.restaurant.cache;

/**
 * Tên khóa Redis của restaurant-service (data-model.md mục 3). Mã quán nhận dạng số đã phân tích nên đường dẫn
 * {@code /restaurants/007} và {@code /restaurants/7} dùng chung một khóa.
 */
public final class PublicCacheKeys {

    /** Đệm danh sách loại hình. */
    public static final String CUISINE_TYPES = "cuisine-types::all";

    private PublicCacheKeys() {
    }

    /** Đệm chi tiết quán. */
    public static String detail(long restaurantId) {
        return "restaurant:detail::" + restaurantId;
    }

    /** Đệm thực đơn của quán. */
    public static String menu(long restaurantId) {
        return "restaurant:menu::" + restaurantId;
    }

    /** Số thế hệ của quán: tăng mỗi lần làm mất hiệu lực, không đặt thời gian sống (research.md D41). */
    public static String generation(long restaurantId) {
        return "restaurant:gen::" + restaurantId;
    }

    /** Loại khóa (phần trước {@code ::}), dùng trong log. */
    static String kind(String key) {
        int separator = key.indexOf("::");
        return separator < 0 ? key : key.substring(0, separator);
    }
}
