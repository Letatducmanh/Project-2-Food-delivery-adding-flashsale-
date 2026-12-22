package vn.giaodoan.flashsale.lifecycle;

/**
 * Lượt nạp không hoàn tất vì Redis lỗi, hoặc restaurant-service không dùng được hay trả lỗi hợp đồng (FR-304; research.md
 * D194). Phiên GIỮ {@code SCHEDULED} và phần chưa nạp được làm lại ở lượt sau. Thông điệp chỉ nêu loại lỗi, không dữ liệu
 * của yêu cầu hay phản hồi.
 */
public class LoadFailedException extends RuntimeException {

    public LoadFailedException(String message, Throwable cause) {
        super(message, cause);
    }
}
