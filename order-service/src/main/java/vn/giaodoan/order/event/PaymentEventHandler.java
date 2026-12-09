package vn.giaodoan.order.event;

import org.springframework.stereotype.Component;

import vn.giaodoan.event.consumer.EventEnvelope;
import vn.giaodoan.event.consumer.EventHandler;

/**
 * Nghiệp vụ nhận {@code payment-events} (research.md D155): chuyển cho {@link OrderPaymentService}. Từ Phase 2 xử lý
 * {@code PaymentCompleted} và {@code PaymentFailed}; {@code PaymentRefunded} và loại lạ bị bỏ qua cho tới Phase 3.
 */
@Component
public class PaymentEventHandler implements EventHandler {

    private final OrderPaymentService payments;

    PaymentEventHandler(OrderPaymentService payments) {
        this.payments = payments;
    }

    @Override
    public void handle(EventEnvelope event) {
        payments.handle(event);
    }
}
