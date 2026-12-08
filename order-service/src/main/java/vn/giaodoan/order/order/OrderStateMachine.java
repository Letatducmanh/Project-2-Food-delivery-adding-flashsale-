package vn.giaodoan.order.order;

import java.util.Optional;

import vn.giaodoan.order.outbox.OrderEventWriter;

/**
 * Máy trạng thái của đơn (FR-042, data-model.md mục 2), lớp thuần. Đúng sáu bước hợp lệ; mọi cặp (trạng thái, thao tác)
 * khác bị từ chối. Không có lối ra từ {@code DELIVERING} ngoài {@code complete} (ĐM-01 không làm); {@code reject} và
 * {@code cancel} chỉ từ {@code PENDING_CONFIRMATION}.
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
            case CANCEL -> from == OrderStatus.PENDING_CONFIRMATION
                    ? new Transition(OrderStatus.CANCELLED, CancelReason.CUSTOMER_CANCELLED, OrderEventWriter.CANCELLED)
                    : null;
        };
        return Optional.ofNullable(transition);
    }
}
