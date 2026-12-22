package vn.giaodoan.flashsale.item;

import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import vn.giaodoan.flashsale.restaurant.OrderLookupResult;
import vn.giaodoan.flashsale.restaurant.RestaurantLookup;
import vn.giaodoan.flashsale.session.SessionStatus;
import vn.giaodoan.flashsale.web.ApiException;
import vn.giaodoan.flashsale.web.ErrorCode;
import vn.giaodoan.flashsale.web.FieldError;

/**
 * Merchant đăng ký món vào phiên (UC27; FR-202–FR-207, FR-213; contracts/merchant-api.md mục 2; research.md D190, D193).
 * Thứ tự: kiểm dạng (400), phiên (404, 409), trùng (409), order-lookup (404 chung hoặc 503), giá sale so với giá gốc (400),
 * rồi một giao dịch NGẮN: đọc hàng phiên bằng {@code FOR SHARE}, kiểm lại {@code SCHEDULED}, {@code INSERT}. Lời gọi Feign
 * nằm NGOÀI giao dịch. Mã Merchant, mã quán, giá gốc, tên quán, tên món và ảnh đều lấy từ phía máy chủ.
 */
@Service
public class ItemRegistrationService {

    static final String NOT_REGISTERABLE = "Không đăng ký được món này";

    private static final String UNIQUE_VIOLATION = "23505";
    private static final String UNIQUE_CONSTRAINT = "uq_flash_sale_items_session_dish";

    private final FlashSaleItemRepository items;
    private final RestaurantLookup restaurants;
    private final TransactionTemplate tx;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public ItemRegistrationService(FlashSaleItemRepository items, RestaurantLookup restaurants, TransactionTemplate tx,
            JdbcTemplate jdbc, Clock clock) {
        this.items = items;
        this.restaurants = restaurants;
        this.tx = tx;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public MerchantItemView register(long merchantId, RegisterItemRequest request) {
        ItemValidator.Parsed parsed = ItemValidator.validate(request.sessionId(), request.dishId(), request.salePrice(),
                request.totalQuantity(), request.maxPerCustomer());

        SessionStatus sessionStatus = sessionStatus(parsed.sessionId(), false);
        requireScheduled(sessionStatus);
        if (items.existsBySessionIdAndDishId(parsed.sessionId(), parsed.dishId())) {
            throw alreadyRegistered();
        }

        OrderLookupResult lookup = restaurants.lookup(List.of(parsed.dishId()));
        OrderLookupResult.Dish dish = lookup.dish(parsed.dishId()).filter(OrderLookupResult.Dish::listed)
                .orElseThrow(ItemRegistrationService::notRegisterable);
        OrderLookupResult.Restaurant restaurant = lookup.restaurant(dish.restaurantId())
                .filter(r -> r.approved() && r.ownerId() == merchantId)
                .orElseThrow(ItemRegistrationService::notRegisterable);
        if (parsed.salePrice() >= dish.price()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ",
                    List.of(new FieldError("salePrice", "Giá sale phải nhỏ hơn giá gốc hiện tại của món")));
        }

        Instant now = clock.instant();
        FlashSaleItem saved;
        try {
            saved = tx.execute(status -> {
                // Giữ khóa chia sẻ hàng phiên: việc mở phiên (UPDATE hàng này) phải chờ giao dịch này xong (D190, D196)
                requireScheduled(sessionStatus(parsed.sessionId(), true));
                return items.saveAndFlush(new FlashSaleItem(parsed.sessionId(), restaurant.id(), restaurant.name(),
                        merchantId, dish.id(), dish.name(), dish.imageUrl(), dish.price(), parsed.salePrice(),
                        parsed.totalQuantity(), parsed.maxPerCustomer(), now));
            });
        } catch (RuntimeException ex) {
            if (isUniqueViolation(ex)) {
                throw alreadyRegistered();
            }
            throw ex;
        }
        return MerchantItemView.of(saved, SessionStatus.SCHEDULED);
    }

    /** Trạng thái phiên; {@code lock} = đọc kèm {@code FOR SHARE} (chỉ trong giao dịch). Không có phiên: 404. */
    private SessionStatus sessionStatus(long sessionId, boolean lock) {
        List<String> found = jdbc.queryForList(
                "SELECT status FROM flash_sale_sessions WHERE id = ?" + (lock ? " FOR SHARE" : ""), String.class,
                sessionId);
        if (found.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, ErrorCode.SESSION_NOT_FOUND, "Không tìm thấy phiên");
        }
        return SessionStatus.valueOf(found.get(0));
    }

    private static void requireScheduled(SessionStatus status) {
        if (status != SessionStatus.SCHEDULED) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.SESSION_NOT_SCHEDULED,
                    "Phiên không còn nhận đăng ký", List.of(), Map.of("currentStatus", status));
        }
    }

    private static ApiException alreadyRegistered() {
        return new ApiException(HttpStatus.CONFLICT, ErrorCode.ITEM_ALREADY_REGISTERED,
                "Món này đã được đăng ký trong phiên");
    }

    /** Một thông điệp chung cho mọi lý do (món không có, của quán khác, chưa duyệt, đã xóa, quán chưa duyệt; FR-203). */
    private static ApiException notRegisterable() {
        return new ApiException(HttpStatus.NOT_FOUND, ErrorCode.DISH_NOT_FOUND, NOT_REGISTERABLE);
    }

    private static boolean isUniqueViolation(Throwable ex) {
        Throwable current = ex;
        for (int depth = 0; current != null && depth < 20; depth++) {
            if (current instanceof SQLException sql && UNIQUE_VIOLATION.equals(sql.getSQLState())) {
                return true;
            }
            String message = current.getMessage();
            if (message != null && message.contains(UNIQUE_CONSTRAINT)) {
                return true;
            }
            current = current.getCause() == current ? null : current.getCause();
        }
        return false;
    }
}
