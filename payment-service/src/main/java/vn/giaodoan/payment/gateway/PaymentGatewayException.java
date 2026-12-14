package vn.giaodoan.payment.gateway;

/**
 * Lỗi hạ tầng khi nói chuyện với cổng thanh toán (hết thời gian, mạng, phản hồi sai chữ ký). Thông báo chỉ chứa mã hoặc
 * tên lớp lỗi, <b>không bao giờ</b> địa chỉ, khóa hay thông điệp thô của thư viện (research.md D146).
 *
 * <p>{@link #responseCode()} chỉ có khi cổng trả một mã lỗi mà không ký phản hồi; {@code null} trong mọi trường hợp khác.
 */
public class PaymentGatewayException extends RuntimeException {

    private final String responseCode;

    public PaymentGatewayException(String message) {
        super(message);
        this.responseCode = null;
    }

    public PaymentGatewayException(String message, Throwable cause) {
        super(message, cause);
        this.responseCode = null;
    }

    private PaymentGatewayException(String message, String responseCode) {
        super(message);
        this.responseCode = responseCode;
    }

    /** Cổng trả lỗi mang {@code vnp_ResponseCode}. Người gọi bảo đảm {@code responseCode} là mã, không phải văn bản thô. */
    public static PaymentGatewayException withResponseCode(String responseCode) {
        return new PaymentGatewayException("Cổng thanh toán trả lỗi, vnp_ResponseCode=" + responseCode, responseCode);
    }

    public String responseCode() {
        return responseCode;
    }
}
