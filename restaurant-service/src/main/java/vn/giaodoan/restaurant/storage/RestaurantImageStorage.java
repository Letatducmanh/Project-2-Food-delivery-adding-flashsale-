package vn.giaodoan.restaurant.storage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;

import org.springframework.stereotype.Component;
import vn.giaodoan.restaurant.config.DishImageProperties;

/**
 * Kho ảnh quán trên đĩa (tính năng 007, research.md D67): kho CON {@value #SUBDIRECTORY} nằm trong thư mục
 * {@code app.dish-images.dir} của kho ảnh món, cùng volume, cùng giới hạn {@code app.dish-images.max-file-bytes}
 * (5 MiB) và cùng cách ghi {@code .part} rồi đổi tên nguyên tử của {@link FileStore}. Không thêm thuộc tính cấu hình.
 * Tên lưu {@code <UUID>.<jpg|png>}, đuôi chỉ suy từ loại nội dung đã xác định bằng dấu hiệu đầu tệp; tên tệp gốc không
 * được lưu ở đâu cả (bảng {@code restaurants} chỉ giữ khóa ở {@code logo_url}, {@code cover_image_url}).
 *
 * <p>Vì {@link FileStore#delete} và {@code resolve} chỉ nhận khóa là con trực tiếp của thư mục gốc, kho này không xóa
 * hay đọc được tệp của kho ảnh món ở thư mục cha, và ngược lại. Việc kiểm loại JPEG hoặc PNG dùng lại
 * {@link DishImageStorage#isAllowedImage(DetectedType)}.
 */
@Component
public class RestaurantImageStorage extends FileStore {

    /** Tên thư mục con của kho ảnh quán trong thư mục kho ảnh món. */
    public static final String SUBDIRECTORY = "restaurants";

    public RestaurantImageStorage(DishImageProperties properties) {
        super(properties.dir().resolve(SUBDIRECTORY), properties.maxFileBytes(), "ảnh quán");
    }

    /**
     * Dung lượng tệp theo khóa, để đường phục vụ ảnh đặt {@code Content-Length} (contracts/public-image-api.md mục 3).
     * Tệp không còn thì {@link FileMissingException}; lỗi hệ thống tệp khác cũng coi như tệp không đọc được. Không log.
     */
    public long size(String key) {
        try {
            return Files.size(resolve(key));
        } catch (IOException | UncheckedIOException e) {
            throw new FileMissingException();
        }
    }
}
