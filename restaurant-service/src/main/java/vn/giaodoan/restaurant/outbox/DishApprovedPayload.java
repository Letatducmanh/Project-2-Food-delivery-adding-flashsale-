package vn.giaodoan.restaurant.outbox;

import java.time.Instant;
import java.util.UUID;

/**
 * Payload của sự kiện {@code DishApproved} (tính năng 005, contracts/restaurant-events.md mục 2). Không có giá, mô tả,
 * khóa hay đường dẫn ảnh, số điện thoại.
 *
 * @param eventId    bằng {@code outbox_events.id}
 * @param ownerId    {@code restaurants.owner_id} của quán chứa món
 * @param dishName   tên món tại thời điểm duyệt
 * @param occurredAt bằng {@code reviewed_at} của món
 */
public record DishApprovedPayload(UUID eventId, Long dishId, Long restaurantId, Long ownerId, String dishName,
        Instant occurredAt) {
}
