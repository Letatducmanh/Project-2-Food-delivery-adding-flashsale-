package vn.giaodoan.restaurant.menu;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.OptionalLong;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.InputStreamResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import vn.giaodoan.restaurant.config.DishImageProperties;
import vn.giaodoan.restaurant.restaurant.Restaurant;
import vn.giaodoan.restaurant.security.CurrentUser;
import vn.giaodoan.restaurant.storage.DetectedType;
import vn.giaodoan.restaurant.storage.DishImageStorage;
import vn.giaodoan.restaurant.storage.FileTypeDetector;
import vn.giaodoan.restaurant.storage.StoredFile;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;
import vn.giaodoan.restaurant.web.FieldError;
import vn.giaodoan.restaurant.web.PageResponse;

/**
 * Các thao tác của chủ quán trên món của chính quán mình (quán suy ra từ {@code X-User-Id}, không nhận mã quán từ người
 * gọi; mọi thao tác đi qua {@link MerchantMenuGuard}). Phần thêm món ({@link #create}) theo research.md D2 của 004: kiểm
 * tra và ghi tệp NGOÀI giao dịch DB (hàm này không gắn {@code @Transactional}), phần ghi DB ở bean riêng
 * {@link DishWriter} trong một giao dịch hẹp.
 *
 * <p>Mã món không phải số nguyên dương 64 bit, món không thuộc quán hoặc đã xóa mềm cho CÙNG {@code 404 DISH_NOT_FOUND}
 * (FR-003): không phân biệt được "không có" với "của người khác".
 */
@Service
public class MerchantDishService {

    private static final Logger log = LoggerFactory.getLogger(MerchantDishService.class);
    private static final Pattern POSITIVE_INTEGER = Pattern.compile("[1-9][0-9]{0,18}");

    private final MerchantMenuGuard guard;
    private final DishRepository dishes;
    private final MenuCategoryRepository categories;
    private final DishWriter writer;
    private final DishViewMapper mapper;
    private final DishImageStorage storage;
    private final DishImageService images;
    private final FileTypeDetector detector;
    private final DishImageProperties imageProperties;

    public MerchantDishService(MerchantMenuGuard guard, DishRepository dishes, MenuCategoryRepository categories,
            DishWriter writer, DishViewMapper mapper, DishImageStorage storage, DishImageService images,
            FileTypeDetector detector, DishImageProperties imageProperties) {
        this.guard = guard;
        this.dishes = dishes;
        this.categories = categories;
        this.writer = writer;
        this.mapper = mapper;
        this.storage = storage;
        this.images = images;
        this.detector = detector;
        this.imageProperties = imageProperties;
    }

    // ----- thêm món (đường 7) -----

    /**
     * Thêm món. Thứ tự kiểm (contracts/menu-api.md mục 2): trường chữ và sự có mặt của ảnh (400) → kích thước ảnh (413)
     * → loại ảnh theo nội dung thật (400) → quán (404, 409) và danh mục (400 tại {@code categoryId}) → ghi tệp → giao
     * dịch DB. Mọi kiểm tra xong trước khi ghi bất kỳ tệp nào. Lỗi ở bất kỳ bước nào sau khi ghi tệp đều xóa tệp mới.
     */
    public DishView create(CurrentUser user, DishForm form) {
        DishForm.Valid data = form.validateFields();
        form.checkImageSize(imageProperties.maxFileBytes());
        DetectedType type = form.detectImageType(detector);

        Restaurant restaurant = guard.requireApproved(user);
        String categoryName = null;
        if (data.categoryId() != null) {
            categoryName = categories.findByIdAndRestaurantId(data.categoryId(), restaurant.getId())
                    .orElseThrow(MerchantDishService::unknownCategory).getName();
        }

        StoredFile stored = store(form.image(), type);
        try {
            Dish created = writer.create(restaurant.getId(), data.name(), data.description(), data.categoryId(),
                    data.price(), stored);
            return mapper.toView(created, categoryName);
        } catch (DataIntegrityViolationException e) {
            // Thường giao dịch hẹp đã tự xóa tệp ở afterCompletion; xóa lại ở đây phủ các lỗi trước khi giao dịch bắt đầu.
            deleteQuietly(stored);
            if (violates(e, "fk_dishes_category")) {
                throw unknownCategory();
            }
            throw e;
        } catch (RuntimeException e) {
            deleteQuietly(stored);
            throw e;
        }
    }

    // ----- sửa món và đổi danh mục (đường 9, 11) -----

    /**
     * Sửa tên, mô tả, ảnh (contracts/menu-api.md mục 4). Dữ liệu và ảnh sai (400, 413) kiểm trước mọi truy vấn; rồi quán
     * (404, 409) → ghi ảnh mới nếu có, NGOÀI giao dịch → giao dịch DB ({@link DishWriter#edit}: món, {@code version},
     * trạng thái). Mọi lỗi sau khi ghi ảnh đều xóa ảnh mới; ảnh cũ do {@link DishWriter} xóa sau khi commit. Không gắn
     * {@code @Transactional}.
     */
    public DishView edit(CurrentUser user, String rawDishId, EditDishForm form) {
        EditDishForm.Valid data = form.validateFields();
        DetectedType type = null;
        if (form.image() != null) {
            form.checkImageSize(imageProperties.maxFileBytes());
            type = form.detectImageType(detector);
        }

        Restaurant restaurant = guard.requireApproved(user);
        long dishId = requiredId(rawDishId);

        StoredFile stored = type == null ? null : store(form.image(), type);
        Dish edited;
        try {
            edited = writer.edit(restaurant.getId(), dishId, data.version(), data.name(), data.description(), stored);
        } catch (RuntimeException e) {
            // Giao dịch hẹp tự xóa ảnh mới khi rollback; xóa lại ở đây phủ các lỗi trước khi giao dịch bắt đầu.
            if (stored != null) {
                deleteQuietly(stored);
            }
            throw e;
        }
        // Ngoài khối try: dữ liệu đã commit, lỗi từ đây không được xóa ảnh mới.
        return mapper.toView(edited);
    }

    /** Đổi hoặc bỏ danh mục của món (contracts/menu-api.md mục 6): giữ nguyên trạng thái duyệt. */
    public DishView changeCategory(CurrentUser user, String rawDishId, DishCategoryRequest request) {
        DishCategoryRequest.Valid data = DishCategoryRequest.validate(request);
        Restaurant restaurant = guard.requireApproved(user);
        long dishId = requiredId(rawDishId);
        try {
            return mapper.toView(
                    writer.changeCategory(restaurant.getId(), dishId, data.version(), data.categoryId()));
        } catch (DataIntegrityViolationException e) {
            if (violates(e, "fk_dishes_category")) {
                throw unknownCategory();
            }
            throw e;
        }
    }

    // ----- đổi giá, còn/hết món, xóa món (đường 10, 12, 13) -----

    /** Đổi giá (contracts/menu-api.md mục 5). Dữ liệu (400) → quán → món → {@code version} → trạng thái. */
    public DishView changePrice(CurrentUser user, String rawDishId, PriceRequest request) {
        PriceRequest.Valid data = PriceRequest.validate(request);
        Restaurant restaurant = guard.requireApproved(user);
        long dishId = requiredId(rawDishId);
        return mapper.toView(writer.changePrice(restaurant.getId(), dishId, data.version(), data.price()));
    }

    /** Còn món, hết món (contracts/menu-api.md mục 7): không đòi {@code version}. */
    public DishView setAvailability(CurrentUser user, String rawDishId, AvailabilityRequest request) {
        boolean available = AvailabilityRequest.validate(request);
        Restaurant restaurant = guard.requireApproved(user);
        long dishId = requiredId(rawDishId);
        return mapper.toView(writer.setAvailability(restaurant.getId(), dishId, available));
    }

    /** Xóa món, xóa mềm (contracts/menu-api.md mục 8). */
    public void delete(CurrentUser user, String rawDishId) {
        Restaurant restaurant = guard.requireApproved(user);
        writer.softDelete(restaurant.getId(), requiredId(rawDishId));
    }

    // ----- danh sách, xem một món, ảnh (đường 6, 8, 14) -----

    /** Danh sách món chưa xóa mềm của quán, mọi trạng thái, {@code id} tăng dần (D27). */
    @Transactional(readOnly = true)
    public PageResponse<DishView> list(CurrentUser user, int page, int size) {
        PageResponse.validate(page, size);
        Restaurant restaurant = guard.requireApproved(user);
        Page<Dish> result = dishes.findByRestaurantIdAndDeletedAtIsNullOrderByIdAsc(restaurant.getId(),
                PageRequest.of(page, size));
        return PageResponse.of(result, mapper.toViews(result.getContent()));
    }

    /** Xem một món của quán mình. */
    @Transactional(readOnly = true)
    public DishView get(CurrentUser user, String rawDishId) {
        Restaurant restaurant = guard.requireApproved(user);
        return mapper.toView(findOwn(restaurant, rawDishId));
    }

    /** Ảnh của món của quán mình, mọi trạng thái chưa xóa (chế độ riêng tư). */
    @Transactional(readOnly = true)
    public ResponseEntity<InputStreamResource> image(CurrentUser user, String rawDishId, String ifNoneMatch) {
        Restaurant restaurant = guard.requireApproved(user);
        return images.serve(findOwn(restaurant, rawDishId), DishImageService.Mode.PRIVATE, ifNoneMatch);
    }

    // ----- dùng chung -----

    /** Món chưa xóa mềm của quán; mã sai định dạng, không có, của quán khác hay đã xóa đều {@code 404 DISH_NOT_FOUND}. */
    Dish findOwn(Restaurant restaurant, String rawDishId) {
        return dishes.findByIdAndRestaurantIdAndDeletedAtIsNull(requiredId(rawDishId), restaurant.getId())
                .orElseThrow(MerchantDishService::dishNotFound);
    }

    /** Mã món hợp lệ, ngược lại {@code 404 DISH_NOT_FOUND}. */
    private static long requiredId(String rawDishId) {
        return parseId(rawDishId).orElseThrow(MerchantDishService::dishNotFound);
    }

    /**
     * Mã là số nguyên dương trong phạm vi 64 bit; ngược lại rỗng (khớp {@code CurrentUser}). Dùng chung cho đường Admin
     * và đường ảnh công khai.
     */
    public static OptionalLong parseId(String raw) {
        if (raw != null && POSITIVE_INTEGER.matcher(raw).matches()) {
            try {
                return OptionalLong.of(Long.parseLong(raw));
            } catch (NumberFormatException e) {
                // vượt phạm vi long: coi như sai định dạng
            }
        }
        return OptionalLong.empty();
    }

    /** {@code 404 DISH_NOT_FOUND} với CÙNG một thân lỗi ở mọi đường (chủ quán, Admin, công khai). */
    public static ApiException dishNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, ErrorCode.DISH_NOT_FOUND, "Không tìm thấy món");
    }

    /** {@code categoryId} trong biểu mẫu không thuộc quán hoặc không tồn tại: {@code 400} tại {@code categoryId} (không phải 404). */
    static ApiException unknownCategory() {
        return new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ",
                List.of(new FieldError(DishForm.CATEGORY_FIELD, "Danh mục không tồn tại hoặc không thuộc quán của bạn")));
    }

    private StoredFile store(MultipartFile file, DetectedType type) {
        try (InputStream in = file.getInputStream()) {
            return storage.store(in, type);
        } catch (IOException e) {
            log.error("Không đọc được ảnh tải lên ({})", e.getClass().getSimpleName());
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR,
                    "Đã xảy ra lỗi, vui lòng thử lại sau");
        }
    }

    private void deleteQuietly(StoredFile file) {
        try {
            storage.delete(file.key());
        } catch (RuntimeException e) {
            log.error("Không dọn được tệp của lần thêm hoặc sửa món lỗi ({})", e.getClass().getSimpleName());
        }
    }

    /** Vi phạm đúng ràng buộc có tên {@code constraint} (không nhầm với ràng buộc khác của DB). */
    private static boolean violates(Throwable error, String constraint) {
        for (Throwable cause = error; cause != null; cause = cause.getCause() == cause ? null : cause.getCause()) {
            String message = cause.getMessage();
            if (message != null && message.contains(constraint)) {
                return true;
            }
        }
        return false;
    }
}
