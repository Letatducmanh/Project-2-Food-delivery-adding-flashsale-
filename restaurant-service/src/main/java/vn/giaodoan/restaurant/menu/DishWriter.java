package vn.giaodoan.restaurant.menu;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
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
 */
@Component
public class DishWriter {

    private final RestaurantRepository restaurants;
    private final DishRepository dishes;
    private final DishImageStorage storage;

    public DishWriter(RestaurantRepository restaurants, DishRepository dishes, DishImageStorage storage) {
        this.restaurants = restaurants;
        this.dishes = dishes;
        this.storage = storage;
    }

    /**
     * Thêm món (UC24.2, FR-013): kiểm lại quán còn {@code APPROVED}, rồi {@link Dish#submitNew}: {@code PENDING}, còn món,
     * {@code createdAt = updatedAt = submittedAt} cùng MỘT giá trị {@code now} (cắt về micro giây). {@code saveAndFlush}
     * để vi phạm khóa ngoại ghép {@code fk_dishes_category} (danh mục vừa bị xóa) lộ ra ngay tại đây. Không ghi sự kiện
     * (tạo món chưa phát sự kiện nào, D21 của contracts/restaurant-events.md).
     *
     * @param categoryId {@code null} khi không chọn danh mục; việc danh mục thuộc quán đã kiểm ở tầng gọi, còn ở đây do
     *                   khóa ngoại ghép bảo đảm
     */
    @Transactional
    public Dish create(long restaurantId, String name, String description, Long categoryId, long price,
            StoredFile image) {
        // Đăng ký trước mọi thao tác DB: dù lỗi ở đâu trong giao dịch, rollback sẽ xóa đúng tệp mới này.
        String newKey = image.key();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    storage.delete(newKey);
                }
            }
        });

        Restaurant restaurant = restaurants.findById(restaurantId).orElseThrow(
                () -> new ApiException(HttpStatus.NOT_FOUND, ErrorCode.RESTAURANT_NOT_FOUND,
                        "Bạn chưa nộp hồ sơ nhà hàng"));
        MerchantMenuGuard.requireApproved(restaurant);

        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        return dishes.saveAndFlush(Dish.submitNew(restaurantId, categoryId, name, description, newKey, price, now));
    }
}
