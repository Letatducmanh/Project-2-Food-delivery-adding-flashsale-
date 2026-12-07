package vn.giaodoan.restaurant.cache;

/**
 * Tên khóa Redis của restaurant-service (data-model.md mục 3). Mã quán nhận dạng số đã phân tích nên đường dẫn
 * {@code /restaurants/007} và {@code /restaurants/7} dùng chung một khóa.
 */
public final class PublicCacheKeys {

    /** Đệm danh sách loại hình. */
    public static final String CUISINE_TYPES = "cuisine-types::all";

    /** Phiên bản phong bì của bản đệm chi tiết quán: 2 vì thêm {@code hasLogo}, {@code hasCover}, {@code description}. */
    static final int DETAIL_ENVELOPE_VERSION = 2;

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

    /**
     * Phiên bản phong bì theo loại khóa (tính năng 007, research.md D72): chi tiết quán {@value #DETAIL_ENVELOPE_VERSION},
     * mọi loại khác (thực đơn, số thế hệ, danh sách loại hình) giữ 1.
     */
    static int envelopeVersion(String key) {
        return kind(key).equals("restaurant:detail") ? DETAIL_ENVELOPE_VERSION : CacheEnvelope.VERSION;
    }

    /** Loại khóa (phần trước {@code ::}), dùng trong log. */
    static String kind(String key) {
        int separator = key.indexOf("::");
        return separator < 0 ? key : key.substring(0, separator);
    }
}
