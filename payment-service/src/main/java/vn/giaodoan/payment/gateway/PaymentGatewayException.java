package vn.giaodoan.payment.gateway;

/**
 * Lỗi hạ tầng khi nói chuyện với cổng thanh toán (hết thời gian, mạng, phản hồi sai chữ ký). Thông báo chỉ chứa mã hoặc
 * tên lớp lỗi, <b>không bao giờ</b> địa chỉ, khóa hay thông điệp thô của thư viện (research.md D146).
 */
public class PaymentGatewayException extends RuntimeException {

    public PaymentGatewayException(String message) {
        super(message);
    }

    public PaymentGatewayException(String message, Throwable cause) {
        super(message, cause);
    }
}
