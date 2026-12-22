package vn.giaodoan.flashsale.item;

/**
 * Thân yêu cầu đăng ký món ({@code POST /merchant/items}). Chỉ năm trường này được đọc; mã Merchant, mã quán, giá gốc,
 * trạng thái, số suất đã giữ nếu có trong thân đều BỊ BỎ QUA (lấy từ {@code X-User-Id} và từ restaurant-service). Số
 * nguyên: số thực như {@code 1500.9} bị từ chối (cấu hình Jackson).
 */
public record RegisterItemRequest(Long sessionId, Long dishId, Long salePrice, Integer totalQuantity,
        Integer maxPerCustomer) {
}
