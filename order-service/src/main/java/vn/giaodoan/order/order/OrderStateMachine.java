package vn.giaodoan.order.order;

import java.util.Optional;

import vn.giaodoan.order.outbox.OrderEventWriter;

/**
 * Máy trạng thái của đơn (FR-042, data-model.md mục 2; research.md D156), lớp thuần. Thao tác HTTP ({@link OrderAction}):
 * đúng bảy bước hợp lệ, gồm sáu bước của 008 và khách hủy đơn {@code PENDING_PAYMENT} (011, FR-164); mọi cặp (trạng thái,
 * thao tác) khác bị từ chối. Thao tác hệ thống ({@link SystemAction}): đúng bốn bước hợp lệ. Không có lối ra từ
 * {@code DELIVERING} ngoài {@code complete} (ĐM-01 không làm); {@code confirm} và {@code reject} chỉ từ
 * {@code PENDING_CONFIRMATION} (FR-165); {@code cancel} từ {@code PENDING_CONFIRMATION} hoặc {@code PENDING_PAYMENT}.
 */
public final class OrderStateMachine {

    /**
     * Một bước hợp lệ: trạng thái đích, lý do hủy (chỉ khi sang {@code CANCELLED}) và loại sự kiện outbox
     * ({@code null} khi bước không có sự kiện, như {@code start-preparing}).
     */
    public record Transition(OrderStatus to, CancelReason cancelReason, String eventType) {
    }

    private OrderStateMachine() {
    }

    /** Bước đi từ {@code from} bằng {@code action}, hoặc rỗng khi không hợp lệ. */
    public static Optional<Transition> transition(OrderStatus from, OrderAction action) {
        Transition transition = switch (action) {
            case CONFIRM -> from == OrderStatus.PENDING_CONFIRMATION
                    ? new Transition(OrderStatus.CONFIRMED, null, OrderEventWriter.CONFIRMED) : null;
            case REJECT -> from == OrderStatus.PENDING_CONFIRMATION
                    ? new Transition(OrderStatus.CANCELLED, CancelReason.RESTAURANT_REJECTED, OrderEventWriter.CANCELLED)
                    : null;
            case START_PREPARING -> from == OrderStatus.CONFIRMED
                    ? new Transition(OrderStatus.PREPARING, null, null) : null;
            case START_DELIVERING -> from == OrderStatus.PREPARING
                    ? new Transition(OrderStatus.DELIVERING, null, OrderEventWriter.DELIVERING) : null;
            case COMPLETE -> from == OrderStatus.DELIVERING
                    ? new Transition(OrderStatus.COMPLETED, null, OrderEventWriter.COMPLETED) : null;
            case CANCEL -> from == OrderStatus.PENDING_CONFIRMATION || from == OrderStatus.PENDING_PAYMENT
                    ? new Transition(OrderStatus.CANCELLED, CancelReason.CUSTOMER_CANCELLED, OrderEventWriter.CANCELLED)
                    : null;
        };
        return Optional.ofNullable(transition);
    }

    /**
     * Bước hệ thống từ {@code from} bằng {@code action} (bảng D156), hoặc rỗng khi không hợp lệ. {@code PAYMENT_COMPLETED}
     * không có sự kiện {@code order-events} (FR-103): quán chưa xác nhận gì.
     */
    public static Optional<Transition> transition(OrderStatus from, SystemAction action) {
        Transition transition = switch (action) {
            case PAYMENT_COMPLETED -> from == OrderStatus.PENDING_PAYMENT
                    ? new Transition(OrderStatus.PENDING_CONFIRMATION, null, null) : null;
            case PAYMENT_FAILED -> from == OrderStatus.PENDING_PAYMENT
                    ? new Transition(OrderStatus.CANCELLED, CancelReason.PAYMENT_FAILED, OrderEventWriter.CANCELLED)
                    : null;
            case PAYMENT_TIMEOUT -> from == OrderStatus.PENDING_PAYMENT
                    ? new Transition(OrderStatus.CANCELLED, CancelReason.PAYMENT_TIMEOUT, OrderEventWriter.CANCELLED)
                    : null;
            case CONFIRMATION_TIMEOUT -> from == OrderStatus.PENDING_CONFIRMATION
                    ? new Transition(OrderStatus.CANCELLED, CancelReason.CONFIRMATION_TIMEOUT,
                            OrderEventWriter.CANCELLED)
                    : null;
        };
        return Optional.ofNullable(transition);
    }
}
