package vn.giaodoan.restaurant.restaurant;

/**
 * Hai vị trí ảnh của quán (tính năng 007, research.md D63): logo ({@code logo_url}) và ảnh bìa ({@code cover_image_url}).
 * Hai cột chỉ giữ KHÓA TỆP trong kho ảnh quán; khóa không bao giờ ra phản hồi. Thông điệp {@code 404} khi quán chưa có ảnh
 * theo contracts/merchant-media-api.md mục 4.
 */
public enum ImageSlot {

    LOGO("logo_url", "Quán chưa có logo"),
    COVER("cover_image_url", "Quán chưa có ảnh bìa");

    private final String column;
    private final String missingMessage;

    ImageSlot(String column, String missingMessage) {
        this.column = column;
        this.missingMessage = missingMessage;
    }

    /** Tên cột trong bảng {@code restaurants}; hằng trong mã, không nhận từ người gọi. */
    public String column() {
        return column;
    }

    /** Thông điệp {@code 404} khi quán có nhưng chưa có ảnh này (đường xem ảnh của chủ quán). */
    public String missingMessage() {
        return missingMessage;
    }

    /** Khóa tệp hiện tại của ảnh này ({@code null} khi chưa có). */
    public String keyOf(Restaurant restaurant) {
        return this == LOGO ? restaurant.getLogoKey() : restaurant.getCoverKey();
    }
}
