package vn.giaodoan.flashsale.publicview;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Món trong phiên ở đường công khai (contracts/public-api.md). Chỉ có mã công khai ({@code itemId}, {@code restaurantId},
 * {@code dishId}) và giá; KHÔNG có {@code merchantId}, trạng thái đăng ký, {@code soldQuantity}, {@code version}, ghi chú duyệt
 * hay giờ tạo (FR-309). {@code remaining} chỉ có ở phiên {@code ACTIVE} (số suất còn lại, 0 nghĩa là hết) và bị bỏ hẳn ở phiên
 * {@code SCHEDULED}; {@code imageUrl} luôn có mặt, có thể {@code null}.
 */
public record PublicItem(
        long itemId,
        long restaurantId,
        String restaurantName,
        long dishId,
        String dishName,
        String imageUrl,
        long originalPrice,
        long salePrice,
        int discountPercent,
        int maxPerCustomer,
        @JsonInclude(JsonInclude.Include.NON_NULL) Long remaining) {
}
