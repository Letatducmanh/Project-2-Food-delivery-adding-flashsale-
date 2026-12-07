package vn.giaodoan.restaurant.restaurant;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import vn.giaodoan.restaurant.config.DishImageProperties;
import vn.giaodoan.restaurant.menu.DishImageService;
import vn.giaodoan.restaurant.storage.DetectedType;
import vn.giaodoan.restaurant.storage.FileTypeDetector;
import vn.giaodoan.restaurant.storage.RestaurantImageStorage;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;
import vn.giaodoan.restaurant.web.FieldError;

/**
 * Logo, ảnh bìa và mô tả của chủ quán (tính năng 007, research.md D65, D66; contracts/merchant-media-api.md mục 2 đến 5). Hàm này
 * KHÔNG gắn {@code @Transactional}: tệp được ghi vào kho ngoài giao dịch, phần ghi DB ở {@link RestaurantMediaWriter}.
 * Đặt ảnh theo các bậc của hợp đồng: biểu mẫu (bậc 2–4) → quán tồn tại, đọc KHÔNG khóa (bậc 5, để không ghi tệp vô ích)
 * → ghi tệp → giao dịch (bậc 6–8). Mọi lỗi sau khi tệp mới đã ghi đều xóa tệp mới rồi ném lại. Không bao giờ ghi log
 * khóa tệp hay tên tệp gốc; không bao giờ ghi log nội dung mô tả.
 */
@Service
public class MerchantRestaurantMediaService {

    private static final Logger log = LoggerFactory.getLogger(MerchantRestaurantMediaService.class);

    /** {@code version} của đường xóa ảnh: số nguyên không âm vừa 64 bit (contracts mục 3). */
    private static final Pattern DIGITS = Pattern.compile("[0-9]+");

    private final RestaurantRepository restaurants;
    private final RestaurantMediaWriter writer;
    private final RestaurantImageStorage storage;
    private final FileTypeDetector detector;
    private final DishImageProperties imageProperties;
    private final RestaurantImageService images;

    public MerchantRestaurantMediaService(RestaurantRepository restaurants, RestaurantMediaWriter writer,
            RestaurantImageStorage storage, FileTypeDetector detector, DishImageProperties imageProperties,
            RestaurantImageService images) {
        this.restaurants = restaurants;
        this.writer = writer;
        this.storage = storage;
        this.detector = detector;
        this.imageProperties = imageProperties;
        this.images = images;
    }

    /**
     * M1, M4: đặt hoặc thay ảnh.
     *
     * @param imageParts số phần tệp tên {@code image} của yêu cầu (hai phần trở lên là lỗi bậc 2)
     */
    public RestaurantView setImage(long ownerId, ImageSlot slot, RestaurantImageForm form, int imageParts) {
        long version = form.validateFields(imageParts);
        form.checkImageSize(imageProperties.maxFileBytes());
        DetectedType type = form.detectImageType(detector);
        if (restaurants.findByOwnerId(ownerId).isEmpty()) {
            throw notSubmitted();
        }

        String newKey = store(form.image(), type);
        try {
            return slot == ImageSlot.LOGO ? writer.setLogo(ownerId, version, newKey)
                    : writer.setCover(ownerId, version, newKey);
        } catch (RuntimeException e) {
            // Giao dịch tự xóa tệp mới khi không commit; xóa lại ở đây phủ lỗi trước khi giao dịch bắt đầu.
            deleteQuietly(newKey);
            throw e;
        }
    }

    /** M2, M5: xóa ảnh; {@code versionValues} là mọi giá trị của tham số {@code version} (vắng là {@code null}). */
    public RestaurantView clearImage(long ownerId, ImageSlot slot, String[] versionValues) {
        long version = parseVersion(versionValues);
        return slot == ImageSlot.LOGO ? writer.clearLogo(ownerId, version) : writer.clearCover(ownerId, version);
    }

    /** M3, M6: ảnh của chính chủ quán ở mọi trạng thái hồ sơ, chế độ đệm riêng tư. */
    public ResponseEntity<InputStreamResource> viewImage(long ownerId, ImageSlot slot, String ifNoneMatch) {
        Restaurant restaurant = restaurants.findByOwnerId(ownerId).orElseThrow(
                MerchantRestaurantMediaService::notSubmitted);
        String key = slot.keyOf(restaurant);
        if (key == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, ErrorCode.RESTAURANT_NOT_FOUND, slot.missingMessage());
        }
        return images.serve(key, restaurant.getId(), DishImageService.Mode.PRIVATE, ifNoneMatch);
    }

    /**
     * M7: đặt, sửa hoặc xóa mô tả. Bậc 2: thân, {@code version}, kiểu {@code description} (gom lỗi); bậc 3: chuẩn hóa D74
     * ({@code 400} tại {@code description}); rồi giao dịch: trống sau chuẩn hóa là xóa (W23), còn lại là đặt (W22).
     */
    public RestaurantView setDescription(long ownerId, RestaurantDescriptionRequest request) {
        List<FieldError> typeErrors = RestaurantDescriptionRequest.typeErrors(request);
        if (!typeErrors.isEmpty()) {
            throw invalid(typeErrors);
        }
        long version = request.parsedVersion().getAsLong();
        InputNormalizer.RestaurantDescription normalized = InputNormalizer.restaurantDescription(
                request.rawDescription());
        if (!normalized.errors().isEmpty()) {
            throw invalid(normalized.errors());
        }
        return normalized.value() == null ? writer.clearDescription(ownerId, version)
                : writer.setDescription(ownerId, version, normalized.value());
    }

    private static ApiException invalid(List<FieldError> errors) {
        return new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ", errors);
    }

    private static long parseVersion(String[] values) {
        if (values != null && values.length == 1 && DIGITS.matcher(values[0]).matches()) {
            try {
                return Long.parseLong(values[0]);
            } catch (NumberFormatException tooLarge) {
                // vượt phạm vi 64 bit
            }
        }
        throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ",
                List.of(new FieldError(RestaurantImageForm.VERSION_FIELD, RestaurantImageForm.VERSION_MESSAGE)));
    }

    private static ApiException notSubmitted() {
        return new ApiException(HttpStatus.NOT_FOUND, ErrorCode.RESTAURANT_NOT_FOUND, "Bạn chưa nộp hồ sơ nhà hàng");
    }

    private String store(MultipartFile file, DetectedType type) {
        try (InputStream in = file.getInputStream()) {
            return storage.store(in, type).key();
        } catch (IOException e) {
            log.error("Không đọc được ảnh quán tải lên ({})", e.getClass().getSimpleName());
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR,
                    "Đã xảy ra lỗi, vui lòng thử lại sau");
        }
    }

    private void deleteQuietly(String key) {
        try {
            storage.delete(key);
        } catch (RuntimeException e) {
            log.error("Không dọn được tệp của lần đặt ảnh quán lỗi ({})", e.getClass().getSimpleName());
        }
    }
}
