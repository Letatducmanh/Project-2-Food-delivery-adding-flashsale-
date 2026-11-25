package vn.giaodoan.restaurant.storage;

/**
 * Tệp đã ghi vào kho.
 *
 * @param key         khóa tương đối {@code <UUID>.<pdf|jpg|png>} trong thư mục gốc của kho (không phải đường dẫn tuyệt đối)
 * @param contentType loại nội dung đã nhận diện
 * @param sizeBytes   số byte đã ghi
 */
public record StoredFile(String key, String contentType, long sizeBytes) {
}
