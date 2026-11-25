package vn.giaodoan.restaurant.outbox;

import java.time.Instant;
import java.util.UUID;

/**
 * Payload của sự kiện {@code RestaurantRejected} (contracts/restaurant-events.md mục 3): như
 * {@link RestaurantApprovedPayload} cộng thêm {@code reason}, bằng {@code review_note} đã bỏ khoảng trắng hai đầu.
 */
public record RestaurantRejectedPayload(UUID eventId, Long restaurantId, Long ownerId, String restaurantName,
        String reason, Instant occurredAt) {
}
