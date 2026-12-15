package vn.giaodoan.payment.gateway;

import java.time.Instant;

/**
 * Dữ liệu dựng liên kết thanh toán.
 *
 * @param txnRef mã tham chiếu gửi cổng ({@code vnp_TxnRef})
 * @param amount số tiền, đồng (nhân 100 khi gửi cổng)
 * @param orderCode mã đơn hiển thị, đưa vào {@code vnp_OrderInfo}
 * @param clientIp IP khách ({@code vnp_IpAddr})
 * @param createdAt lúc tạo giao dịch, đã cắt về giây ({@code vnp_CreateDate})
 * @param expiresAt hạn liên kết = {@code payments.payment_deadline} ({@code vnp_ExpireDate})
 */
public record PaymentUrlRequest(String txnRef, long amount, String orderCode, String clientIp, Instant createdAt,
        Instant expiresAt) {
}
