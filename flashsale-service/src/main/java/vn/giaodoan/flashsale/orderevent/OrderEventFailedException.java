package vn.giaodoan.flashsale.orderevent;

/**
 * "Lỗi khác" của bên nhận {@code order-events} đã được làm sạch (tính năng 015; research.md D232; FR-403): thông báo chỉ
 * gồm mã, {@code eventId}, tên lớp lỗi và SQLState; không giữ {@code cause}. Thử lại theo {@code app.consumer.retry.*} rồi
 * vào topic thông điệp hỏng.
 */
public class OrderEventFailedException extends RuntimeException {

    public OrderEventFailedException(String message) {
        super(message);
    }
}
