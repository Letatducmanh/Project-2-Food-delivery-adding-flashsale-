package vn.giaodoan.payment.gateway;

import java.time.Instant;

/**
 * Lệnh hoàn tiền toàn bộ gửi cổng thanh toán.
 *
 * @param requestId {@code vnp_RequestId} lưu ở {@code refunds.vnp_request_id}, dùng lại ở mọi lần thử (D145 U5)
 * @param txnRef {@code vnp_TxnRef} của giao dịch thanh toán thành công
 * @param amount số tiền hoàn, đồng (nhân 100 khi gửi cổng: D145 U1)
 * @param transactionNo {@code vnp_TransactionNo} của giao dịch thanh toán thành công
 * @param transactionDate lúc tạo giao dịch thanh toán gốc ({@code vnp_TransactionDate}, cột {@code created_at})
 * @param orderCode mã đơn hiển thị, đưa vào {@code vnp_OrderInfo}
 */
public record RefundCommand(String requestId, String txnRef, long amount, String transactionNo, Instant transactionDate,
        String orderCode) {
}
