package vn.giaodoan.order.flashsale;

/**
 * Phụ thuộc tạm thời không dùng được khi xử lý {@code FlashSaleReserved} (restaurant-service, Redis lấy mã đơn): thử lại
 * không giới hạn (tính năng 015, research.md D230). Đã làm sạch: không có {@code cause}, thông báo chỉ gồm mã giữ chỗ,
 * {@code eventId}, tên lớp lỗi gốc và SQLState.
 */
public class FlashSaleDependencyUnavailableException extends RuntimeException {

    public FlashSaleDependencyUnavailableException(String message) {
        super(message);
    }
}
