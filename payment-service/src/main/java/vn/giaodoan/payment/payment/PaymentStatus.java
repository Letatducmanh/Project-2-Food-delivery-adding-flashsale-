package vn.giaodoan.payment.payment;

/**
 * Trạng thái thanh toán, khớp {@code ck_payments_status} của {@code payments}. Tính năng 010 dùng {@link #PENDING},
 * {@link #PAID}, {@link #CANCELLED}; {@link #FAILED} và {@link #REFUNDED} để cho VNPay (spec 011).
 */
public enum PaymentStatus {
    PENDING,
    PAID,
    FAILED,
    CANCELLED,
    REFUNDED
}
