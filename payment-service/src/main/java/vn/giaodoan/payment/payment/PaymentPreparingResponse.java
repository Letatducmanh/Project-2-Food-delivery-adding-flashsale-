package vn.giaodoan.payment.payment;

/**
 * Chưa có bản ghi thanh toán ({@code OrderCreated} chưa tới): {@code paymentStatus = PREPARING} kèm gợi ý chờ. Giống hệt cho
 * mọi mã đơn chưa có bản ghi (FR-123): không lộ sự tồn tại của đơn.
 */
public record PaymentPreparingResponse(long orderId, String paymentStatus, int retryAfterSeconds) implements PaymentView {

    public static final String PREPARING = "PREPARING";

    public static PaymentPreparingResponse of(long orderId, int retryAfterSeconds) {
        return new PaymentPreparingResponse(orderId, PREPARING, retryAfterSeconds);
    }
}
