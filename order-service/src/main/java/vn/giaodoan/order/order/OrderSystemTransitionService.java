package vn.giaodoan.order.order;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import vn.giaodoan.order.config.OrderProperties;
import vn.giaodoan.order.outbox.OrderEventWriter;


/**
 * Bước hệ thống lên đơn (tính năng 011, research.md D155, D156; FR-161–FR-163, FR-302), cạnh
 * {@link OrderTransitionService} (thao tác của khách và quán). Trong MỘT giao dịch: đọc đơn, kiểm {@link OrderStateMachine}
 * với {@link SystemAction}, cập nhật có điều kiện theo {@code status} và {@code version}, ghi mốc lịch sử {@code SYSTEM}
 * ({@code actor_id} rỗng), ghi {@code OrderCancelled} nếu bước có sự kiện.
 *
 * <p>Thua đua hoặc đơn đã sang trạng thái khác KHÔNG phải lỗi (trả {@link Outcome#SKIPPED}); chỉ khi cập nhật không đổi dòng
 * nào mà đơn vẫn ở trạng thái cũ (bên khác vừa đổi {@code version}) thì trả {@link Outcome#CONFLICT} để bên gọi đọc lại và
 * thử lại.
 */
@Service
public class OrderSystemTransitionService {

    /** Kết quả một bước hệ thống. */
    public enum Outcome {
        /** Đã đổi đơn. */
        APPLIED,
        /** Đơn đã ở trạng thái khác (hoặc thua đua): bỏ qua, không lỗi (FR-163). */
        SKIPPED,
        /** Cập nhật không đổi dòng nào nhưng đơn vẫn ở trạng thái cũ ({@code version} bị đổi): đọc lại rồi thử lại. */
        CONFLICT,
        /** Không có đơn này. */
        NOT_FOUND
    }

    static final String PAID_NOTE = "Đã thanh toán VNPay";
    static final String PAYMENT_FAILED_NOTE = "Thanh toán VNPay không thành công";
    static final String PAYMENT_TIMEOUT_NOTE = "Quá hạn thanh toán";
    static final String CONFIRMATION_TIMEOUT_NOTE = "Quán không xác nhận kịp";

    private final OrderRepository orders;
    private final OrderStatusHistoryRepository history;
    private final OrderEventWriter events;
    private final OrderProperties properties;
    private final Clock clock;

    OrderSystemTransitionService(OrderRepository orders, OrderStatusHistoryRepository history, OrderEventWriter events,
            OrderProperties properties, Clock clock) {
        this.orders = orders;
        this.history = history;
        this.events = events;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Thực hiện {@code action} trên đơn {@code orderId}.
     *
     * @param paidAt thời điểm khách trả, chỉ dùng với {@link SystemAction#PAYMENT_COMPLETED} (bắt buộc), ngược lại bỏ qua
     */
    @Transactional
    public Outcome apply(SystemAction action, long orderId, Instant paidAt) {
        Optional<Order> found = orders.findById(orderId);
        if (found.isEmpty()) {
            return Outcome.NOT_FOUND;
        }
        Order order = found.get();
        Optional<OrderStateMachine.Transition> step = OrderStateMachine.transition(order.getStatus(), action);
        if (step.isEmpty()) {
            return Outcome.SKIPPED;
        }
        OrderStatus from = order.getStatus();
        OrderStatus to = step.get().to();
        Instant now = clock.instant();
        int updated;
        if (action == SystemAction.PAYMENT_COMPLETED) {
            // hạn xác nhận tính từ lúc order-service xử lý (A5), không theo paidAt
            updated = orders.paymentCompleted(order.getId(), order.getVersion(), paidAt,
                    now.plus(properties.confirmTimeout()), now);
        } else {
            updated = orders.transition(order.getId(), from, order.getVersion(), to, now, null, null, null, null,
                    to == OrderStatus.CANCELLED ? now : null, step.get().cancelReason(), null, null, null, null);
        }
        if (updated == 0) {
            OrderStatus current = orders.findById(orderId).map(Order::getStatus).orElse(null);
            return current == from ? Outcome.CONFLICT : Outcome.SKIPPED;
        }
        history.save(OrderStatusHistory.of(order.getId(), from, to, action.actor(), null, note(action), now));
        if (step.get().eventType() != null) {
            events.writeTransition(step.get().eventType(), order, to, step.get().cancelReason(),
                    order.getPaymentStatus(), now);
        }
        return Outcome.APPLIED;
    }

    private static String note(SystemAction action) {
        return switch (action) {
            case PAYMENT_COMPLETED -> PAID_NOTE;
            case PAYMENT_FAILED -> PAYMENT_FAILED_NOTE;
            case PAYMENT_TIMEOUT -> PAYMENT_TIMEOUT_NOTE;
            case CONFIRMATION_TIMEOUT -> CONFIRMATION_TIMEOUT_NOTE;
        };
    }
}
