package vn.giaodoan.payment.gateway;

/**
 * Cổng thanh toán (Adapter, research.md D147): giao diện nhỏ để Mock và VNPay dùng chung luồng nghiệp vụ, ký và IPN.
 *
 * <p>Ba điểm nối của tính năng 011 (cố định tên để phần củng cố sau này gọi lại, không viết đường song song):
 * (a) {@link #queryTransaction} ở đây; (b) {@code PaymentResultService.apply}; (c) {@code RefundService.execute} và
 * {@code executeDue}.
 */
public interface PaymentGateway {

    /** Dựng và ký liên kết thanh toán. Thuần: không gọi mạng, không ghi dữ liệu. */
    PaymentUrl createPaymentUrl(PaymentUrlRequest request);

    /**
     * Gọi API hoàn tiền. Trả {@link RefundOutcome} cho mọi phản hồi hợp lệ (thành công hay mã lỗi của cổng); lỗi hạ tầng
     * (hết thời gian, mạng, phản hồi sai chữ ký) ném {@link PaymentGatewayException}.
     */
    RefundOutcome refund(RefundCommand command);

    /**
     * <b>Điểm nối (a).</b> Truy vấn trạng thái một giao dịch theo mã tham chiếu. 011 không có job hay đường HTTP nào gọi
     * hàm này (FR-113); từ phần củng cố sau 011 chỉ {@code PaymentReconcileService} gọi. Lỗi hạ tầng hoặc phản hồi sai chữ ký ném
     * {@link PaymentGatewayException}.
     */
    TransactionStatusResult queryTransaction(TransactionLookup lookup);
}
