package vn.giaodoan.flashsale.item;

/**
 * Trạng thái đăng ký món (cột {@code status}, {@code ck_flash_sale_items_status} của {@code V1}). {@code REMOVED} có sẵn
 * trong cấu trúc nhưng ở tính năng 013 KHÔNG có luồng nào tạo ra nó (gỡ món là UC35.3, thuộc tầng sau).
 */
public enum ItemStatus {
    /** Chờ Admin duyệt. */
    PENDING,
    /** Được bán: bộ lập lịch nạp vào Redis khi phiên tới cửa sổ nạp. */
    APPROVED,
    /** Bị từ chối kèm lý do: trạng thái cuối, không đăng ký lại (FR-212). */
    REJECTED,
    /** Admin gỡ sau khi duyệt (chưa có luồng ở 013). */
    REMOVED
}
