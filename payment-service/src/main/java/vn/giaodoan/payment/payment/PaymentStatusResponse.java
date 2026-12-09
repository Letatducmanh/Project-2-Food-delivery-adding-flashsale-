package vn.giaodoan.payment.payment;

import java.time.Instant;

/**
 * Trạng thái thanh toán của một đơn (contracts/payment-api.md mục 3). Không có {@code txnRef}, chữ ký, ngân hàng hay mã
 * VNPay. {@code null} được ghi ra JSON (ví dụ {@code refundedAt}, {@code refund}) đúng như hợp đồng.
 */
public record PaymentStatusResponse(long orderId, String orderCode, String method, long amount, String paymentStatus,
        Instant paymentDeadline, Instant paidAt, Instant refundedAt, LatestTransaction latestTransaction,
        RefundSummary refund) implements PaymentView {

    /** Giao dịch tạo gần nhất. */
    public record LatestTransaction(String status, Instant createdAt, Instant expiresAt, Instant completedAt) {
    }

    /** Lệnh hoàn gần nhất; {@code FAILED} nghĩa là "tiền đã nhận, chưa hoàn". */
    public record RefundSummary(String status, String reason) {
    }
}
