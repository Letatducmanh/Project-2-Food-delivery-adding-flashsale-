package vn.giaodoan.restaurant.menu;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import org.springframework.web.multipart.MultipartFile;
import vn.giaodoan.restaurant.storage.DetectedType;
import vn.giaodoan.restaurant.storage.FileTypeDetector;
import vn.giaodoan.restaurant.web.FieldError;

/**
 * Biểu mẫu sửa món ({@code PUT /restaurants/me/dishes/{dishId}}, {@code multipart/form-data}; contracts/menu-api.md mục
 * 4). Thay toàn bộ tên và mô tả (mô tả vắng hoặc rỗng nghĩa là xóa mô tả); {@code image} vắng nghĩa là giữ ảnh cũ. Không
 * có giá hay danh mục (đã có đường riêng): phần thừa bị bỏ qua. Mọi trường chữ là chuỗi nên việc gắn dữ liệu không lỗi
 * kiểu, lỗi được báo theo từng trường. Thứ tự kiểm như {@link DishForm}: {@link #validateFields()} (400) →
 * {@link #checkImageSize} (413) → {@link #detectImageType} (400); hai bước sau chỉ khi có ảnh.
 */
public record EditDishForm(
        String version,
        String name,
        String description,
        MultipartFile image) {

    private static final Pattern DIGITS = Pattern.compile("[0-9]{1,18}");

    /** Dữ liệu chữ đã kiểm tra và chuẩn hóa. */
    public record Valid(long version, String name, String description) {
    }

    /** Che ảnh và mô tả như {@link DishForm#toString()}. */
    @Override
    public String toString() {
        return "EditDishForm[version=" + version + ", name=" + name + ", description=[ẩn], image="
                + (image == null ? "null" : image.getSize() + " byte") + "]";
    }

    /** Bước 1: gom mọi lỗi của {@code version}, {@code name}, {@code description} thành {@code 400}. */
    public Valid validateFields() {
        List<FieldError> errors = new ArrayList<>();
        boolean validVersion = version != null && DIGITS.matcher(version).matches();
        if (!validVersion) {
            errors.add(new FieldError("version", "Thiếu số phiên bản hoặc không hợp lệ"));
        }
        String trimmedName = DishForm.checkName(errors, name);
        String normalisedDescription = DishForm.checkDescription(errors, description);
        DishForm.throwIfErrors(errors);
        return new Valid(Long.parseLong(version), trimmedName, normalisedDescription);
    }

    /** Bước 2, chỉ gọi khi có ảnh: quá {@code maxBytes} thì {@code 413} tại {@code image}. */
    public void checkImageSize(long maxBytes) {
        DishForm.checkSize(image, maxBytes);
    }

    /** Bước 3, chỉ gọi khi có ảnh: ảnh rỗng hoặc không phải JPEG, PNG theo nội dung thì {@code 400} tại {@code image}. */
    public DetectedType detectImageType(FileTypeDetector detector) {
        return DishForm.detectType(image, detector);
    }
}
