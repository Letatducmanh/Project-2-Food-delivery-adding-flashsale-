package vn.giaodoan.restaurant.menu;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.giaodoan.restaurant.cache.PublicCacheInvalidator;
import vn.giaodoan.restaurant.restaurant.Restaurant;
import vn.giaodoan.restaurant.restaurant.RestaurantRepository;
import vn.giaodoan.restaurant.storage.DishImageStorage;
import vn.giaodoan.restaurant.storage.StoredFile;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;

/**
 * Phần ghi DB của các thao tác thực đơn, mỗi hàm một giao dịch hẹp (research.md D2, D9 của 004; mẫu
 * {@code DocumentUploadWriter}). Là bean riêng để {@code @Transactional} có hiệu lực: {@link MerchantDishService} kiểm tra
 * và ghi tệp NGOÀI giao dịch rồi mới gọi bean này.
 *
 * <p>Việc xóa tệp khi rollback được đăng ký ở bên trong giao dịch, TRƯỚC mọi thao tác DB: bất kỳ lỗi nào trong giao dịch
 * kết thúc bằng việc xóa tệp MỚI của lần này (không bao giờ xóa tệp của món khác).
 *
 * <p>Giấy tờ của món (UC24.5) hoãn khỏi 005 nên lớp này không có thao tác nào cho giấy tờ.
 */
@Component
public class DishWriter {

    private static final Logger log = LoggerFactory.getLogger(DishWriter.class);

    private final RestaurantRepository restaurants;
    private final DishRepository dishes;
    private final MenuCategoryRepository categories;
    private final DishImageStorage storage;
    private final PublicCacheInvalidator cacheInvalidator;

    public DishWriter(RestaurantRepository restaurants, DishRepository dishes, MenuCategoryRepository categories,
            DishImageStorage storage, PublicCacheInvalidator cacheInvalidator) {
        this.restaurants = restaurants;
        this.dishes = dishes;
        this.categories = categories;
        this.storage = storage;
        this.cacheInvalidator = cacheInvalidator;
    }

    /**
     * Thêm món (UC24.2, FR-013): kiểm lại quán còn {@code APPROVED}, rồi {@link Dish#submitNew}: {@code PENDING}, còn món,
     * {@code createdAt = updatedAt = submittedAt} cùng MỘT giá trị {@code now} (cắt về micro giây). {@code saveAndFlush}
     * để vi phạm khóa ngoại ghép {@code fk_dishes_category} (danh mục vừa bị xóa) lộ ra ngay tại đây. Không ghi sự kiện
     * (tạo món không ghi sự kiện nào, research.md D26 và contracts/restaurant-events.md mục 4).
     *
     * @param categoryId {@code null} khi không chọn danh mục; việc danh mục thuộc quán đã kiểm ở tầng gọi, còn ở đây do
     *                   khóa ngoại ghép bảo đảm
     */
    @Transactional
    public Dish create(long restaurantId, String name, String description, Long categoryId, long price,
            StoredFile image) {
        // Đăng ký trước mọi thao tác DB: dù lỗi ở đâu trong giao dịch, rollback sẽ xóa đúng tệp mới này.
        String newKey = image.key();
        deleteUnlessCommitted(newKey);

        Restaurant restaurant = restaurants.findById(restaurantId).orElseThrow(
                () -> new ApiException(HttpStatus.NOT_FOUND, ErrorCode.RESTAURANT_NOT_FOUND,
                        "Bạn chưa nộp hồ sơ nhà hàng"));
        MerchantMenuGuard.requireApproved(restaurant);

        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        Dish created = dishes.saveAndFlush(
                Dish.submitNew(restaurantId, categoryId, name, description, newKey, price, now));
        cacheInvalidator.invalidateAfterCommit(restaurantId);
        return created;
    }

    /**
     * Sửa tên, mô tả, ảnh (UC24.3, FR-018, D30, D32). Thứ tự dưới khóa dòng món: món thuộc quán và chưa xóa
     * ({@code 404}) → {@code version} ({@code 409 STALE_VERSION}) → ma trận {@link DishRules} ({@code 409 DISH_LOCKED},
     * {@code DISH_REMOVED}) → không thay đổi (trả món hiện tại, không đổi gì) → gửi lại ({@link Dish#resubmit}).
     *
     * <p>{@code newImage} đã được ghi vào kho TRƯỚC giao dịch: mọi kết thúc khác commit đều xóa nó. Ảnh cũ chỉ bị xóa
     * SAU khi commit thành công; xóa lỗi thì ghi log lỗi, không làm hỏng thao tác vì thay đổi đã được lưu.
     *
     * @param description {@code null} nghĩa là món không có mô tả (thay toàn bộ)
     * @param newImage    {@code null} khi giữ ảnh cũ
     */
    @Transactional
    public Dish edit(long restaurantId, long dishId, long version, String name, String description,
            StoredFile newImage) {
        if (newImage != null) {
            deleteUnlessCommitted(newImage.key());
        }
        Dish dish = lockOwnDish(restaurantId, dishId);
        requireVersion(dish, version);
        boolean changed = newImage != null || !name.equals(dish.getName())
                || !Objects.equals(description, dish.getDescription());
        DishRules.OwnerOutcome outcome = DishRules.owner(DishRules.OwnerAction.EDIT_CONTENT, dish.getApprovalStatus(),
                changed);
        requireAllowed(outcome);
        if (outcome == DishRules.OwnerOutcome.UNCHANGED) {
            return dish;
        }

        String oldKey = dish.getImageKey();
        dish.setName(name);
        dish.setDescription(description);
        if (newImage != null) {
            dish.setImageKey(newImage.key());
        }
        dish.resubmit(now());
        Dish saved = dishes.saveAndFlush(dish);
        cacheInvalidator.invalidateAfterCommit(restaurantId);
        if (newImage != null && oldKey != null) {
            deleteAfterCommit(dishId, oldKey);
        }
        return saved;
    }

    /**
     * Đổi hoặc bỏ danh mục của món (FR-020, FR-011): cùng cách khóa và kiểm {@code version}, trạng thái; giữ nguyên trạng
     * thái duyệt, không gửi lại. Danh mục không thuộc quán hoặc không tồn tại là {@code 400} tại {@code categoryId}; danh
     * mục bị xóa đúng lúc ghi do khóa ngoại ghép {@code fk_dishes_category} chặn (tầng gọi đổi thành cùng lỗi 400).
     *
     * @param categoryId {@code null} để bỏ danh mục
     */
    @Transactional
    public Dish changeCategory(long restaurantId, long dishId, long version, Long categoryId) {
        Dish dish = lockOwnDish(restaurantId, dishId);
        requireVersion(dish, version);
        DishRules.OwnerOutcome outcome = DishRules.owner(DishRules.OwnerAction.CHANGE_CATEGORY,
                dish.getApprovalStatus(), !Objects.equals(categoryId, dish.getCategoryId()));
        requireAllowed(outcome);
        if (outcome == DishRules.OwnerOutcome.UNCHANGED) {
            return dish;
        }
        if (categoryId != null && categories.findByIdAndRestaurantId(categoryId, restaurantId).isEmpty()) {
            throw MerchantDishService.unknownCategory();
        }
        dish.setCategoryId(categoryId);
        dish.markUpdated(now());
        Dish saved = dishes.saveAndFlush(dish);
        cacheInvalidator.invalidateAfterCommit(restaurantId);
        return saved;
    }

    /**
     * Đổi giá (UC24.3, FR-023):cùng cách khóa và kiểm {@code version}, trạng thái. Món {@code APPROVED} đổi giá ngay và
     * giữ trạng thái; món {@code REJECTED} được gửi lại ({@link Dish#resubmit}); giá bằng giá hiện tại thì không đổi gì.
     * Không ghi sự kiện.
     */
    @Transactional
    public Dish changePrice(long restaurantId, long dishId, long version, long price) {
        Dish dish = lockOwnDish(restaurantId, dishId);
        requireVersion(dish, version);
        DishRules.OwnerOutcome outcome = DishRules.owner(DishRules.OwnerAction.CHANGE_PRICE, dish.getApprovalStatus(),
                price != dish.getPrice());
        requireAllowed(outcome);
        if (outcome == DishRules.OwnerOutcome.UNCHANGED) {
            return dish;
        }
        dish.setPrice(price);
        if (outcome == DishRules.OwnerOutcome.RESUBMIT) {
            dish.resubmit(now());
        } else {
            dish.markUpdated(now());
        }
        Dish saved = dishes.saveAndFlush(dish);
        cacheInvalidator.invalidateAfterCommit(restaurantId);
        return saved;
    }

    /**
     * Còn món, hết món (UC23.2, FR-024): khóa dòng món, không đòi {@code version}; giữ nguyên trạng thái duyệt;
     * {@code version} chỉ tăng khi giá trị thật sự đổi.
     */
    @Transactional
    public Dish setAvailability(long restaurantId, long dishId, boolean available) {
        Dish dish = lockOwnDish(restaurantId, dishId);
        DishRules.OwnerOutcome outcome = DishRules.owner(DishRules.OwnerAction.SET_AVAILABILITY,
                dish.getApprovalStatus(), available != dish.isAvailable());
        requireAllowed(outcome);
        if (outcome == DishRules.OwnerOutcome.UNCHANGED) {
            return dish;
        }
        dish.setAvailable(available);
        dish.markUpdated(now());
        Dish saved = dishes.saveAndFlush(dish);
        cacheInvalidator.invalidateAfterCommit(restaurantId);
        return saved;
    }

    /**
     * Xóa mềm (UC24.4, FR-025):khóa dòng món nên xếp hàng với quyết định của Admin và lần xóa khác; áp dụng cho mọi
     * trạng thái, không đòi {@code version}. Giữ bản ghi và tệp ảnh; không ghi sự kiện.
     */
    @Transactional
    public void softDelete(long restaurantId, long dishId) {
        Dish dish = lockOwnDish(restaurantId, dishId);
        dish.softDelete(now());
        dishes.saveAndFlush(dish);
        cacheInvalidator.invalidateAfterCommit(restaurantId);
    }

    // ----- dùng chung cho các thao tác ghi một món (chỉ gọi trong giao dịch) -----

    /** Khóa dòng món rồi kiểm thuộc quán và chưa xóa mềm; không đạt thì {@code 404 DISH_NOT_FOUND}. */
    private Dish lockOwnDish(long restaurantId, long dishId) {
        return dishes.findByIdForUpdate(dishId)
                .filter(dish -> dish.getRestaurantId() == restaurantId && dish.getDeletedAt() == null)
                .orElseThrow(MerchantDishService::dishNotFound);
    }

    /** {@code version} khác giá trị đang lưu (đã đọc dưới khóa dòng): {@code 409 STALE_VERSION}, trước kiểm trạng thái. */
    private static void requireVersion(Dish dish, long version) {
        if (dish.getVersion() == null || dish.getVersion().longValue() != version) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.STALE_VERSION,
                    "Dữ liệu đã thay đổi, hãy mở lại món");
        }
    }

    private static void requireAllowed(DishRules.OwnerOutcome outcome) {
        if (outcome == DishRules.OwnerOutcome.LOCKED) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.DISH_LOCKED, "Món đang chờ duyệt, chưa sửa được");
        }
        if (outcome == DishRules.OwnerOutcome.REMOVED) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.DISH_REMOVED,
                    "Món đã bị gỡ, không sửa được; hãy tạo món mới");
        }
    }

    /** Tệp vừa ghi cho lần này bị xóa nếu giao dịch hiện tại không kết thúc bằng commit. */
    private void deleteUnlessCommitted(String newKey) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    storage.delete(newKey);
                }
            }
        });
    }

    /**
     * Xóa ảnh bị thay sau khi commit. Lỗi không được thoát ra: dữ liệu đã lưu, và tầng gọi sẽ hiểu nhầm là lưu hỏng rồi
     * xóa ảnh mới.
     */
    private void deleteAfterCommit(long dishId, String oldKey) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    storage.delete(oldKey);
                } catch (RuntimeException e) {
                    log.warn("Không xóa được ảnh cũ của món {} ({})", dishId, e.getClass().getSimpleName());
                }
            }
        });
    }

    private static Instant now() {
        // khớp độ chính xác micro giây của TIMESTAMPTZ
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }
}
