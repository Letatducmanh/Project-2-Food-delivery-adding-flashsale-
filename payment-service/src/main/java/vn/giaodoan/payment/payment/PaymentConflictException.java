package vn.giaodoan.payment.payment;

/**
 * Bản ghi thanh toán bị đổi đồng thời nhiều lần liền, chưa áp được quy tắc. Là lỗi tạm thời: bộ xử lý lỗi của bên nhận thử
 * lại thông điệp (research.md D138, D139).
 */
public class PaymentConflictException extends RuntimeException {

    public PaymentConflictException(String message) {
        super(message);
    }
}
