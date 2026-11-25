package vn.giaodoan.restaurant.outbox;

import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;
import vn.giaodoan.restaurant.restaurant.Restaurant;

/**
 * Ghi sự kiện của nhà hàng vào {@code outbox_events} (Transactional Outbox, contracts/restaurant-events.md). CHỈ GHI,
 * không phát lên Kafka. Bắt buộc chạy trong giao dịch của thao tác duyệt hoặc từ chối hồ sơ ({@code MANDATORY}): đổi trạng
 * thái và ghi sự kiện cùng thành công hoặc cùng rollback (SC-004). Payload được dựng bằng {@code JsonMapper} của Spring
 * Boot 4 (Jackson 3, gói {@code tools.jackson}); {@code eventId} bằng {@code id} của hàng.
 */
@Component
public class RestaurantEventWriter {

    static final String APPROVED = "RestaurantApproved";
    static final String REJECTED = "RestaurantRejected";

    private final OutboxEventRepository outbox;
    private final JsonMapper jsonMapper;

    public RestaurantEventWriter(OutboxEventRepository outbox, JsonMapper jsonMapper) {
        this.outbox = outbox;
        this.jsonMapper = jsonMapper;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void writeApproved(Restaurant restaurant, Instant occurredAt) {
        UUID eventId = UUID.randomUUID();
        RestaurantApprovedPayload payload = new RestaurantApprovedPayload(eventId, restaurant.getId(),
                restaurant.getOwnerId(), restaurant.getName(), occurredAt);
        outbox.save(OutboxEvent.pending(eventId, String.valueOf(restaurant.getId()), APPROVED,
                jsonMapper.writeValueAsString(payload), occurredAt));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void writeRejected(Restaurant restaurant, String reason, Instant occurredAt) {
        UUID eventId = UUID.randomUUID();
        RestaurantRejectedPayload payload = new RestaurantRejectedPayload(eventId, restaurant.getId(),
                restaurant.getOwnerId(), restaurant.getName(), reason, occurredAt);
        outbox.save(OutboxEvent.pending(eventId, String.valueOf(restaurant.getId()), REJECTED,
                jsonMapper.writeValueAsString(payload), occurredAt));
    }
}
