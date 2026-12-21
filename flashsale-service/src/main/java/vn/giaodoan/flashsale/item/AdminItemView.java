package vn.giaodoan.flashsale.item;

import java.time.Instant;

import vn.giaodoan.flashsale.session.SessionStatus;

/**
 * Đăng ký món ở API Admin (contracts/common.md mục 6): như bản Merchant, thêm {@code merchantId} và {@code reviewedBy}.
 * {@code soldQuantity} và {@code version} không có ở cả hai bản.
 */
public record AdminItemView(
        long id,
        long sessionId,
        SessionStatus sessionStatus,
        long restaurantId,
        String restaurantName,
        long merchantId,
        long dishId,
        String dishName,
        String imageUrl,
        long originalPrice,
        long salePrice,
        int discountPercent,
        int totalQuantity,
        int maxPerCustomer,
        ItemStatus status,
        String reviewNote,
        Long reviewedBy,
        Instant reviewedAt,
        Instant createdAt) {

    public static AdminItemView of(FlashSaleItem item, SessionStatus sessionStatus) {
        return new AdminItemView(item.getId(), item.getSessionId(), sessionStatus, item.getRestaurantId(),
                item.getRestaurantName(), item.getMerchantId(), item.getDishId(), item.getDishName(),
                item.getDishImageUrl(), item.getOriginalPrice(), item.getSalePrice(),
                DiscountCalculator.percent(item.getOriginalPrice(), item.getSalePrice()), item.getTotalQuantity(),
                item.getMaxPerCustomer(), item.getStatus(), item.getReviewNote(), item.getReviewedBy(),
                item.getReviewedAt(), item.getCreatedAt());
    }
}
