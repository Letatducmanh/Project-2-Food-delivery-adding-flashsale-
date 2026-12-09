package vn.giaodoan.payment.payment;

/** Hình thức thanh toán, khớp {@code ck_payments_method} của {@code payments}. Tính năng 010 chỉ ghi {@link #COD}. */
public enum PaymentMethod {
    COD,
    VNPAY
}
