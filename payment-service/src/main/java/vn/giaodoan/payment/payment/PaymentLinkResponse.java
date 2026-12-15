package vn.giaodoan.payment.payment;

import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Kết quả lấy liên kết thanh toán (contracts/payment-api.md mục 2): {@code 201} khi cấp liên kết (có {@code amount},
 * {@code paymentUrl}, {@code expiresAt}), {@code 200} khi {@code PREPARING} (có {@code retryAfterSeconds}). KHÔNG có
 * {@code txnRef} (mã nằm trong {@code paymentUrl} vì VNPay cần, nhưng không có trường riêng). {@link #toString()} không in
 * liên kết: nó chứa mã đối tác và chữ ký, không bao giờ ghi vào log.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PaymentLinkResponse(long orderId, String paymentStatus, Long amount, String paymentUrl, Instant expiresAt,
        Integer retryAfterSeconds) implements PaymentView {

    public static PaymentLinkResponse preparing(long orderId, int retryAfterSeconds) {
        return new PaymentLinkResponse(orderId, PaymentPreparingResponse.PREPARING, null, null, null, retryAfterSeconds);
    }

    public static PaymentLinkResponse issued(long orderId, long amount, String paymentUrl, Instant expiresAt) {
        return new PaymentLinkResponse(orderId, PaymentStatus.PENDING.name(), amount, paymentUrl, expiresAt, null);
    }

    /** {@code true} khi đã tạo giao dịch và liên kết (HTTP 201); {@code false} khi {@code PREPARING} (HTTP 200). */
    public boolean created() {
        return paymentUrl != null;
    }

    @Override
    public String toString() {
        return "PaymentLinkResponse[orderId=" + orderId + ", paymentStatus=" + paymentStatus + ", amount=" + amount
                + ", paymentUrl=" + (paymentUrl == null ? "null" : "***") + ", expiresAt=" + expiresAt
                + ", retryAfterSeconds=" + retryAfterSeconds + "]";
    }
}
