package vn.giaodoan.payment.payment;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.giaodoan.payment.config.PaymentProperties;
import vn.giaodoan.payment.payment.PaymentStatusResponse.LatestTransaction;
import vn.giaodoan.payment.payment.PaymentStatusResponse.RefundSummary;
import vn.giaodoan.payment.web.ApiException;
import vn.giaodoan.payment.web.ErrorCode;

/**
 * Hỏi trạng thái thanh toán (research.md D149; contracts/payment-api.md mục 3; FR-125, FR-136). Chỉ đọc; chỉ phụ thuộc vào
 * người gọi và mã đơn, không bao giờ vào tham số nào của trình duyệt. Chưa có bản ghi → {@code PREPARING}; bản ghi của khách
 * khác → 404. Không trả {@code txn_ref}, chữ ký, ngân hàng hay mã VNPay.
 */
@Service
public class PaymentQueryService {

    private final PaymentRepository payments;
    private final JdbcTemplate jdbc;
    private final PaymentProperties properties;
    private final Clock clock;

    public PaymentQueryService(PaymentRepository payments, JdbcTemplate jdbc, PaymentProperties properties,
            Clock clock) {
        this.payments = payments;
        this.jdbc = jdbc;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PaymentView get(long customerId, long orderId) {
        Optional<Payment> found = payments.findByOrderId(orderId);
        if (found.isEmpty()) {
            return PaymentPreparingResponse.of(orderId, (int) properties.link().retryAfter().toSeconds());
        }
        Payment payment = found.get();
        if (payment.getCustomerId() != customerId) {
            throw new ApiException(HttpStatus.NOT_FOUND, ErrorCode.PAYMENT_NOT_FOUND, "Không tìm thấy thanh toán");
        }
        return new PaymentStatusResponse(payment.getOrderId(), payment.getOrderCode(), payment.getMethod().name(),
                payment.getAmount(), payment.getStatus().name(), payment.getPaymentDeadline(),
                remainingSeconds(payment), payment.getPaidAt(), payment.getRefundedAt(),
                latestTransaction(payment.getId()), latestRefund(payment.getId()));
    }

    /**
     * Số giây còn lại đến hạn thanh toán theo giờ máy chủ (FR-572, D166): chỉ khi VNPAY, {@code PENDING} và có hạn; cắt phần
     * lẻ, không âm. Còn lại → {@code null}.
     */
    private Long remainingSeconds(Payment payment) {
        if (payment.getMethod() != PaymentMethod.VNPAY || payment.getStatus() != PaymentStatus.PENDING
                || payment.getPaymentDeadline() == null) {
            return null;
        }
        return Math.max(0, Duration.between(clock.instant(), payment.getPaymentDeadline()).getSeconds());
    }

    private LatestTransaction latestTransaction(long paymentId) {
        List<LatestTransaction> rows = jdbc.query("""
                SELECT status, created_at, expires_at, completed_at FROM payment_transactions
                WHERE payment_id = ? ORDER BY created_at DESC, id DESC LIMIT 1""",
                (rs, n) -> new LatestTransaction(rs.getString("status"), instant(rs.getTimestamp("created_at")),
                        instant(rs.getTimestamp("expires_at")), instant(rs.getTimestamp("completed_at"))),
                paymentId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private RefundSummary latestRefund(long paymentId) {
        List<RefundSummary> rows = jdbc.query("""
                SELECT status, reason FROM refunds WHERE payment_id = ? ORDER BY requested_at DESC, id DESC LIMIT 1""",
                (rs, n) -> new RefundSummary(rs.getString("status"), rs.getString("reason")), paymentId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private static Instant instant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }
}
