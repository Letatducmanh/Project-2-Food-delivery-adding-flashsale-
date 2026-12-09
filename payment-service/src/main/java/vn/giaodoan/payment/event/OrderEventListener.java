package vn.giaodoan.payment.event;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import vn.giaodoan.event.consumer.IdempotentEventProcessor;

/**
 * Nhận {@code order-events} theo nhóm {@code payment-service} (FR-032). Mỗi thông điệp đi qua
 * {@link IdempotentEventProcessor}: đánh dấu {@code processed_events} và ghi {@code payments} trong một giao dịch; xác nhận
 * đã đọc ({@code ack-mode: record}) sau khi giao dịch commit. Lỗi được ném lại cho bộ xử lý lỗi (thử lại hoặc DLT).
 */
@Component
public class OrderEventListener {

    /** Mã container, để test dừng và chạy lại bên nhận qua {@code KafkaListenerEndpointRegistry}. */
    public static final String LISTENER_ID = "payment-order-events";

    private final IdempotentEventProcessor processor;
    private final OrderEventHandler handler;

    public OrderEventListener(IdempotentEventProcessor processor, OrderEventHandler handler) {
        this.processor = processor;
        this.handler = handler;
    }

    @KafkaListener(id = LISTENER_ID, topics = "order-events", groupId = "${spring.kafka.consumer.group-id}")
    public void onMessage(ConsumerRecord<String, String> record) {
        processor.process(record.topic(), record.value(), handler);
    }
}
