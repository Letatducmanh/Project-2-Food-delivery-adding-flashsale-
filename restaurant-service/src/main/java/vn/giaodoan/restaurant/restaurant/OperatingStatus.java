package vn.giaodoan.restaurant.restaurant;

/** Trạng thái nhận đơn, khớp {@code ck_restaurants_operating}; chỉ quán {@code APPROVED} mới được {@code OPEN}. */
public enum OperatingStatus {
    OPEN,
    PAUSED
}
