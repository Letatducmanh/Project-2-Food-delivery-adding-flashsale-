package vn.giaodoan.flashsale.release;

/**
 * Redis hoặc cơ sở dữ liệu không dùng được: bên nhận thử lại không giới hạn (tính năng 015, research.md D232, D244). Đã làm
 * sạch: không có {@code cause}, thông báo chỉ gồm mã, tên lớp lỗi gốc và SQLState.
 */
public class DependencyUnavailableException extends RuntimeException {

    public DependencyUnavailableException(String message) {
        super(message);
    }
}
