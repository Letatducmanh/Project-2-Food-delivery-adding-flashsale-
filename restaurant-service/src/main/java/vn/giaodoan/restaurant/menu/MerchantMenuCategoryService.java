package vn.giaodoan.restaurant.menu;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.giaodoan.restaurant.cache.PublicCacheInvalidator;
import vn.giaodoan.restaurant.restaurant.Restaurant;
import vn.giaodoan.restaurant.security.CurrentUser;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;
import vn.giaodoan.restaurant.web.FieldError;

/**
 * Danh mục món của quán của chủ quán đang gọi (UC24.1; contracts/menu-api.md mục 1; FR-006 đến FR-011). Mọi thao tác GHI
 * khóa dòng nhà hàng ({@link MerchantMenuGuard#lockApproved}) trước khi đọc, nên hai thao tác danh mục của một quán xếp
 * hàng: {@code max + 1} và sắp xếp là nguyên tử. Tên trùng được kiểm sớm, còn chỉ mục duy nhất ở cơ sở dữ liệu là lưới
 * chốt (research.md D19). Không thao tác nào ghi sự kiện hay đổi trạng thái, {@code submitted_at} của món.
 */
@Service
public class MerchantMenuCategoryService {

    private final MerchantMenuGuard guard;
    private final MenuCategoryRepository categories;
    private final PublicCacheInvalidator cacheInvalidator;

    public MerchantMenuCategoryService(MerchantMenuGuard guard, MenuCategoryRepository categories,
            PublicCacheInvalidator cacheInvalidator) {
        this.guard = guard;
        this.categories = categories;
        this.cacheInvalidator = cacheInvalidator;
    }

    /** Đường 1: mọi danh mục theo thứ tự hiển thị rồi {@code id}; không phân trang. */
    @Transactional(readOnly = true)
    public List<CategoryView> list(CurrentUser user) {
        Restaurant restaurant = guard.requireApproved(user);
        return categories.findByRestaurantIdOrderByDisplayOrderAscIdAsc(restaurant.getId()).stream()
                .map(CategoryView::of).toList();
    }

    /** Đường 2: danh mục mới đứng cuối. */
    @Transactional
    public CategoryView create(CurrentUser user, CategoryNameRequest request) {
        String name = CategoryNameRequest.validName(request);
        long restaurantId = guard.lockApproved(user).getId();
        if (categories.existsByNameIgnoreCase(restaurantId, name)) {
            throw nameTaken();
        }
        Short max = categories.findMaxDisplayOrder(restaurantId);
        short order = (short) (max == null ? 0 : max + 1);
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        CategoryView created = save(MenuCategory.create(restaurantId, name, order, now));
        cacheInvalidator.invalidateAfterCommit(restaurantId);
        return created;
    }

    /** Đường 3: đổi tên, giữ thứ tự; đổi chữ hoa thường của chính nó được phép. */
    @Transactional
    public CategoryView rename(CurrentUser user, String rawCategoryId, CategoryNameRequest request) {
        String name = CategoryNameRequest.validName(request);
        long restaurantId = guard.lockApproved(user).getId();
        MenuCategory category = categories.findByIdAndRestaurantId(requiredId(rawCategoryId), restaurantId)
                .orElseThrow(MerchantMenuCategoryService::categoryNotFound);
        if (categories.existsByNameIgnoreCaseExcluding(restaurantId, name, category.getId())) {
            throw nameTaken();
        }
        category.setName(name);
        CategoryView renamed = save(category);
        cacheInvalidator.invalidateAfterCommit(restaurantId);
        return renamed;
    }

    /**
     * Đường 4: {@code categoryIds} phải bằng ĐÚNG tập mã hiện có (không thiếu, thừa, trùng), nếu không
     * {@code 409 CATEGORY_LIST_CHANGED} (kể cả mã lạ hay của quán khác, không bao giờ {@code 404}); thứ tự gán lại từ 0.
     */
    @Transactional
    public List<CategoryView> reorder(CurrentUser user, CategoryOrderRequest request) {
        List<Long> ids = CategoryOrderRequest.validIds(request);
        long restaurantId = guard.lockApproved(user).getId();
        Map<Long, MenuCategory> current = categories.findByRestaurantIdOrderByDisplayOrderAscIdAsc(restaurantId)
                .stream().collect(Collectors.toMap(MenuCategory::getId, Function.identity()));
        if (ids.size() != current.size() || !new HashSet<>(ids).equals(current.keySet())) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.CATEGORY_LIST_CHANGED,
                    "Danh mục đã thay đổi, hãy mở lại danh sách");
        }
        List<MenuCategory> ordered = ids.stream().map(current::get).toList();
        for (int i = 0; i < ordered.size(); i++) {
            ordered.get(i).setDisplayOrder((short) i);
        }
        cacheInvalidator.invalidateAfterCommit(restaurantId);
        return ordered.stream().map(CategoryView::of).toList();
    }

    /** Đường 5: món thuộc danh mục chỉ mất danh mục (khóa ngoại {@code ON DELETE SET NULL}, FR-010). */
    @Transactional
    public void delete(CurrentUser user, String rawCategoryId) {
        long restaurantId = guard.lockApproved(user).getId();
        if (categories.deleteByIdAndRestaurantId(requiredId(rawCategoryId), restaurantId) == 0) {
            throw categoryNotFound();
        }
        cacheInvalidator.invalidateAfterCommit(restaurantId);
    }

    /** Ghi ngay để vi phạm chỉ mục duy nhất lộ ra tại đây. */
    private CategoryView save(MenuCategory category) {
        try {
            return CategoryView.of(categories.saveAndFlush(category));
        } catch (DataIntegrityViolationException e) {
            if (violatesNameUniqueness(e)) {
                throw nameTaken();
            }
            throw e;
        }
    }

    /** Vi phạm đúng một trong hai ràng buộc duy nhất của tên (V1 và V3), không nhầm với ràng buộc khác. */
    private static boolean violatesNameUniqueness(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause() == cause ? null : cause.getCause()) {
            String message = cause.getMessage();
            if (message != null && (message.contains("\"uq_menu_categories_name\"")
                    || message.contains("\"uq_menu_categories_name_ci\""))) {
                return true;
            }
        }
        return false;
    }

    private static long requiredId(String rawCategoryId) {
        return MerchantDishService.parseId(rawCategoryId).orElseThrow(MerchantMenuCategoryService::categoryNotFound);
    }

    private static ApiException categoryNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, ErrorCode.CATEGORY_NOT_FOUND, "Không tìm thấy danh mục");
    }

    private static ApiException nameTaken() {
        String message = "Tên danh mục đã có trong quán của bạn";
        return new ApiException(HttpStatus.CONFLICT, ErrorCode.CATEGORY_NAME_TAKEN, message,
                List.of(new FieldError("name", message)));
    }
}
