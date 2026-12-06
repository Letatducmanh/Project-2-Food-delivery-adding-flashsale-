package vn.giaodoan.restaurant.admin;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.function.BiConsumer;

import org.springframework.core.io.InputStreamResource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.giaodoan.restaurant.cache.PublicCacheInvalidator;
import vn.giaodoan.restaurant.menu.Dish;
import vn.giaodoan.restaurant.menu.DishImageService;
import vn.giaodoan.restaurant.menu.DishRepository;
import vn.giaodoan.restaurant.menu.DishRules;
import vn.giaodoan.restaurant.menu.DishStatus;
import vn.giaodoan.restaurant.menu.DishViewMapper;
import vn.giaodoan.restaurant.menu.DishWithRestaurant;
import vn.giaodoan.restaurant.menu.MerchantDishService;
import vn.giaodoan.restaurant.menu.PendingDishRow;
import vn.giaodoan.restaurant.outbox.DishEventWriter;
import vn.giaodoan.restaurant.restaurant.Restaurant;
import vn.giaodoan.restaurant.restaurant.RestaurantRepository;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;
import vn.giaodoan.restaurant.web.FieldError;
import vn.giaodoan.restaurant.web.PageResponse;

/**
 * Các thao tác kiểm duyệt món của Admin (US2, US6; contracts/admin-dish-api.md). Mỗi lần duyệt, từ chối hoặc gỡ chạy
 * trong MỘT giao dịch: KHÓA dòng món ({@code SELECT ... FOR UPDATE}) trước khi đọc trạng thái, nên hai Admin đồng thời được xếp
 * hàng và người đến sau đọc dữ liệu đã commit rồi nhận {@code 409 ALREADY_PROCESSED} (D30, FR-031); đổi trạng thái và ghi
 * sự kiện ({@link DishEventWriter}) cùng thành công hoặc cùng rollback; gỡ món không ghi sự kiện (spec C6). Không kiểm trạng thái quán. Không ghi nội dung lý
 * do vào log.
 */
@Service
public class AdminDishService {

    private final DishRepository dishes;
    private final RestaurantRepository restaurants;
    private final DishViewMapper mapper;
    private final DishImageService images;
    private final DishEventWriter events;
    private final PublicCacheInvalidator cacheInvalidator;

    public AdminDishService(DishRepository dishes, RestaurantRepository restaurants, DishViewMapper mapper,
            DishImageService images, DishEventWriter events, PublicCacheInvalidator cacheInvalidator) {
        this.dishes = dishes;
        this.restaurants = restaurants;
        this.mapper = mapper;
        this.images = images;
        this.events = events;
        this.cacheInvalidator = cacheInvalidator;
    }

    // ----- đọc: hàng chờ, chi tiết, ảnh -----

    /** Hàng chờ (đường 15): món {@code PENDING} chưa xóa, gửi sớm nhất trước. */
    @Transactional(readOnly = true)
    public PageResponse<PendingDishItem> pending(int page, int size) {
        PageResponse.validate(page, size);
        Page<PendingDishRow> found = dishes.findPendingQueue(PageRequest.of(page, size));
        List<PendingDishItem> items = found.getContent().stream().map(PendingDishItem::from).toList();
        return PageResponse.of(found, items);
    }

    /** Chi tiết (đường 16): mọi trạng thái chưa xóa mềm. */
    @Transactional(readOnly = true)
    public AdminDishView detail(String rawDishId) {
        DishWithRestaurant found = dishes.findWithRestaurant(requiredId(rawDishId))
                .orElseThrow(MerchantDishService::dishNotFound);
        return view(found.dish(), found.restaurant());
    }

    /** Ảnh cho Admin (đường 17): mọi trạng thái chưa xóa mềm, chế độ riêng tư. */
    @Transactional(readOnly = true)
    public ResponseEntity<InputStreamResource> image(String rawDishId, String ifNoneMatch) {
        Dish dish = dishes.findByIdAndDeletedAtIsNull(requiredId(rawDishId))
                .orElseThrow(MerchantDishService::dishNotFound);
        return images.serve(dish, DishImageService.Mode.PRIVATE, ifNoneMatch);
    }

    // ----- đọc: món của một quán -----

    /**
     * Món chưa xóa mềm của một quán, {@code id} tăng dần (đường 18, FR-027a). Dữ liệu (400) kiểm trước khi tìm quán.
     * Không đòi trạng thái quán: quán chưa có món cho trang rỗng.
     *
     * @param status {@code null} nghĩa là mọi trạng thái
     */
    @Transactional(readOnly = true)
    public PageResponse<AdminRestaurantDishItem> listByRestaurant(String rawRestaurantId, String status, int page,
            int size) {
        PageResponse.validate(page, size);
        DishStatus filter = status == null ? null : requiredStatus(status);
        long restaurantId = MerchantDishService.parseId(rawRestaurantId).stream().boxed().findFirst()
                .filter(restaurants::existsById)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, ErrorCode.RESTAURANT_NOT_FOUND,
                        "Không tìm thấy nhà hàng"));
        PageRequest request = PageRequest.of(page, size);
        Page<Dish> found = filter == null
                ? dishes.findByRestaurantIdAndDeletedAtIsNullOrderByIdAsc(restaurantId, request)
                : dishes.findByRestaurantIdAndApprovalStatusAndDeletedAtIsNullOrderByIdAsc(restaurantId, filter,
                        request);
        return PageResponse.of(found, found.getContent().stream().map(AdminRestaurantDishItem::from).toList());
    }

    // ----- quyết định -----

    /** Duyệt món {@code PENDING} (đường 19, FR-028): ghi người và thời điểm duyệt, đúng một {@code DishApproved}. */
    @Transactional
    public AdminDishView approve(long adminId, String rawDishId) {
        return decide(rawDishId, DishRules.AdminAction.APPROVE, (dish, restaurant) -> {
            Instant reviewedAt = now();
            dish.approve(adminId, reviewedAt);
            events.writeApproved(dish, restaurant, reviewedAt);
        });
    }

    /**
     * Từ chối món {@code PENDING} kèm lý do đã chuẩn hóa (đường 20, FR-029): ghi lý do, người, thời điểm và đúng một
     * {@code DishRejected}.
     */
    @Transactional
    public AdminDishView reject(long adminId, String rawDishId, String reason) {
        return decide(rawDishId, DishRules.AdminAction.REJECT, (dish, restaurant) -> {
            Instant reviewedAt = now();
            dish.reject(adminId, reason, reviewedAt);
            events.writeRejected(dish, restaurant, reason, reviewedAt);
        });
    }

    /**
     * Gỡ món {@code APPROVED} vi phạm kèm lý do đã chuẩn hóa (đường 21, FR-030): {@code REMOVED} là trạng thái cuối.
     * Không ghi sự kiện, không đụng tệp ảnh; ảnh công khai ngừng phát vì món không còn {@code APPROVED}.
     */
    @Transactional
    public AdminDishView remove(long adminId, String rawDishId, String reason) {
        return decide(rawDishId, DishRules.AdminAction.REMOVE,
                (dish, restaurant) -> dish.remove(adminId, reason, now()));
    }

    /**
     * Khung chung, chỉ gọi trong giao dịch: khóa dòng món; không có hoặc đã xóa mềm thì {@code 404}; {@link DishRules}
     * không cho thì {@code 409}; áp dụng quyết định rồi flush (phản hồi mang {@code version} mới).
     */
    private AdminDishView decide(String rawDishId, DishRules.AdminAction action,
            BiConsumer<Dish, Restaurant> decision) {
        Dish dish = dishes.findByIdForUpdate(requiredId(rawDishId))
                .filter(found -> found.getDeletedAt() == null)
                .orElseThrow(MerchantDishService::dishNotFound);
        requireApplicable(DishRules.admin(action, dish.getApprovalStatus()));
        // khóa ngoại fk_dishes_restaurant bảo đảm quán tồn tại
        Restaurant restaurant = restaurants.findById(dish.getRestaurantId()).orElseThrow();
        decision.accept(dish, restaurant);
        Dish saved = dishes.saveAndFlush(dish);
        cacheInvalidator.invalidateAfterCommit(dish.getRestaurantId());
        return view(saved, restaurant);
    }

    private static void requireApplicable(DishRules.AdminOutcome outcome) {
        if (outcome == DishRules.AdminOutcome.ALREADY_PROCESSED) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.ALREADY_PROCESSED, "Đã được xử lý");
        }
        if (outcome == DishRules.AdminOutcome.STATE_INVALID) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.DISH_STATE_INVALID, "Chỉ gỡ được món đã duyệt");
        }
    }

    /** Đúng một trong bốn tên trạng thái (phân biệt hoa thường), ngược lại {@code 400} tại {@code status}. */
    private static DishStatus requiredStatus(String raw) {
        for (DishStatus status : DishStatus.values()) {
            if (status.name().equals(raw)) {
                return status;
            }
        }
        throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ",
                List.of(new FieldError("status", "Trạng thái phải là PENDING, APPROVED, REJECTED hoặc REMOVED")));
    }

    private AdminDishView view(Dish dish, Restaurant restaurant) {
        return AdminDishView.of(mapper.toView(dish), DishRequestType.of(dish.isResubmitted()), restaurant);
    }

    private static long requiredId(String rawDishId) {
        return MerchantDishService.parseId(rawDishId).orElseThrow(MerchantDishService::dishNotFound);
    }

    private static Instant now() {
        // khớp độ chính xác micro giây của TIMESTAMPTZ để phản hồi, DB và sự kiện cùng một giá trị
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }
}
