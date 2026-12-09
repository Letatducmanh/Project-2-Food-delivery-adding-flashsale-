package vn.giaodoan.payment.gateway;

import java.time.Instant;

/**
 * Thông tin truy vấn một giao dịch thanh toán.
 *
 * @param txnRef {@code vnp_TxnRef}
 * @param transactionNo {@code vnp_TransactionNo} nếu đã biết (có thể {@code null})
 * @param transactionDate lúc tạo giao dịch ({@code vnp_TransactionDate}, cột {@code created_at})
 * @param orderCode mã đơn hiển thị, đưa vào {@code vnp_OrderInfo}
 */
public record TransactionLookup(String txnRef, String transactionNo, Instant transactionDate, String orderCode) {
}
