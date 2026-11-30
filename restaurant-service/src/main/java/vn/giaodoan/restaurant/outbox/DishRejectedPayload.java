package vn.giaodoan.restaurant.outbox;

import java.time.Instant;
import java.util.UUID;

/**
 * Payload của sự kiện {@code DishRejected} (tính năng 005, contracts/restaurant-events.md mục 3): như
 * {@link DishApprovedPayload} cộng thêm {@code reason}, bằng {@code review_note} đã bỏ khoảng trắng hai đầu.
 */
public record DishRejectedPayload(UUID eventId, Long dishId, Long restaurantId, Long ownerId, String dishName,
        String reason, Instant occurredAt) {
}
