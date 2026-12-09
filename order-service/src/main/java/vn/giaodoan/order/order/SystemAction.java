package vn.giaodoan.order.order;

/**
 * Bốn thao tác của hệ thống lên đơn (tính năng 011, research.md D156): không có đường HTTP, tác nhân luôn là
 * {@link ActorType#SYSTEM}. Tách khỏi {@link OrderAction} (thao tác HTTP của khách và quán) để hai loại không lẫn nhau.
 */
public enum SystemAction {
    /** Nhận {@code PaymentCompleted}: {@code PENDING_PAYMENT} sang {@code PENDING_CONFIRMATION}, đã trả. */
    PAYMENT_COMPLETED,
    /** Nhận {@code PaymentFailed}: hủy đơn {@code PENDING_PAYMENT}. */
    PAYMENT_FAILED,
    /** Quá hạn thanh toán (kể cả ân hạn): hủy đơn {@code PENDING_PAYMENT}. */
    PAYMENT_TIMEOUT,
    /** Quán không xác nhận kịp: hủy đơn {@code PENDING_CONFIRMATION}. */
    CONFIRMATION_TIMEOUT;

    public ActorType actor() {
        return ActorType.SYSTEM;
    }
}
