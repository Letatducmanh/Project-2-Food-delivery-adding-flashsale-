package vn.giaodoan.restaurant.outbox;

import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;
import vn.giaodoan.restaurant.menu.Dish;
import vn.giaodoan.restaurant.restaurant.Restaurant;

/**
 * Ghi sự kiện của món vào {@code outbox_events} (Transactional Outbox, tính năng 005,
 * contracts/restaurant-events.md), song song với {@link RestaurantEventWriter}. CHỈ GHI, không phát lên Kafka. Bắt buộc
 * chạy trong giao dịch của thao tác duyệt hoặc từ chối món ({@code MANDATORY}): đổi trạng thái và ghi sự kiện cùng thành
 * công hoặc cùng rollback. {@code aggregate_type = Dish}, {@code aggregate_id} = mã món (khóa message sau này).
 */
@Component
public class DishEventWriter {

    static final String APPROVED = "DishApproved";
    static final String REJECTED = "DishRejected";

    private final OutboxEventRepository outbox;
    private final JsonMapper jsonMapper;

    public DishEventWriter(OutboxEventRepository outbox, JsonMapper jsonMapper) {
        this.outbox = outbox;
        this.jsonMapper = jsonMapper;
    }

    /**
     * @param restaurant quán chứa món (nguồn của {@code ownerId})
     * @param occurredAt cùng giá trị với {@code reviewed_at} của món
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void writeApproved(Dish dish, Restaurant restaurant, Instant occurredAt) {
        UUID eventId = UUID.randomUUID();
        DishApprovedPayload payload = new DishApprovedPayload(eventId, dish.getId(), dish.getRestaurantId(),
                restaurant.getOwnerId(), dish.getName(), occurredAt);
        save(eventId, dish, APPROVED, jsonMapper.writeValueAsString(payload), occurredAt);
    }

    /** @param reason lý do đã chuẩn hóa, bằng {@code review_note} của món */
    @Transactional(propagation = Propagation.MANDATORY)
    public void writeRejected(Dish dish, Restaurant restaurant, String reason, Instant occurredAt) {
        UUID eventId = UUID.randomUUID();
        DishRejectedPayload payload = new DishRejectedPayload(eventId, dish.getId(), dish.getRestaurantId(),
                restaurant.getOwnerId(), dish.getName(), reason, occurredAt);
        save(eventId, dish, REJECTED, jsonMapper.writeValueAsString(payload), occurredAt);
    }

    private void save(UUID eventId, Dish dish, String eventType, String payloadJson, Instant occurredAt) {
        outbox.save(OutboxEvent.pending(eventId, OutboxEvent.DISH_AGGREGATE, String.valueOf(dish.getId()), eventType,
                payloadJson, occurredAt));
    }
}
