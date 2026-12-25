package vn.giaodoan.flashsale.reservation;

import java.time.Instant;
import java.util.UUID;

/**
 * Nội dung {@code FlashSaleReserved} (tính năng 014; contracts/flashsale-reserved-event.md mục 2, research.md D213). Tên
 * thành phần của record chính là khóa JSON: thêm, bớt hay đổi tên phải sửa hợp đồng trước (spec 015 đọc theo). Không có phí
 * giao. {@code dishImageUrl} và {@code deliveryNote} có thể {@code null}, khóa vẫn có mặt.
 */
record ReservationReservedEvent(UUID eventId, String eventType, Instant occurredAt, UUID reservationId, long customerId,
        long itemId, long sessionId, long dishId, String dishName, String dishImageUrl, long restaurantId,
        String restaurantName, long merchantId, long originalPrice, long salePrice, int quantity, Instant expiresAt,
        String recipientName, String recipientPhone, String deliveryStreet, String deliveryWard, String deliveryProvince,
        String deliveryNote) {

    static final String TYPE = "FlashSaleReserved";

    /** Không in dữ liệu cá nhân nếu lỡ đưa sự kiện vào nhật ký (FR-113). */
    @Override
    public String toString() {
        return "ReservationReservedEvent[eventId=" + eventId + ", reservationId=" + reservationId + "]";
    }
}
