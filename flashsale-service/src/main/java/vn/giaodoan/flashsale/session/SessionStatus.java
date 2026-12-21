package vn.giaodoan.flashsale.session;

/** Trạng thái phiên (cột {@code status}, ràng buộc {@code ck_flash_sale_sessions_status} của {@code V1}). */
public enum SessionStatus {
    /** Sắp diễn ra: Admin sửa, hủy được; Merchant đăng ký, Admin duyệt được. */
    SCHEDULED,
    /** Đang diễn ra: bộ lập lịch đã mở. */
    ACTIVE,
    /** Đã kết thúc. */
    ENDED,
    /** Đã hủy: khung giờ được giải phóng. */
    CANCELLED
}
