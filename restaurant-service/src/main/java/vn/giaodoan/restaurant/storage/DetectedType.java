package vn.giaodoan.restaurant.storage;

import java.util.Optional;

/**
 * Loại nội dung tệp đã xác định bằng dấu hiệu đầu tệp, cùng đuôi tên tệp lưu. Đuôi suy ra CHỈ từ loại nội dung qua bảng
 * cố định dưới đây, không bao giờ từ tên hay đuôi tệp người dùng đặt (research.md D1).
 *
 * @param contentType {@code application/pdf}, {@code image/jpeg} hoặc {@code image/png}
 * @param extension   {@code pdf}, {@code jpg} hoặc {@code png} (không có dấu chấm)
 */
public record DetectedType(String contentType, String extension) {

    public static final DetectedType PDF = new DetectedType("application/pdf", "pdf");
    public static final DetectedType JPEG = new DetectedType("image/jpeg", "jpg");
    public static final DetectedType PNG = new DetectedType("image/png", "png");

    /** Tìm loại theo chuỗi loại nội dung (đã chuẩn hóa chữ thường, không tham số); không thuộc ba loại thì rỗng. */
    public static Optional<DetectedType> forContentType(String contentType) {
        if (contentType == null) {
            return Optional.empty();
        }
        return switch (contentType) {
            case "application/pdf" -> Optional.of(PDF);
            case "image/jpeg" -> Optional.of(JPEG);
            case "image/png" -> Optional.of(PNG);
            default -> Optional.empty();
        };
    }
}
