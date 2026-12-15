package vn.giaodoan.payment.payment;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.giaodoan.payment.payment.CodPaymentService.NewPayment;
import vn.giaodoan.payment.payment.CodPaymentService.OrderEventType;
import vn.giaodoan.payment.refund.RefundService;
import vn.giaodoan.payment.refund.RefundTrigger;

/**
 * Ghi {@code payments} của đơn VNPAY theo bảng quy tắc research.md D152 (FR-150–FR-153). Cạnh {@link CodPaymentService},
 * không thay nó. Chạy trong giao dịch của {@code IdempotentEventProcessor}.
 *
 * <ul>
 *   <li>{@code OrderCreated}: chưa có bản ghi thì tạo {@code VNPAY}/{@code PENDING} kèm hạn thanh toán; đã có thì không làm
 *       gì.</li>
 *   <li>{@code OrderCancelled}: chưa có thì tạo {@code CANCELLED} (không hạn); {@code PENDING} → {@code CANCELLED} (cập
 *       nhật có điều kiện theo {@code status} và {@code version}); {@code PAID} → tạo lệnh hoàn (một lần duy nhất)
 *       và chạy sau commit; còn lại không làm gì.</li>
 *   <li>{@code OrderCompleted}: không đổi dữ liệu (FR-151).</li>
 * </ul>
 *
 * Tối đa {@value #MAX_ROUNDS} vòng khi bản ghi bị đổi đồng thời; quá thì ném {@link PaymentConflictException}. Không đọc
 * {@code OrderCancelled.paymentStatus} (F4): quyết định theo chính {@code payments}.
 */
@Service
public class VnpayPaymentService {

    static final int MAX_ROUNDS = 3;

    private static final Logger log = LoggerFactory.getLogger(VnpayPaymentService.class);

    private final PaymentRepository repository;
    private final RefundService refunds;
    private final RefundTrigger refundTrigger;

    public VnpayPaymentService(PaymentRepository repository, RefundService refunds, RefundTrigger refundTrigger) {
        this.repository = repository;
        this.refunds = refunds;
        this.refundTrigger = refundTrigger;
    }

    /**
     * Một sự kiện của đơn VNPAY đã qua kiểm phong bì. {@code newPayment} và {@code paymentDeadline} chỉ được gọi khi cần tạo
     * bản ghi và ném {@code InvalidEventException} nếu dữ liệu sai; {@code cancelReason} đã kiểm, chỉ có ở
     * {@code OrderCancelled}.
     */
    public record VnpayOrderEvent(UUID eventId, OrderEventType type, long orderId, Supplier<NewPayment> newPayment,
            Supplier<Instant> paymentDeadline, OrderCancelReason cancelReason) {
    }

    @Transactional
    public void apply(VnpayOrderEvent event) {
        switch (event.type()) {
            case CREATED -> created(event);
            case CANCELLED -> cancelled(event);
            case COMPLETED -> log.debug("Đơn VNPAY {}: OrderCompleted không đổi dữ liệu thanh toán (eventId {})",
                    event.orderId(), event.eventId());
        }
    }

    private void created(VnpayOrderEvent event) {
        for (int round = 1; round <= MAX_ROUNDS; round++) {
            if (repository.findByOrderId(event.orderId()).isPresent()) {
                return;
            }
            NewPayment data = event.newPayment().get();
            Instant deadline = event.paymentDeadline().get();
            int inserted = repository.insertIfAbsent(event.orderId(), data.orderCode(), data.customerId(),
                    PaymentMethod.VNPAY.name(), data.amount(), PaymentStatus.PENDING.name(), null, deadline);
            if (inserted == 1) {
                log.debug("Thanh toán đơn VNPAY {}: tạo PENDING hạn {} (eventId {})", event.orderId(), deadline,
                        event.eventId());
                return;
            }
        }
        throw conflict(event);
    }

    private void cancelled(VnpayOrderEvent event) {
        for (int round = 1; round <= MAX_ROUNDS; round++) {
            Optional<Payment> current = repository.findByOrderId(event.orderId());
            if (current.isEmpty()) {
                NewPayment data = event.newPayment().get();
                int inserted = repository.insertIfAbsent(event.orderId(), data.orderCode(), data.customerId(),
                        PaymentMethod.VNPAY.name(), data.amount(), PaymentStatus.CANCELLED.name(), null, null);
                if (inserted == 1) {
                    log.debug("Thanh toán đơn VNPAY {}: tạo CANCELLED (eventId {})", event.orderId(), event.eventId());
                    return;
                }
                continue;
            }
            Payment payment = current.get();
            switch (payment.getStatus()) {
                case PENDING -> {
                    int changed = repository.changeStatus(payment.getId(), PaymentStatus.PENDING.name(),
                            payment.getVersion(), PaymentStatus.CANCELLED.name(), null);
                    if (changed == 1) {
                        log.debug("Thanh toán đơn VNPAY {}: PENDING → CANCELLED (eventId {})", event.orderId(),
                                event.eventId());
                        return;
                    }
                }
                case PAID -> {
                    // Khóa dòng payments trước khi tạo lệnh hoàn (research.md D153); lần gọi cổng chạy sau commit
                    repository.lockById(payment.getId());
                    refunds.requestRefund(payment.getId(), RefundService.Reason.forCancelReason(event.cancelReason()))
                            .ifPresent(refundTrigger::trigger);
                    return;
                }
                default -> {
                    return;
                }
            }
        }
        throw conflict(event);
    }

    private static PaymentConflictException conflict(VnpayOrderEvent event) {
        return new PaymentConflictException("Thanh toán đơn " + event.orderId() + " bị đổi đồng thời quá " + MAX_ROUNDS
                + " lần khi xử lý " + event.type().eventType() + " (eventId " + event.eventId() + ")");
    }
}
