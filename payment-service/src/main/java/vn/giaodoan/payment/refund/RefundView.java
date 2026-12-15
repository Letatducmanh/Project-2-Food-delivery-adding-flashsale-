package vn.giaodoan.payment.refund;

import java.time.Instant;

/**
 * Một lệnh hoàn trong đường quản trị (củng cố sau 011, việc 3). Chỉ các trường dưới đây; KHÔNG có {@code vnp_request_id},
 * khóa, chữ ký hay liên kết thanh toán.
 */
public record RefundView(long refundId, long paymentId, long orderId, String orderCode, long customerId, long amount,
        String reason, String status, int retryCount, String lastError, String vnpResponseCode, Instant requestedAt,
        Instant completedAt) {
}
