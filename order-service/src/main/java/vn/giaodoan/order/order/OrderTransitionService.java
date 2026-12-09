package vn.giaodoan.order.order;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.giaodoan.order.outbox.OrderEventWriter;
import vn.giaodoan.order.web.ApiException;
import vn.giaodoan.order.web.ErrorCode;

/**
 * Đổi trạng thái đơn (FR-041–FR-051, research.md D93) trong MỘT giao dịch: đọc đơn, kiểm quyền theo người làm (chủ quán:
 * {@code merchant_id}, khác thì {@code 403}; khách: {@code customer_id}, khác thì {@code 404}), kiểm
 * {@link OrderStateMachine}, cập nhật có điều kiện ({@link OrderRepository#transition}), chèn mốc lịch sử, ghi sự kiện
 * outbox nếu bước có sự kiện. Cập nhật đổi 0 dòng (thua khi tranh) thì đọc lại và trả {@code 409} kèm trạng thái hiện tại.
 */
@Service
public class OrderTransitionService {

    static final String FORBIDDEN_MESSAGE = "Bạn không có quyền xử lý đơn hàng này";
    static final String INVALID_MESSAGE = "Không thể chuyển đơn sang trạng thái này";
    static final String CANCEL_AFTER_CONFIRM_MESSAGE = "Không thể hủy: quán đã xác nhận đơn";
    static final String ALREADY_CANCELLED_MESSAGE = "Đơn đã bị hủy";

    private final OrderRepository orders;
    private final OrderStatusHistoryRepository history;
    private final OrderEventWriter events;
    private final OrderDetailMapper mapper;
    private final Clock clock;

    OrderTransitionService(OrderRepository orders, OrderStatusHistoryRepository history, OrderEventWriter events,
            OrderDetailMapper mapper, Clock clock) {
        this.orders = orders;
        this.history = history;
        this.events = events;
        this.mapper = mapper;
        this.clock = clock;
    }

    /**
     * Thực hiện {@code action} trên đơn {@code orderId} với người làm {@code actorId} (vai trò theo
     * {@link OrderAction#actor()}).
     *
     * @param note lý do đã chuẩn hóa: bắt buộc với {@code reject}, tùy chọn với {@code cancel}; thành {@code cancel_note}
     *             và ghi chú của mốc lịch sử
     */
    @Transactional
    public OrderDetail apply(OrderAction action, long actorId, long orderId, String note) {
        Order order = orders.findById(orderId).orElseThrow(OrderQueryService::notFound);
        checkOwner(action, actorId, order);
        OrderStateMachine.Transition step = OrderStateMachine.transition(order.getStatus(), action)
                .orElseThrow(() -> invalid(action, order.getStatus()));

        Instant now = clock.instant();
        OrderStatus to = step.to();
        // FR-102: hoàn tất đơn COD là đã thu tiền; đặt "đã trả" trong cùng câu UPDATE. Đơn VNPAY đã PAID từ trước giữ
        // nguyên payment_status và paid_at (hai tham số null thì COALESCE giữ giá trị cũ)
        boolean collectsCash = to == OrderStatus.COMPLETED && order.getPaymentMethod() == PaymentMethod.COD;
        int updated = orders.transition(order.getId(), order.getStatus(), order.getVersion(), to, now,
                to == OrderStatus.CONFIRMED ? now : null,
                to == OrderStatus.PREPARING ? now : null,
                to == OrderStatus.DELIVERING ? now : null,
                to == OrderStatus.COMPLETED ? now : null,
                to == OrderStatus.CANCELLED ? now : null,
                step.cancelReason(),
                to == OrderStatus.CANCELLED ? note : null,
                collectsCash ? PaymentStatus.PAID : null,
                collectsCash ? now : null,
                null);
        if (updated == 0) {
            OrderStatus current = orders.findById(orderId).map(Order::getStatus).orElse(order.getStatus());
            throw invalid(action, current);
        }
        history.save(OrderStatusHistory.of(order.getId(), order.getStatus(), to, action.actor(), actorId, note, now));
        if (step.eventType() != null) {
            events.writeTransition(step.eventType(), order, to, step.cancelReason(),
                    collectsCash ? PaymentStatus.PAID : order.getPaymentStatus(), now);
        }
        return mapper.toDetail(orders.findById(orderId).orElseThrow());
    }

    private static void checkOwner(OrderAction action, long actorId, Order order) {
        if (action.actor() == ActorType.CUSTOMER) {
            if (order.getCustomerId() != actorId) {
                throw OrderQueryService.notFound();
            }
        } else if (order.getMerchantId() != actorId) {
            throw forbidden();
        }
    }

    static ApiException forbidden() {
        return new ApiException(HttpStatus.FORBIDDEN, ErrorCode.FORBIDDEN, FORBIDDEN_MESSAGE);
    }

    private static ApiException invalid(OrderAction action, OrderStatus current) {
        String message = INVALID_MESSAGE;
        if (action == OrderAction.CANCEL) {
            message = current == OrderStatus.CANCELLED ? ALREADY_CANCELLED_MESSAGE : CANCEL_AFTER_CONFIRM_MESSAGE;
        }
        return new ApiException(HttpStatus.CONFLICT, ErrorCode.INVALID_STATUS_TRANSITION, message, List.of(),
                Map.of("currentStatus", current));
    }
}
