package vn.giaodoan.restaurant.menu;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MultipartFile;
import vn.giaodoan.restaurant.restaurant.InputNormalizer;
import vn.giaodoan.restaurant.storage.DetectedType;
import vn.giaodoan.restaurant.storage.DishImageStorage;
import vn.giaodoan.restaurant.storage.FileTypeDetector;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;
import vn.giaodoan.restaurant.web.FieldError;

/**
 * Biểu mẫu thêm món ({@code POST /restaurants/me/dishes}, {@code multipart/form-data}; contracts/menu-api.md mục 2). Chỉ
 * gom dữ liệu thô đã gắn từ các phần của biểu mẫu; mọi trường là chuỗi nên việc gắn dữ liệu không bao giờ lỗi kiểu và
 * lỗi được báo theo từng trường ở đây. Mã quán không có trong biểu mẫu (lấy từ {@code X-User-Id}, FR-002): phần
 * {@code restaurantId} hay {@code ownerId} do người gọi gửi không có trường nào để gắn nên bị bỏ qua.
 *
 * <p>Thứ tự kiểm (mọi bước xong trước khi ghi bất kỳ tệp nào): {@link #validateFields()} (trường chữ, định dạng
 * {@code categoryId} và sự có mặt của ảnh, {@code 400}) → {@link #checkImageSize} ({@code 413}) →
 * {@link #detectImageType} (ảnh rỗng hoặc loại theo NỘI DUNG, {@code 400}).
 *
 * @param price      chuỗi chữ số; kiểm ở {@link #validateFields()}
 * @param categoryId tùy chọn; chuỗi chữ số, rỗng nghĩa là không chọn danh mục
 */
public record DishForm(
        String name,
        String description,
        String price,
        String categoryId,
        MultipartFile image) {

    public static final String IMAGE_FIELD = "image";
    public static final String CATEGORY_FIELD = "categoryId";

    private static final Logger log = LoggerFactory.getLogger(DishForm.class);
    private static final Pattern DIGITS = Pattern.compile("[0-9]{1,18}");

    /** Dữ liệu chữ đã kiểm tra và chuẩn hóa; {@code categoryId} là {@code null} khi không chọn danh mục. */
    public record Valid(String name, String description, long price, Long categoryId) {
    }

    /**
     * Che ảnh và mô tả (tránh lộ vào log): ảnh chỉ ghi dung lượng, không ghi byte, nội dung hay tên tệp gốc; mô tả ghi
     * {@code [ẩn]}, cùng cách che với {@code SubmitRestaurantForm}.
     */
    @Override
    public String toString() {
        return "DishForm[name=" + name + ", description=[ẩn], price=" + price + ", categoryId=" + categoryId
                + ", image=" + (image == null ? "null" : image.getSize() + " byte") + "]";
    }

    /**
     * Bước 1: kiểm trường chữ và sự có mặt của ảnh; gom MỌI lỗi thành {@code 400 VALIDATION_ERROR} với {@code errors[]}
     * theo từng trường ({@code name}, {@code description}, {@code price}, {@code categoryId}, {@code image}).
     * {@code categoryId} ở đây chỉ kiểm định dạng; việc nó thuộc quán nào kiểm sau, khi đã có quán.
     */
    public Valid validateFields() {
        List<FieldError> errors = new ArrayList<>();

        String trimmedName = checkName(errors, name);
        String normalisedDescription = checkDescription(errors, description);

        OptionalLong parsedPrice = InputNormalizer.parsePrice(price);
        if (parsedPrice.isEmpty()) {
            errors.add(new FieldError("price", "Giá phải là số nguyên đồng từ " + InputNormalizer.MIN_PRICE + " đến "
                    + InputNormalizer.MAX_PRICE));
        }

        Long category = null;
        String rawCategory = categoryId == null ? "" : categoryId.strip();
        if (!rawCategory.isEmpty()) {
            if (DIGITS.matcher(rawCategory).matches()) {
                category = Long.parseLong(rawCategory);
            } else {
                errors.add(new FieldError(CATEGORY_FIELD, "Danh mục không hợp lệ"));
            }
        }

        if (image == null) {
            errors.add(new FieldError(IMAGE_FIELD, "Thiếu ảnh món"));
        }

        throwIfErrors(errors);
        return new Valid(trimmedName, normalisedDescription, parsedPrice.getAsLong(), category);
    }

    /** Bước 2: ảnh vượt {@code maxBytes} thì {@code 413 PAYLOAD_TOO_LARGE} với {@code errors[].field = image}. */
    public void checkImageSize(long maxBytes) {
        checkSize(image, maxBytes);
    }

    /**
     * Bước 3: loại ảnh theo nội dung thật (dấu hiệu đầu tệp); chỉ JPEG và PNG. Ảnh rỗng, PDF, tệp chữ đặt đuôi ảnh hoặc
     * loại khai báo mâu thuẫn với nội dung đều là {@code 400} tại {@code image}.
     */
    public DetectedType detectImageType(FileTypeDetector detector) {
        return detectType(image, detector);
    }

    // ----- dùng chung với EditDishForm -----

    /** Tên đã bỏ khoảng trắng hai đầu; trống hoặc quá dài thì thêm lỗi tại {@code name}. */
    static String checkName(List<FieldError> errors, String raw) {
        String trimmed = InputNormalizer.text(raw);
        if (InputNormalizer.dishName(raw).isEmpty()) {
            errors.add(new FieldError("name", trimmed.isEmpty() ? "Tên món không được để trống"
                    : "Tên món tối đa " + InputNormalizer.DISH_NAME_MAX_LENGTH + " ký tự"));
        }
        return trimmed;
    }

    /** Mô tả đã chuẩn hóa ({@code null} khi trống); quá dài thì thêm lỗi tại {@code description}. */
    static String checkDescription(List<FieldError> errors, String raw) {
        String normalised = InputNormalizer.dishDescription(raw);
        if (InputNormalizer.descriptionTooLong(normalised)) {
            errors.add(new FieldError("description",
                    "Mô tả tối đa " + InputNormalizer.DESCRIPTION_MAX_LENGTH + " ký tự"));
        }
        return normalised;
    }

    /** Dùng lại ở tính năng 007 (ảnh quán): cùng kiểm dung lượng và thông điệp "Ảnh vượt quá …". */
    public static void checkSize(MultipartFile image, long maxBytes) {
        if (image.getSize() > maxBytes) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, ErrorCode.PAYLOAD_TOO_LARGE, "Tệp tải lên quá lớn",
                    List.of(new FieldError(IMAGE_FIELD, "Ảnh vượt quá " + describeLimit(maxBytes))));
        }
    }

    /** Dùng lại ở tính năng 007 (ảnh quán): cùng kiểm loại theo nội dung thật và thông điệp lỗi tại {@code image}. */
    public static DetectedType detectType(MultipartFile image, FileTypeDetector detector) {
        if (image.isEmpty()) {
            throw imageError("Ảnh không được rỗng");
        }
        DetectedType detected;
        try (InputStream in = image.getInputStream()) {
            detected = detector.detect(in, image.getContentType()).orElse(null);
        } catch (IOException | UncheckedIOException e) {
            log.error("Không đọc được ảnh tải lên ({})", e.getClass().getSimpleName());
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR,
                    "Đã xảy ra lỗi, vui lòng thử lại sau");
        }
        if (detected == null || !DishImageStorage.isAllowedImage(detected)) {
            throw imageError(DishImageStorage.IMAGE_TYPE_MESSAGE);
        }
        return detected;
    }

    private static ApiException imageError(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ",
                List.of(new FieldError(IMAGE_FIELD, message)));
    }

    static void throwIfErrors(List<FieldError> errors) {
        if (!errors.isEmpty()) {
            throw validationError(errors);
        }
    }

    static ApiException validationError(List<FieldError> errors) {
        return new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ", errors);
    }

    private static String describeLimit(long bytes) {
        long mib = 1024L * 1024L;
        return bytes % mib == 0 ? (bytes / mib) + " MiB" : bytes + " byte";
    }
}
