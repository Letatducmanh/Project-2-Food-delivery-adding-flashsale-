package vn.giaodoan.flashsale.restaurant;

/**
 * restaurant-service không dùng được: mạch ngắt mở, bulkhead đầy, hết giờ, lỗi nối hoặc 5xx (research.md D193). KHÔNG phải
 * {@code ApiException}: bộ lập lịch bắt riêng (phiên giữ {@code SCHEDULED}, làm lại ở lượt sau), còn
 * {@code GlobalExceptionHandler} đổi thành {@code 503 RESTAURANT_SERVICE_UNAVAILABLE} ở đường đăng ký.
 */
public class RestaurantUnavailableException extends RuntimeException {

    public RestaurantUnavailableException(String message) {
        super(message);
    }
}
