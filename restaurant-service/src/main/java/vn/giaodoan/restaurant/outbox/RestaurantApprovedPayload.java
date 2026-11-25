package vn.giaodoan.restaurant.outbox;

import java.time.Instant;
import java.util.UUID;

/**
 * Payload của sự kiện {@code RestaurantApproved} (contracts/restaurant-events.md mục 2). Không có thông tin nhạy cảm
 * (không số điện thoại, không đường dẫn tệp, không nội dung giấy tờ).
 *
 * @param eventId        bằng {@code outbox_events.id}
 * @param occurredAt     bằng {@code reviewed_at} của nhà hàng (UTC)
 */
public record RestaurantApprovedPayload(UUID eventId, Long restaurantId, Long ownerId, String restaurantName,
        Instant occurredAt) {
}
