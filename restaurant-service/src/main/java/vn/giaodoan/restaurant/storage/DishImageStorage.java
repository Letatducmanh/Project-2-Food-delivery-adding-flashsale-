package vn.giaodoan.restaurant.storage;

import org.springframework.stereotype.Component;
import vn.giaodoan.restaurant.config.DishImageProperties;

/**
 * Kho ảnh món trên đĩa (tính năng 005, research.md D25): thư mục {@code app.dish-images.dir}, tối đa
 * {@code app.dish-images.max-file-bytes} (5 MiB) mỗi ảnh, tách khỏi kho giấy tờ. Dùng chung cách ghi {@code .part} rồi
 * đổi tên nguyên tử với {@link FileStore}. Tên lưu {@code <UUID>.<jpg|png>}, đuôi chỉ suy từ loại nội dung đã xác định
 * bằng dấu hiệu đầu tệp. Tên tệp gốc của người gửi KHÔNG được lưu ở đâu cả (bảng {@code dishes} chỉ giữ khóa).
 *
 * <p>Ảnh món chỉ nhận JPEG và PNG: {@link FileTypeDetector} của 004 nhận ra thêm PDF, nên PDF bị loại ở
 * {@link #isAllowedImage(DetectedType)}.
 */
@Component
public class DishImageStorage extends FileStore {

    /** Thông điệp lỗi tại trường {@code image} khi tệp không phải JPEG hoặc PNG. */
    public static final String IMAGE_TYPE_MESSAGE = "Ảnh phải là JPEG hoặc PNG";

    public DishImageStorage(DishImageProperties properties) {
        super(properties.dir(), properties.maxFileBytes(), "ảnh món");
    }

    /** Ảnh món chỉ nhận {@link DetectedType#JPEG} và {@link DetectedType#PNG}; PDF và loại khác bị từ chối. */
    public static boolean isAllowedImage(DetectedType type) {
        return DetectedType.JPEG.equals(type) || DetectedType.PNG.equals(type);
    }
}
