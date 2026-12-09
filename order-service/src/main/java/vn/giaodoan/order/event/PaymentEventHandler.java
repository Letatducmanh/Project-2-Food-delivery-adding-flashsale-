package vn.giaodoan.order.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import vn.giaodoan.event.consumer.EventEnvelope;
import vn.giaodoan.event.consumer.EventHandler;

/**
 * KHUNG nghiệp vụ nhận {@code payment-events} (tasks.md T021): nhận mọi loại sự kiện và CHƯA đổi dữ liệu đơn. Nghiệp vụ
 * thật (PaymentCompleted, PaymentFailed, PaymentRefunded) thay thân hàm này ở Phase 2 (research.md D152).
 */
@Component
public class PaymentEventHandler implements EventHandler {

    private static final Logger log = LoggerFactory.getLogger(PaymentEventHandler.class);

    @Override
    public void handle(EventEnvelope event) {
        log.debug("Nhận sự kiện thanh toán (chưa xử lý nghiệp vụ): eventId={}, eventType={}", event.eventId(),
                event.eventType());
    }
}
