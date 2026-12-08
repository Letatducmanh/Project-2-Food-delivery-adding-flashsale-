package vn.giaodoan.order.order;

/**
 * Lý do hủy ({@code ck_orders_cancel_reason}). 008 chỉ ghi {@code CUSTOMER_CANCELLED} và {@code RESTAURANT_REJECTED};
 * ba giá trị còn lại thuộc 010, 011.
 */
public enum CancelReason {
    CUSTOMER_CANCELLED,
    RESTAURANT_REJECTED,
    PAYMENT_FAILED,
    PAYMENT_TIMEOUT,
    CONFIRMATION_TIMEOUT
}
