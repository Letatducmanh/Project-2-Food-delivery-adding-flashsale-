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
import vn.giaodoan.restaurant.menu.Dish;
import vn.giaodoan.restaurant.menu.DishImageService;
import vn.giaodoan.restaurant.menu.DishRepository;
import vn.giaodoan.restaurant.menu.DishRules;
import vn.giaodoan.restaurant.menu.DishViewMapper;
import vn.giaodoan.restaurant.menu.DishWithRestaurant;
import vn.giaodoan.restaurant.menu.MerchantDishService;
import vn.giaodoan.restaurant.menu.PendingDishRow;
import vn.giaodoan.restaurant.outbox.DishEventWriter;
import vn.giaodoan.restaurant.restaurant.Restaurant;
import vn.giaodoan.restaurant.restaurant.RestaurantRepository;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;
import vn.giaodoan.restaurant.web.PageResponse;

/**
 * Các thao tác kiểm duyệt món của Admin (US2; contracts/admin-dish-api.md). Mỗi lần duyệt hoặc từ chối chạy trong MỘT
 * giao dịch: KHÓA dòng món ({@code SELECT ... FOR UPDATE}) trước khi đọc trạng thái, nên hai Admin đồng thời được xếp
 * hàng và người đến sau đọc dữ liệu đã commit rồi nhận {@code 409 ALREADY_PROCESSED} (D30, FR-031); đổi trạng thái và ghi
 * sự kiện ({@link DishEventWriter}) cùng thành công hoặc cùng rollback. Không kiểm trạng thái quán. Không ghi nội dung lý
 * do vào log.
 */
@Service
public class AdminDishService {

    private final DishRepository dishes;
    private final RestaurantRepository restaurants;
    private final DishViewMapper mapper;
    private final DishImageService images;
    private final DishEventWriter events;

    public AdminDishService(DishRepository dishes, RestaurantRepository restaurants, DishViewMapper mapper,
            DishImageService images, DishEventWriter events) {
        this.dishes = dishes;
        this.restaurants = restaurants;
        this.mapper = mapper;
        this.images = images;
        this.events = events;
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
     * Khung chung, chỉ gọi trong giao dịch: khóa dòng món; không có hoặc đã xóa mềm thì {@code 404}; {@link DishRules}
     * không cho thì {@code 409}; áp dụng quyết định rồi flush (phản hồi mang {@code version} mới).
     */
    private AdminDishView decide(String rawDishId, DishRules.AdminAction action,
            BiConsumer<Dish, Restaurant> decision) {
        Dish dish = dishes.findByIdForUpdate(requiredId(rawDishId))
                .filter(found -> found.getDeletedAt() == null)
                .orElseThrow(MerchantDishService::dishNotFound);
        if (DishRules.admin(action, dish.getApprovalStatus()) != DishRules.AdminOutcome.APPLY) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.ALREADY_PROCESSED, "Đã được xử lý");
        }
        // khóa ngoại fk_dishes_restaurant bảo đảm quán tồn tại
        Restaurant restaurant = restaurants.findById(dish.getRestaurantId()).orElseThrow();
        decision.accept(dish, restaurant);
        return view(dishes.saveAndFlush(dish), restaurant);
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
