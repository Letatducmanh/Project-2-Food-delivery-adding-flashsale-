package vn.giaodoan.payment.gateway;

/**
 * Kết quả một lần gọi API hoàn tiền có phản hồi hợp lệ.
 *
 * @param success {@code vnp_ResponseCode = 00}; mọi mã khác là một lần thất bại (D145 U3)
 * @param responseCode {@code vnp_ResponseCode} nhận được
 * @param transactionNo mã giao dịch hoàn phía cổng, nếu có
 * @param detail ghi chú ngắn cho {@code refunds.last_error} khi chưa thành công (mã hoặc trạng thái, không thông điệp thô)
 */
public record RefundOutcome(boolean success, String responseCode, String transactionNo, String detail) {
}
