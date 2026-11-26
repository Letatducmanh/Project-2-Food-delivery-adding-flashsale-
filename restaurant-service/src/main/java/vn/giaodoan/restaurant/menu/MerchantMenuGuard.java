package vn.giaodoan.restaurant.menu;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.Restaurant;
import vn.giaodoan.restaurant.restaurant.RestaurantRepository;
import vn.giaodoan.restaurant.security.CurrentUser;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;

/**
 * Điều kiện chung của mọi thao tác thực đơn của chủ quán (contracts/menu-api.md đầu tài liệu; FR-001, FR-002): quán suy ra
 * từ {@code X-User-Id} (không nhận mã quán từ thân yêu cầu); chưa nộp hồ sơ thì {@code 404 RESTAURANT_NOT_FOUND}; chưa
 * {@code APPROVED} thì {@code 409 RESTAURANT_STATE_INVALID}. KHÔNG kiểm cờ nhận đơn: quán {@code PAUSED} vẫn quản lý được
 * thực đơn (spec C7). Đọc, không khóa dòng quán.
 */
@Component
public class MerchantMenuGuard {

    /** Thông báo khi quán chưa duyệt (cũng là chuỗi mà test kiểm). */
    public static final String NOT_APPROVED_MESSAGE = "Chỉ quán đã duyệt mới quản lý thực đơn";

    private final RestaurantRepository restaurants;

    public MerchantMenuGuard(RestaurantRepository restaurants) {
        this.restaurants = restaurants;
    }

    /** Quán {@code APPROVED} của chủ quán {@code user}; ngược lại ném lỗi như mô tả ở lớp. */
    public Restaurant requireApproved(CurrentUser user) {
        Restaurant restaurant = restaurants.findByOwnerId(user.userId()).orElseThrow(
                () -> new ApiException(HttpStatus.NOT_FOUND, ErrorCode.RESTAURANT_NOT_FOUND,
                        "Bạn chưa nộp hồ sơ nhà hàng"));
        requireApproved(restaurant);
        return restaurant;
    }

    /** Kiểm quán đã nạp (dùng lại trong giao dịch ghi). */
    public static void requireApproved(Restaurant restaurant) {
        if (restaurant.getApprovalStatus() != ApprovalStatus.APPROVED) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.RESTAURANT_STATE_INVALID, NOT_APPROVED_MESSAGE);
        }
    }
}
