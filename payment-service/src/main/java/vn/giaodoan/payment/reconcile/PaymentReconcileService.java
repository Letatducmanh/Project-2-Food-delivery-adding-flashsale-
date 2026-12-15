package vn.giaodoan.payment.reconcile;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import vn.giaodoan.payment.config.ReconcileProperties;
import vn.giaodoan.payment.gateway.PaymentGateway;
import vn.giaodoan.payment.gateway.PaymentGatewayException;
import vn.giaodoan.payment.gateway.TransactionLookup;
import vn.giaodoan.payment.gateway.TransactionStatusResult;
import vn.giaodoan.payment.payment.ApplyOutcome;
import vn.giaodoan.payment.payment.PaymentResult;
import vn.giaodoan.payment.payment.PaymentResultService;
import vn.giaodoan.payment.reconcile.ReconcileStore.Candidate;

/**
 * Đối soát giao dịch VNPay còn {@code PENDING} khi IPN thất lạc (củng cố sau 011, việc 2; dùng điểm nối (a) và (b) của 011).
 *
 * <p>Mỗi giao dịch đi ba bước, KHÔNG bước nào giữ khóa dòng hay giao dịch database trong lúc gọi mạng:
 * <ol>
 *   <li>{@link ReconcileStore#claim}: chọn và ghi "đã hỏi một lần" trong một câu tự commit;</li>
 *   <li>{@link PaymentGateway#queryTransaction}: gọi cổng, ngoài giao dịch (lớp này cố ý KHÔNG {@code @Transactional});</li>
 *   <li>{@link PaymentResultService#apply}: đúng đường xử lý của IPN, trong giao dịch riêng của nó, tự kiểm lại trạng thái
 *       dưới khóa dòng nên IPN đến sau hay job chạy hai lần đều không xử lý trùng (kết quả {@code DUPLICATE} hay
 *       {@code SECOND_SUCCESS}); đơn đã hủy mà tiền về thì {@code apply} tự tạo lệnh hoàn {@code LATE_PAYMENT}.</li>
 * </ol>
 *
 * <p><b>Quy tắc an toàn:</b> chỉ hai loại kết quả được áp dụng. <i>Thành công rõ</i>: trạng thái {@code PAID},
 * {@code vnp_ResponseCode} {@code 00}, {@code vnp_TransactionStatus} {@code 00} và số tiền khớp bản ghi. <i>Thất bại rõ</i>:
 * {@code vnp_ResponseCode} {@code 00} (truy vấn thành công) cùng {@code vnp_TransactionStatus} {@code 02} (giao dịch lỗi).
 * Mọi kết quả khác (lỗi mạng, mã 99, chưa hoàn tất, cổng không biết giao dịch, số tiền lệch, trạng thái lạ, chưa hỗ trợ) là
 * <i>chưa rõ</i>: giữ nguyên {@code PENDING} và ghi {@code WARN}. KHÔNG BAO GIỜ chuyển {@code FAILED} khi chưa rõ, vì
 * {@code querydr} của VNPay thật chưa được kiểm trên sandbox (T126).
 */
@Service
public class PaymentReconcileService {

    private static final Logger log = LoggerFactory.getLogger(PaymentReconcileService.class);

    private static final String OK = "00";
    /** {@code vnp_TransactionStatus} của một giao dịch đã kết thúc không thành công. */
    private static final String TRANSACTION_ERROR = "02";

    /** Kết quả một lượt: số giao dịch được chọn, đã áp dụng, đã xử lý trước đó, chưa rõ, và lỗi. */
    public record Summary(int selected, int applied, int duplicate, int unresolved, int errors) {
    }

    private final ReconcileStore store;
    private final PaymentGateway gateway;
    private final PaymentResultService results;
    private final ReconcileProperties properties;
    private final Clock clock;

    public PaymentReconcileService(ReconcileStore store, PaymentGateway gateway, PaymentResultService results,
            ReconcileProperties properties, Clock clock) {
        this.store = store;
        this.gateway = gateway;
        this.results = results;
        this.properties = properties;
        this.clock = clock;
    }

    /** Một lượt đối soát. Lỗi ở một giao dịch được ghi nhật ký và không làm hỏng các giao dịch khác của lô. */
    public Summary runOnce() {
        List<Candidate> batch = store.claim(clock.instant(), properties.grace(), properties.minGap(),
                properties.maxAttempts(), properties.batchSize());
        int applied = 0;
        int duplicate = 0;
        int unresolved = 0;
        int errors = 0;
        for (Candidate candidate : batch) {
            boolean resolved = false;
            try {
                ApplyOutcome outcome = reconcile(candidate);
                if (outcome == null) {
                    unresolved++;
                } else if (outcome == ApplyOutcome.APPLIED) {
                    applied++;
                    resolved = true;
                } else {
                    duplicate++;
                    resolved = true;
                }
            } catch (RuntimeException e) {
                errors++;
                log.warn("Đối soát giao dịch {} lỗi ({}{}): giữ nguyên PENDING", candidate.txnRef(),
                        e.getClass().getSimpleName(),
                        e instanceof PaymentGatewayException ? ": " + e.getMessage() : "");
            }
            if (!resolved && candidate.attempts() >= properties.maxAttempts()) {
                log.warn("Giao dịch {} đã được đối soát {} lần mà chưa có kết quả rõ: ngừng đối soát, giữ nguyên PENDING",
                        candidate.txnRef(), candidate.attempts());
            }
        }
        return new Summary(batch.size(), applied, duplicate, unresolved, errors);
    }

    /** {@code null} khi kết quả chưa rõ (không đổi gì). */
    private ApplyOutcome reconcile(Candidate candidate) {
        TransactionStatusResult status = gateway.queryTransaction(new TransactionLookup(candidate.txnRef(), null,
                candidate.createdAt(), candidate.orderCode(), candidate.amount()));
        PaymentResult result = classify(candidate, status, clock.instant());
        if (result == null) {
            return null;
        }
        ApplyOutcome outcome = results.apply(result);
        log.info("Đối soát giao dịch {} (lần {}): cổng báo {}, kết quả áp dụng {}", candidate.txnRef(),
                candidate.attempts(), result.success() ? "thành công" : "thất bại", outcome);
        return outcome;
    }

    private static PaymentResult classify(Candidate candidate, TransactionStatusResult status, Instant receivedAt) {
        if (status == null || status.status() == null) {
            warnUnresolved(candidate, "cổng không trả kết quả");
            return null;
        }
        switch (status.status()) {
            case PAID -> {
                if (!OK.equals(status.responseCode()) || !OK.equals(status.transactionStatus())) {
                    warnUnresolved(candidate, "báo đã trả nhưng mã không phải 00/00 (" + describe(status) + ")");
                    return null;
                }
                if (status.amount() == null || status.amount() != candidate.amount()) {
                    warnUnresolved(candidate, "báo đã trả nhưng số tiền " + status.amount() + " không khớp bản ghi "
                            + candidate.amount());
                    return null;
                }
                return new PaymentResult(candidate.txnRef(), true, status.transactionNo(), status.bankCode(),
                        status.responseCode(), status.transactionStatus(), status.payDate(), receivedAt);
            }
            case FAILED -> {
                if (!OK.equals(status.responseCode()) || !TRANSACTION_ERROR.equals(status.transactionStatus())) {
                    warnUnresolved(candidate, "báo thất bại nhưng mã chưa đủ rõ (" + describe(status) + ")");
                    return null;
                }
                // Mã lý do của PaymentFailed là vnp_TransactionStatus: vnp_ResponseCode của một truy vấn thành công luôn là 00
                return new PaymentResult(candidate.txnRef(), false, status.transactionNo(), status.bankCode(),
                        status.transactionStatus(), status.transactionStatus(), status.payDate(), receivedAt);
            }
            case PENDING -> warnUnresolved(candidate, "cổng báo giao dịch chưa hoàn tất (" + describe(status) + ")");
            case NOT_FOUND -> warnUnresolved(candidate, "cổng báo không có giao dịch này (" + describe(status) + ")");
            case UNKNOWN -> warnUnresolved(candidate, "kết quả không xác định (" + describe(status) + ")");
        }
        return null;
    }

    private static void warnUnresolved(Candidate candidate, String reason) {
        log.warn("Đối soát giao dịch {} (lần {}): chưa có kết quả rõ, {}; giữ nguyên PENDING", candidate.txnRef(),
                candidate.attempts(), reason);
    }

    private static String describe(TransactionStatusResult status) {
        return "status=" + status.status() + ", vnp_ResponseCode=" + status.responseCode() + ", vnp_TransactionStatus="
                + status.transactionStatus();
    }
}
