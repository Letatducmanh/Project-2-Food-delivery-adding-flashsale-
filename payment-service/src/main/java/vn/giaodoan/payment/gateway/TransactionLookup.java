package vn.giaodoan.payment.gateway;

import java.time.Instant;

/**
 * Thông tin truy vấn một giao dịch thanh toán.
 *
 * @param txnRef {@code vnp_TxnRef}
 * @param transactionNo {@code vnp_TransactionNo} nếu đã biết (có thể {@code null})
 * @param transactionDate lúc tạo giao dịch ({@code vnp_TransactionDate}, cột {@code created_at})
 * @param orderCode mã đơn hiển thị, đưa vào {@code vnp_OrderInfo}
 * @param amount số tiền của giao dịch theo bản ghi (đồng); chỉ để cổng giả lập trả đúng số tiền ở chế độ {@code success},
 *        VNPay thật không dùng; {@code 0} nếu người gọi không biết
 */
public record TransactionLookup(String txnRef, String transactionNo, Instant transactionDate, String orderCode,
        long amount) {

    public TransactionLookup(String txnRef, String transactionNo, Instant transactionDate, String orderCode) {
        this(txnRef, transactionNo, transactionDate, orderCode, 0);
    }
}
