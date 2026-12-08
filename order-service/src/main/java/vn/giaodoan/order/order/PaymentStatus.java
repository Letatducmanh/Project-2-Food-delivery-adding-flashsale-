package vn.giaodoan.order.order;

/** Trạng thái tiền ({@code ck_orders_pay_status}); đơn COD giữ {@code UNPAID} suốt 008 (FR-047). */
public enum PaymentStatus {
    UNPAID,
    PAID,
    REFUNDED
}
