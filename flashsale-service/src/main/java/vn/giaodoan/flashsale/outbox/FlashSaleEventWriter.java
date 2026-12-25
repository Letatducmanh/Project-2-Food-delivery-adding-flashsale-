package vn.giaodoan.flashsale.outbox;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;
import vn.giaodoan.flashsale.session.FlashSaleSession;

/**
 * Ghi sự kiện {@code FlashSaleSessionStarted} vào {@code outbox_events} (contracts/flashsale-events.md, research.md D199).
 * CHỈ GHI; {@link OutboxPublisher} phát lên Kafka sau. Bắt buộc chạy trong giao dịch mở phiên ({@code MANDATORY}): chuyển phiên sang
 * {@code ACTIVE} và dòng sự kiện cùng thành công hoặc cùng rollback; gọi ngoài giao dịch thì ném
 * {@code IllegalTransactionStateException}.
 */
@Component
public class FlashSaleEventWriter {

    public static final String SESSION_STARTED = "FlashSaleSessionStarted";

    private final OutboxEventRepository outbox;
    private final JsonMapper jsonMapper;

    public FlashSaleEventWriter(OutboxEventRepository outbox, JsonMapper jsonMapper) {
        this.outbox = outbox;
        this.jsonMapper = jsonMapper;
    }

    /**
     * @param session   phiên vừa mở (tên và giờ theo database lúc mở)
     * @param itemCount số món đã nạp (có đủ khóa Redis) của phiên lúc mở; {@code 0} với phiên rỗng
     * @param now       giờ mở THỰC (có thể muộn hơn {@code startAt} khi mở muộn)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void writeSessionStarted(FlashSaleSession session, int itemCount, Instant now) {
        UUID eventId = UUID.randomUUID();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventId", eventId);
        payload.put("eventType", SESSION_STARTED);
        payload.put("occurredAt", now);
        payload.put("sessionId", session.getId());
        payload.put("name", session.getName());
        payload.put("startAt", session.getStartAt());
        payload.put("endAt", session.getEndAt());
        payload.put("itemCount", itemCount);
        outbox.save(OutboxEvent.pending(eventId, session.getId(), SESSION_STARTED, jsonMapper.writeValueAsString(payload),
                now));
    }
}
