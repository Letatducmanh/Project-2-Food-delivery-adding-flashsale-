package vn.giaodoan.restaurant.menu;

/**
 * Trạng thái duyệt của món ({@code dishes.approval_status}, V1: {@code ck_dishes_approval}). Không dùng lại
 * {@code ApprovalStatus} của nhà hàng vì thiếu {@code REMOVED}.
 */
public enum DishStatus {
    /** Chờ Admin duyệt; ẩn với khách; chủ quán khóa sửa, đổi giá, đổi danh mục, còn/hết (chỉ xóa được). */
    PENDING,
    /** Đã duyệt; hiển thị với khách khi chưa xóa mềm. */
    APPROVED,
    /** Bị Admin từ chối kèm lý do; chủ quán sửa hoặc đổi giá để gửi lại. */
    REJECTED,
    /** Bị Admin gỡ vì vi phạm kèm lý do; trạng thái cuối, chỉ xóa mềm được. */
    REMOVED
}
