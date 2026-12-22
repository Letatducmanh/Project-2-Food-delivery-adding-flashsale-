package vn.giaodoan.flashsale.item;

import java.time.Instant;

import vn.giaodoan.flashsale.session.SessionStatus;

/**
 * Đăng ký món ở API Merchant (contracts/common.md mục 6). KHÔNG có {@code merchantId}, {@code reviewedBy},
 * {@code soldQuantity}, {@code version}. {@code sessionStatus} luôn có (FR-208, FR-214).
 */
public record MerchantItemView(
        long id,
        long sessionId,
        SessionStatus sessionStatus,
        long restaurantId,
        String restaurantName,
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
        Instant reviewedAt,
        Instant createdAt) {

    public static MerchantItemView of(FlashSaleItem item, SessionStatus sessionStatus) {
        return new MerchantItemView(item.getId(), item.getSessionId(), sessionStatus, item.getRestaurantId(),
                item.getRestaurantName(), item.getDishId(), item.getDishName(), item.getDishImageUrl(),
                item.getOriginalPrice(), item.getSalePrice(),
                DiscountCalculator.percent(item.getOriginalPrice(), item.getSalePrice()), item.getTotalQuantity(),
                item.getMaxPerCustomer(), item.getStatus(), item.getReviewNote(), item.getReviewedAt(),
                item.getCreatedAt());
    }
}
