package vn.giaodoan.event.consumer;

/**
 * Thông điệp không hợp lệ (JSON hỏng, thiếu hoặc sai trường bắt buộc). Lỗi KHÔNG thử lại: bộ xử lý lỗi đẩy thẳng thông
 * điệp vào topic thông điệp hỏng {@code <topic>.<group>.DLT} ngay lần đầu (research.md D138).
 */
public class InvalidEventException extends RuntimeException {

    public InvalidEventException(String message) {
        super(message);
    }

    public InvalidEventException(String message, Throwable cause) {
        super(message, cause);
    }
}
