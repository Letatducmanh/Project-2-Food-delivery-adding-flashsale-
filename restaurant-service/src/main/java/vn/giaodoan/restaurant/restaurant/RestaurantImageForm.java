package vn.giaodoan.restaurant.restaurant;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MultipartFile;
import vn.giaodoan.restaurant.menu.DishForm;
import vn.giaodoan.restaurant.storage.DetectedType;
import vn.giaodoan.restaurant.storage.FileTypeDetector;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;
import vn.giaodoan.restaurant.web.FieldError;

/**
 * Biểu mẫu {@code multipart/form-data} của {@code PUT /restaurants/me/logo} và {@code /cover} (tính năng 007, D66, D68,
 * C3; contracts/merchant-media-api.md mục 2). {@code version} nhận dạng chuỗi để lỗi kiểu được báo theo trường. Thứ tự
 * kiểm theo bậc: {@link #validateFields(int)} (bậc 2, {@code 400}, gom mọi lỗi) → {@link #checkImageSize(long)} (bậc 3,
 * {@code 413}) → {@link #detectImageType(FileTypeDetector)} (bậc 4, {@code 400} tại {@code image}). Kiểm dung lượng và
 * loại dùng lại {@link DishForm#checkSize} và {@link DishForm#detectType} của 005. Không kiểm kích thước điểm ảnh (C1);
 * tên tệp gốc không được lưu hay ghi log.
 */
public record RestaurantImageForm(String version, MultipartFile image) {

    static final String VERSION_FIELD = "version";
    static final String VERSION_MESSAGE = "Thiếu số phiên bản hoặc không hợp lệ";
    static final String MISSING_IMAGE_MESSAGE = "Thiếu ảnh";
    /** Hai phần {@code image} trở lên (C3): hợp đồng chỉ chốt lỗi ở {@code image}, chưa chốt câu chữ. */
    static final String SEVERAL_IMAGES_MESSAGE = "Chỉ được gửi một ảnh";

    private static final Pattern DIGITS = Pattern.compile("[0-9]{1,18}");

    /** Che ảnh: chỉ ghi dung lượng, không tên tệp gốc. */
    @Override
    public String toString() {
        return "RestaurantImageForm[version=" + version + ", image="
                + (image == null ? "null" : image.getSize() + " byte") + "]";
    }

    /**
     * Bậc 2: {@code version} thiếu hoặc không phải 1–18 chữ số, thiếu phần {@code image}, hoặc {@code imageParts} lớn hơn
     * 1; gom mọi lỗi thành một {@code 400}. Trả {@code version} đã phân tích.
     *
     * @param imageParts số phần tệp tên {@code image} của yêu cầu
     */
    public long validateFields(int imageParts) {
        List<FieldError> errors = new ArrayList<>();
        boolean validVersion = version != null && DIGITS.matcher(version).matches();
        if (!validVersion) {
            errors.add(new FieldError(VERSION_FIELD, VERSION_MESSAGE));
        }
        if (imageParts > 1) {
            errors.add(new FieldError(DishForm.IMAGE_FIELD, SEVERAL_IMAGES_MESSAGE));
        } else if (image == null) {
            errors.add(new FieldError(DishForm.IMAGE_FIELD, MISSING_IMAGE_MESSAGE));
        }
        if (!errors.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ", errors);
        }
        return Long.parseLong(version);
    }

    /** Bậc 3: quá {@code maxBytes} thì {@code 413} tại {@code image} ("Ảnh vượt quá 5 MiB"), kể cả ảnh sai loại. */
    public void checkImageSize(long maxBytes) {
        DishForm.checkSize(image, maxBytes);
    }

    /** Bậc 4: rỗng, không phải JPEG hoặc PNG theo nội dung thật, hoặc khai báo mâu thuẫn thì {@code 400} tại {@code image}. */
    public DetectedType detectImageType(FileTypeDetector detector) {
        return DishForm.detectType(image, detector);
    }
}
