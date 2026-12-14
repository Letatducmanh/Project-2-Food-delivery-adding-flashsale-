package vn.giaodoan.order.event;

import org.springframework.stereotype.Component;

import vn.giaodoan.event.consumer.EventEnvelope;
import vn.giaodoan.event.consumer.EventHandler;

/**
 * Nghiệp vụ nhận {@code payment-events} (research.md D155): chuyển cho {@link OrderPaymentService}, nơi xử lý
 * {@code PaymentCompleted}, {@code PaymentFailed} và {@code PaymentRefunded}; loại lạ bị bỏ qua.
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
