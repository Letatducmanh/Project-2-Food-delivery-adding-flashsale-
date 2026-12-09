package vn.giaodoan.payment.payment;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.giaodoan.payment.config.PaymentProperties;
import vn.giaodoan.payment.gateway.PaymentGateway;
import vn.giaodoan.payment.gateway.PaymentUrl;
import vn.giaodoan.payment.gateway.PaymentUrlRequest;
import vn.giaodoan.payment.web.ApiException;
import vn.giaodoan.payment.web.ErrorCode;

/**
 * Cấp liên kết thanh toán (research.md D149; contracts/payment-api.md mục 2; FR-120–FR-125, FR-303). Thứ tự kiểm: chưa có
 * bản ghi → {@code PREPARING} (không ghi gì); khách khác → 404; COD → 409; không còn {@code PENDING} → 409; quá hạn → 409
 * (liên kết hết hạn đúng {@code payment_deadline}, KHÔNG cộng ân hạn {@code G}); thiếu khóa → 503; rồi chèn giao dịch mới và
 * dựng liên kết đã ký qua Adapter. Không đổi {@code payments}.
 */
@Service
public class PaymentLinkService {

    private final PaymentRepository payments;
    private final PaymentTransactionStore transactions;
    private final PaymentGateway gateway;
    private final PaymentProperties properties;
    private final Clock clock;

    public PaymentLinkService(PaymentRepository payments, PaymentTransactionStore transactions, PaymentGateway gateway,
            PaymentProperties properties, Clock clock) {
        this.payments = payments;
        this.transactions = transactions;
        this.gateway = gateway;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional
    public PaymentLinkResponse createLink(long customerId, long orderId, String clientIp) {
        Optional<Payment> found = payments.findByOrderId(orderId);
        if (found.isEmpty()) {
            return PaymentLinkResponse.preparing(orderId, retryAfterSeconds());
        }
        Payment payment = found.get();
        if (payment.getCustomerId() != customerId) {
            throw new ApiException(HttpStatus.NOT_FOUND, ErrorCode.PAYMENT_NOT_FOUND, "Không tìm thấy thanh toán");
        }
        if (payment.getMethod() == PaymentMethod.COD) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.PAYMENT_NOT_ONLINE,
                    "Đơn này thanh toán khi nhận hàng, không có liên kết thanh toán trực tuyến");
        }
        if (payment.getStatus() != PaymentStatus.PENDING) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.PAYMENT_NOT_PENDING,
                    "Thanh toán không còn ở trạng thái chờ", Map.of("currentStatus", payment.getStatus().name()));
        }
        Instant now = clock.instant();
        Instant deadline = payment.getPaymentDeadline();
        if (deadline == null || !now.isBefore(deadline)) {
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("paymentDeadline", deadline == null ? null : deadline.toString());
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.PAYMENT_EXPIRED, "Đã quá hạn thanh toán", details);
        }
        if (!properties.hasHashSecret()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, ErrorCode.PAYMENT_NOT_CONFIGURED,
                    "Cổng thanh toán chưa được cấu hình");
        }
        // created_at cắt về giây: vnp_TransactionDate của hoàn tiền và truy vấn dựng lại đúng từ cột (D149)
        Instant createdAt = now.truncatedTo(ChronoUnit.SECONDS);
        String txnRef = transactions.insertPending(payment.getId(), payment.getOrderCode(), payment.getAmount(),
                clientIp, createdAt, deadline);
        PaymentUrl url = gateway.createPaymentUrl(new PaymentUrlRequest(txnRef, payment.getAmount(),
                payment.getOrderCode(), clientIp, createdAt, deadline));
        return PaymentLinkResponse.issued(orderId, payment.getAmount(), url.url(), deadline);
    }

    private int retryAfterSeconds() {
        return (int) properties.link().retryAfter().toSeconds();
    }
}
