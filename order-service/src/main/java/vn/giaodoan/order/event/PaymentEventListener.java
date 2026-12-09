package vn.giaodoan.order.event;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import vn.giaodoan.event.consumer.IdempotentEventProcessor;

/**
 * Bộ nghe {@code payment-events} (research.md D152). Chỉ chuyển thông điệp cho {@link IdempotentEventProcessor}: phong
 * bì sai ném {@code InvalidEventException} đi thẳng vào topic thông điệp hỏng; nghiệp vụ chạy trong cùng giao dịch với
 * dòng {@code processed_events}. Xác nhận đã đọc ({@code ack-mode: record}) sau khi giao dịch đã commit.
 */
@Component
public class PaymentEventListener {

    public static final String LISTENER_ID = "order-payment-events";

    private final IdempotentEventProcessor processor;
    private final PaymentEventHandler handler;

    public PaymentEventListener(IdempotentEventProcessor processor, PaymentEventHandler handler) {
        this.processor = processor;
        this.handler = handler;
    }

    @KafkaListener(id = LISTENER_ID, topics = "payment-events", groupId = "order-service")
    public void onMessage(ConsumerRecord<String, String> record) {
        processor.process(record.topic(), record.value(), handler);
    }
}
