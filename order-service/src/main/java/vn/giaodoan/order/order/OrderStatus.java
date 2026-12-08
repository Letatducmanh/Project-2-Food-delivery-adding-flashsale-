package vn.giaodoan.order.order;

/** Trạng thái đơn ({@code ck_orders_status}); 008 không dùng {@code PENDING_PAYMENT} (VNPay thuộc 010). */
public enum OrderStatus {
    PENDING_PAYMENT,
    PENDING_CONFIRMATION,
    CONFIRMED,
    PREPARING,
    DELIVERING,
    COMPLETED,
    CANCELLED
}
