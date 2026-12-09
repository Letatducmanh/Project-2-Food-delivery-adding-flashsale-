package vn.giaodoan.payment.payment;

/**
 * Lý do hủy trong {@code OrderCancelled.cancelReason} (contracts/order-events.md; order-service {@code CancelReason}). Đơn
 * VNPAY bị hủy mà thiếu hoặc lạ lý do thì thông điệp hỏng (research.md D152).
 */
public enum OrderCancelReason {
    CUSTOMER_CANCELLED,
    RESTAURANT_REJECTED,
    CONFIRMATION_TIMEOUT,
    PAYMENT_TIMEOUT,
    PAYMENT_FAILED
}
