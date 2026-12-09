package vn.giaodoan.payment.payment;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ghi {@code payments} của đơn COD theo bảng quy tắc research.md D139 (FR-033–FR-038, C2, C3). Chạy trong giao dịch của
 * {@code IdempotentEventProcessor} (cùng giao dịch với dòng {@code processed_events}).
 *
 * <ul>
 *   <li>Chưa có bản ghi: tạo bằng {@link PaymentRepository#insertIfAbsent}; 0 dòng nghĩa là một sự kiện khác của cùng đơn
 *       vừa tạo (kể cả đồng thời), đọc lại và áp quy tắc.</li>
 *   <li>Đã có: đổi bằng {@link PaymentRepository#changeStatus} theo {@code status} và {@code version} đã đọc; 0 dòng thì
 *       đọc lại và áp lại quy tắc.</li>
 *   <li>Tối đa {@value #MAX_ROUNDS} vòng; quá thì ném {@link PaymentConflictException} (lỗi tạm thời, bên nhận thử lại).</li>
 * </ul>
 */
@Service
public class CodPaymentService {

    static final int MAX_ROUNDS = 3;

    private static final Logger log = LoggerFactory.getLogger(CodPaymentService.class);

    private final PaymentRepository repository;

    public CodPaymentService(PaymentRepository repository) {
        this.repository = repository;
    }

    /** Loại sự kiện payment-service xử lý (các loại khác bỏ qua trước khi tới đây). */
    public enum OrderEventType {
        CREATED("OrderCreated", PaymentStatus.PENDING),
        COMPLETED("OrderCompleted", PaymentStatus.PAID),
        CANCELLED("OrderCancelled", PaymentStatus.CANCELLED);

        private final String eventType;
        private final PaymentStatus statusWhenCreated;

        OrderEventType(String eventType, PaymentStatus statusWhenCreated) {
            this.eventType = eventType;
            this.statusWhenCreated = statusWhenCreated;
        }

        public String eventType() {
            return eventType;
        }

        public static Optional<OrderEventType> of(String eventType) {
            for (OrderEventType type : values()) {
                if (type.eventType.equals(eventType)) {
                    return Optional.of(type);
                }
            }
            return Optional.empty();
        }
    }

    /** Dữ liệu để tạo bản ghi; chỉ đọc (và kiểm) khi thật sự cần tạo. */
    public record NewPayment(String orderCode, long customerId, long amount) {
    }

    /**
     * Một sự kiện COD đã qua kiểm phong bì. {@code newPayment} và {@code occurredAt} chỉ được gọi khi cần (tạo bản ghi; chuyển
     * hoặc tạo {@code PAID}) và ném {@code InvalidEventException} nếu dữ liệu sai (contracts/order-events.md mục 1).
     */
    public record CodOrderEvent(UUID eventId, OrderEventType type, long orderId, Supplier<NewPayment> newPayment,
            Supplier<Instant> occurredAt) {
    }

    @Transactional
    public void apply(CodOrderEvent event) {
        for (int round = 1; round <= MAX_ROUNDS; round++) {
            Optional<Payment> current = repository.findByOrderId(event.orderId());
            if (current.isEmpty()) {
                if (create(event)) {
                    return;
                }
                continue;
            }
            Payment payment = current.get();
            Optional<PaymentStatus> target = target(event, payment);
            if (target.isEmpty()) {
                return;
            }
            Instant paidAt = target.get() == PaymentStatus.PAID ? event.occurredAt().get() : null;
            int changed = repository.changeStatus(payment.getId(), payment.getStatus().name(), payment.getVersion(),
                    target.get().name(), paidAt);
            if (changed == 1) {
                log.debug("Thanh toán đơn {}: {} → {} ({}, eventId {})", event.orderId(), payment.getStatus(),
                        target.get(), event.type().eventType(), event.eventId());
                return;
            }
        }
        throw new PaymentConflictException("Thanh toán đơn " + event.orderId() + " bị đổi đồng thời quá " + MAX_ROUNDS
                + " lần khi xử lý " + event.type().eventType() + " (eventId " + event.eventId() + ")");
    }

    /** {@code true} khi đã tạo; {@code false} khi bản ghi đã có (do sự kiện khác), cần đọc lại. */
    private boolean create(CodOrderEvent event) {
        PaymentStatus status = event.type().statusWhenCreated;
        Instant paidAt = status == PaymentStatus.PAID ? event.occurredAt().get() : null;
        NewPayment data = event.newPayment().get();
        int inserted = repository.insertIfAbsent(event.orderId(), data.orderCode(), data.customerId(),
                PaymentMethod.COD.name(), data.amount(), status.name(), paidAt);
        if (inserted == 1) {
            log.debug("Thanh toán đơn {}: tạo {} ({}, eventId {})", event.orderId(), status, event.type().eventType(),
                    event.eventId());
            return true;
        }
        return false;
    }

    /** Trạng thái đích theo bảng D139; rỗng khi giữ nguyên. */
    private static Optional<PaymentStatus> target(CodOrderEvent event, Payment payment) {
        PaymentStatus current = payment.getStatus();
        switch (event.type()) {
            case COMPLETED -> {
                if (current == PaymentStatus.PENDING) {
                    return Optional.of(PaymentStatus.PAID);
                }
                if (current == PaymentStatus.CANCELLED) {
                    log.warn("Thanh toán đơn {} đã CANCELLED, giữ nguyên khi nhận OrderCompleted (eventId {})",
                            event.orderId(), event.eventId());
                }
                return Optional.empty();
            }
            case CANCELLED -> {
                if (current == PaymentStatus.PENDING) {
                    return Optional.of(PaymentStatus.CANCELLED);
                }
                if (current == PaymentStatus.PAID) {
                    log.warn("Thanh toán đơn {} đã PAID, giữ nguyên khi nhận OrderCancelled (eventId {})",
                            event.orderId(), event.eventId());
                }
                return Optional.empty();
            }
            default -> {
                // OrderCreated đến muộn: bản ghi đã có thì giữ nguyên
                return Optional.empty();
            }
        }
    }
}
