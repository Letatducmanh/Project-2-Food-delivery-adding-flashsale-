package vn.giaodoan.payment.mock;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import vn.giaodoan.payment.config.PaymentProperties;
import vn.giaodoan.payment.gateway.MockPaymentGateway;
import vn.giaodoan.payment.gateway.PaymentUrlBuilder;
import vn.giaodoan.payment.gateway.VnpaySigner;
import vn.giaodoan.payment.ipn.VnpayIpnService;
import vn.giaodoan.payment.payment.Payment;
import vn.giaodoan.payment.payment.PaymentMethod;
import vn.giaodoan.payment.payment.PaymentRepository;
import vn.giaodoan.payment.payment.PaymentTransactionStore;
import vn.giaodoan.payment.web.ApiException;
import vn.giaodoan.payment.web.ErrorCode;

/**
 * Giả lập trang thanh toán của VNPay cho chế độ Mock (tính năng 012, FR-572; research.md D161, D164): khách "bấm Thanh toán
 * thành công/thất bại" trên trang Mock của giao diện thì dịch vụ này <b>dựng một IPN ký đúng</b> cho giao dịch
 * {@code PENDING} mới nhất của đơn rồi gọi thẳng {@link VnpayIpnService#process} trong cùng tiến trình (không vòng ra HTTP).
 * Nhờ vậy mọi hệ quả (một dòng {@code vnpay_ipn_logs}, {@code payments} đổi trạng thái, outbox, thanh toán đến muộn) đúng
 * như IPN thật.
 *
 * <p><b>Không có câu cập nhật nào của riêng lớp này</b> và <b>không</b> {@code @Transactional}: {@link VnpayIpnService} tự
 * giữ giao dịch của nó (FR-138 của 011). Chỉ tồn tại khi {@code app.payment.provider=mock} ({@link ConditionalOnMockPayment}).
 * Khóa ký chỉ đi từ {@link PaymentProperties}, không vào log hay thông báo lỗi; không ghi tham số IPN.
 */
@Service
@ConditionalOnMockPayment
public class MockPaymentService {

    private static final String IPN_OK = "00";
    private static final String IPN_ALREADY = "02";

    private final PaymentRepository payments;
    private final PaymentTransactionStore transactions;
    private final VnpayIpnService ipn;
    private final PaymentProperties properties;
    private final Clock clock;

    public MockPaymentService(PaymentRepository payments, PaymentTransactionStore transactions, VnpayIpnService ipn,
            PaymentProperties properties, Clock clock) {
        this.payments = payments;
        this.transactions = transactions;
        this.ipn = ipn;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Áp kết quả giả lập cho đơn {@code orderId} của khách {@code customerId}. Thứ tự kiểm (bảng lỗi của hợp đồng):
     * không có bản ghi hoặc của khách khác → 404; COD → 409; thiếu khóa ký → 503; không có giao dịch {@code PENDING} → 409;
     * giao dịch quá hạn → 409; rồi dựng IPN, ký và xử lý.
     */
    public MockResultResponse complete(long customerId, long orderId, MockResultRequest request) {
        Payment payment = payments.findByOrderId(orderId)
                .filter(found -> found.getCustomerId() == customerId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, ErrorCode.PAYMENT_NOT_FOUND,
                        "Không tìm thấy thanh toán"));
        if (payment.getMethod() == PaymentMethod.COD) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.PAYMENT_NOT_ONLINE,
                    "Đơn này thanh toán khi nhận hàng, không có thanh toán trực tuyến");
        }
        if (!properties.hasHashSecret()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, ErrorCode.PAYMENT_NOT_CONFIGURED,
                    "Cổng thanh toán chưa được cấu hình");
        }
        Optional<PaymentTransactionStore.Pending> found = transactions.findLatestPending(payment.getId());
        if (found.isEmpty()) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.PAYMENT_NOT_PENDING,
                    "Thanh toán không còn ở trạng thái chờ", Map.of("currentStatus", payment.getStatus().name()));
        }
        PaymentTransactionStore.Pending pending = found.get();
        Instant now = clock.instant();
        if (!now.isBefore(pending.expiresAt())) {
            Map<String, Object> details = new LinkedHashMap<>();
            Instant deadline = payment.getPaymentDeadline();
            details.put("paymentDeadline", deadline == null ? null : deadline.toString());
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.PAYMENT_EXPIRED, "Đã quá hạn thanh toán", details);
        }

        Map<String, String> params = ipnParameters(payment, pending, request.isSuccess(), now);
        params.put(VnpaySigner.SECURE_HASH, VnpaySigner.sign(params, properties.vnpay().hashSecret()));
        String rspCode = ipn.process(params).rspCode();
        if (!IPN_OK.equals(rspCode) && !IPN_ALREADY.equals(rspCode)) {
            // Không ghi tham số IPN hay khóa; mã trả về đủ để biết nguyên nhân (xem vnpay_ipn_logs)
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR,
                    "Đã xảy ra lỗi, vui lòng thử lại sau");
        }
        return new MockResultResponse(orderId, request.outcome(), rspCode);
    }

    /** Tham số IPN như VNPay gửi (chưa ký); số tiền gửi là {@code amount × 100}, tính bằng số nguyên (chặn tràn). */
    private static Map<String, String> ipnParameters(Payment payment, PaymentTransactionStore.Pending pending,
            boolean success, Instant now) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("vnp_Amount", Long.toString(Math.multiplyExact(pending.amount(), 100L)));
        params.put("vnp_BankCode", "NCB");
        params.put("vnp_CardType", "ATM");
        params.put("vnp_OrderInfo", "Thanh toan don hang " + payment.getOrderCode());
        params.put("vnp_PayDate", PaymentUrlBuilder.vnpDate(now));
        params.put("vnp_ResponseCode", success ? "00" : "24");
        params.put("vnp_TmnCode", MockPaymentGateway.MOCK_TMN_CODE);
        params.put("vnp_TransactionNo", "MOCK" + pending.id());
        params.put("vnp_TransactionStatus", success ? "00" : "02");
        params.put("vnp_TxnRef", pending.txnRef());
        return params;
    }
}
