package vn.giaodoan.payment.payment;

import java.time.Instant;

/**
 * Kết quả thanh toán của một giao dịch, đầu vào của {@link PaymentResultService#apply} (điểm nối (b), research.md D151).
 * Đường IPN dựng từ tham số đã kiểm chữ ký; sau này đối soát dựng từ {@code PaymentGateway.queryTransaction}.
 *
 * @param txnRef mã tham chiếu giao dịch ({@code payment_transactions.txn_ref})
 * @param success {@code vnp_ResponseCode = 00} và {@code vnp_TransactionStatus = 00}
 * @param vnpTransactionNo mã giao dịch phía VNPay, có thể {@code null}
 * @param bankCode ngân hàng, có thể {@code null}
 * @param payDate thời điểm khách trả: {@code vnp_PayDate} đã đổi sang {@link Instant}, hoặc giờ nhận nếu thiếu hay sai dạng
 * @param receivedAt giờ payment-service nhận kết quả
 */
public record PaymentResult(String txnRef, boolean success, String vnpTransactionNo, String bankCode,
        String vnpResponseCode, String vnpTransactionStatus, Instant payDate, Instant receivedAt) {
}
