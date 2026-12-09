package vn.giaodoan.event.consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Idempotent Consumer (FR-020–FR-023, research.md D137): trong MỘT giao dịch, đọc phong bì, đánh dấu
 * {@code processed_events} trước, rồi mới chạy nghiệp vụ. Sự kiện đã có thì bỏ qua (không phải lỗi). Nghiệp vụ lỗi thì
 * cả hai rollback và lỗi được ném lại để bộ xử lý lỗi của Kafka thử lại hoặc đẩy vào topic thông điệp hỏng.
 *
 * <p>Bên nhận gọi {@link #process} trong phương thức {@code @KafkaListener}; xác nhận đã đọc ({@code ack-mode: record})
 * xảy ra sau khi phương thức trả về, tức sau khi giao dịch đã commit.
 */
public class IdempotentEventProcessor {

    private static final Logger log = LoggerFactory.getLogger(IdempotentEventProcessor.class);

    private final ProcessedEventStore store;
    private final JsonMapper mapper;

    public IdempotentEventProcessor(ProcessedEventStore store, JsonMapper mapper) {
        this.store = store;
        this.mapper = mapper;
    }

    /**
     * Xử lý một thông điệp đúng một lần theo {@code eventId}.
     *
     * @param topic   topic đã nhận
     * @param value   giá trị thông điệp (văn bản JSON)
     * @param handler nghiệp vụ của service
     * @throws InvalidEventException khi phong bì sai (không ghi gì)
     */
    @Transactional
    public void process(String topic, String value, EventHandler handler) {
        EventEnvelope event = EventEnvelope.parse(topic, value, mapper);
        if (!store.tryMarkProcessed(event.eventId(), topic, event.eventType())) {
            log.debug("Bỏ qua sự kiện trùng: eventId={}, eventType={}, topic={}", event.eventId(), event.eventType(),
                    topic);
            return;
        }
        handler.handle(event);
    }
}
