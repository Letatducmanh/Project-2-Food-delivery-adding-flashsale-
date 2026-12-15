package vn.giaodoan.payment.ipn;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.giaodoan.payment.config.PaymentProperties;
import vn.giaodoan.payment.gateway.PaymentGatewayException;
import vn.giaodoan.payment.gateway.PaymentUrlBuilder;
import vn.giaodoan.payment.gateway.VnpaySigner;
import vn.giaodoan.payment.payment.ApplyOutcome;
import vn.giaodoan.payment.payment.PaymentResult;
import vn.giaodoan.payment.payment.PaymentResultService;
import vn.giaodoan.payment.payment.PaymentTransactionStore;

/**
 * Xử lý IPN của VNPay (research.md D150; FR-130–FR-138; SC-002). Mỗi lần gọi ghi đúng MỘT dòng {@code vnpay_ipn_logs}. Thứ tự:
 *
 * <ol>
 *   <li>khóa ký chưa đặt, thiếu {@code vnp_SecureHash}, chữ ký sai hoặc thiếu một trong {@code vnp_TxnRef},
 *       {@code vnp_Amount}, {@code vnp_ResponseCode}, {@code vnp_TransactionStatus} → {@code 97} (dòng nhật ký ghi riêng);</li>
 *   <li>không có {@code txn_ref} → {@code 01};</li>
 *   <li>{@code vnp_Amount} không phải số nguyên không âm hoặc {@code vnp_Amount ÷ 100} khác số tiền giao dịch (so bằng số
 *       nguyên) → {@code 04};</li>
 *   <li>{@link PaymentResultService#apply}: {@code DUPLICATE} hoặc {@code SECOND_SUCCESS} → {@code 02};</li>
 *   <li>{@code APPLIED} → {@code 00}.</li>
 * </ol>
 *
 * Các bước 2–5 và dòng nhật ký chạy trong MỘT giao dịch ({@link TransactionTemplate}); lỗi bất kỳ thì giao dịch rollback
 * (kể cả outbox), trả {@code 99} và ghi nhật ký {@code ERROR} bằng giao dịch riêng. Đường IPN KHÔNG có câu cập nhật nào của
 * riêng nó: chỉ gọi {@link PaymentResultService#apply} (FR-138). <b>Điều kiện thành công là AND</b> của
 * {@code vnp_ResponseCode = 00} và {@code vnp_TransactionStatus = 00}; mọi tổ hợp khác là thất bại.
 */
@Service
public class VnpayIpnService {

    private static final Logger log = LoggerFactory.getLogger(VnpayIpnService.class);

    private static final List<String> REQUIRED = List.of("vnp_TxnRef", "vnp_Amount", "vnp_ResponseCode",
            "vnp_TransactionStatus");
    private static final Pattern NON_NEGATIVE_INTEGER = Pattern.compile("[0-9]{1,18}");
    private static final String SUCCESS_CODE = "00";

    private final PaymentTransactionStore transactions;
    private final PaymentResultService results;
    private final IpnLogStore logs;
    private final PaymentProperties properties;
    private final TransactionTemplate transaction;
    private final Clock clock;

    public VnpayIpnService(PaymentTransactionStore transactions, PaymentResultService results, IpnLogStore logs,
            PaymentProperties properties, PlatformTransactionManager transactionManager, Clock clock) {
        this.transactions = transactions;
        this.results = results;
        this.logs = logs;
        this.properties = properties;
        this.transaction = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    public IpnResponse process(Map<String, String> requestParams) {
        Instant receivedAt = clock.instant();
        Map<String, String> params = vnpParameters(requestParams);
        boolean signatureChecked = false;
        try {
            if (!hasValidSignature(params)) {
                logs.insert(params, false, "INVALID_SIGNATURE", "97", receivedAt);
                return IpnResponse.INVALID_SIGNATURE;
            }
            signatureChecked = true;
            return transaction.execute(status -> processVerified(params, receivedAt));
        } catch (RuntimeException e) {
            // Không ghi thông báo của ngoại lệ hay tham số: có thể chứa dữ liệu của giao dịch; chỉ tên lớp
            log.error("Lỗi khi xử lý IPN ({}, nguyên nhân gốc {}): trả 99, VNPay sẽ gọi lại", e.getClass().getSimpleName(),
                    rootCause(e).getClass().getSimpleName());
            recordError(params, signatureChecked, receivedAt);
            return IpnResponse.UNKNOWN_ERROR;
        }
    }

    private IpnResponse processVerified(Map<String, String> params, Instant receivedAt) {
        Optional<PaymentTransactionStore.Row> found = transactions.findByTxnRef(params.get("vnp_TxnRef"));
        if (found.isEmpty()) {
            logs.insert(params, true, "NOT_FOUND", "01", receivedAt);
            return IpnResponse.ORDER_NOT_FOUND;
        }
        if (!amountMatches(params.get("vnp_Amount"), found.get().amount())) {
            logs.insert(params, true, "INVALID_AMOUNT", "04", receivedAt);
            return IpnResponse.INVALID_AMOUNT;
        }
        String responseCode = params.get("vnp_ResponseCode");
        String transactionStatus = params.get("vnp_TransactionStatus");
        boolean success = SUCCESS_CODE.equals(responseCode) && SUCCESS_CODE.equals(transactionStatus);
        PaymentResult result = new PaymentResult(found.get().txnRef(), success, params.get("vnp_TransactionNo"),
                params.get("vnp_BankCode"), responseCode, transactionStatus, payDate(params, receivedAt), receivedAt);
        ApplyOutcome outcome = results.apply(result);
        if (outcome == ApplyOutcome.APPLIED) {
            logs.insert(params, true, "PROCESSED", "00", receivedAt);
            return IpnResponse.CONFIRM_SUCCESS;
        }
        logs.insert(params, true, "DUPLICATE", "02", receivedAt);
        return IpnResponse.ALREADY_CONFIRMED;
    }

    private void recordError(Map<String, String> params, boolean signatureChecked, Instant receivedAt) {
        try {
            logs.insertIndependently(params, signatureChecked, "ERROR", "99", receivedAt);
        } catch (RuntimeException e) {
            log.error("Không ghi được dòng nhật ký IPN lỗi ({})", e.getClass().getSimpleName());
        }
    }

    /** Chỉ tham số {@code vnp_} tham gia chữ ký (như tài liệu VNPay); tham số khác bị bỏ. */
    private static Map<String, String> vnpParameters(Map<String, String> requestParams) {
        Map<String, String> params = new LinkedHashMap<>();
        requestParams.forEach((name, value) -> {
            if (name != null && name.startsWith("vnp_") && value != null) {
                params.put(name, value);
            }
        });
        return params;
    }

    private boolean hasValidSignature(Map<String, String> params) {
        if (!properties.hasHashSecret()) {
            return false;
        }
        for (String required : REQUIRED) {
            String value = params.get(required);
            if (value == null || value.isBlank()) {
                return false;
            }
        }
        return VnpaySigner.verify(params, properties.vnpay().hashSecret());
    }

    /** {@code vnp_Amount} là số nguyên không âm, chia hết cho 100 và {@code ÷ 100} bằng số tiền giao dịch (không dùng số thực). */
    private static boolean amountMatches(String vnpAmount, long amount) {
        if (vnpAmount == null || !NON_NEGATIVE_INTEGER.matcher(vnpAmount).matches()) {
            return false;
        }
        long value = Long.parseLong(vnpAmount);
        return value % 100 == 0 && value / 100 == amount;
    }

    /** {@code vnp_PayDate} (GMT+7) đổi sang {@link Instant}; thiếu hoặc sai định dạng thì dùng giờ nhận. */
    private static Instant payDate(Map<String, String> params, Instant receivedAt) {
        try {
            Instant parsed = PaymentUrlBuilder.parseVnpDate(params.get("vnp_PayDate"));
            return parsed != null ? parsed : receivedAt;
        } catch (PaymentGatewayException e) {
            return receivedAt;
        }
    }

    private static Throwable rootCause(Throwable error) {
        Throwable current = error;
        for (int depth = 0; depth < 20 && current.getCause() != null && current.getCause() != current; depth++) {
            current = current.getCause();
        }
        return current;
    }
}
