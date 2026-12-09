package vn.giaodoan.payment.payment;

import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.giaodoan.payment.outbox.PaymentEventWriter;
import vn.giaodoan.payment.outbox.PaymentEventWriter.Subject;

/**
 * <b>Điểm nối (b).</b> Nơi DUY NHẤT cập nhật {@code payment_transactions} và {@code payments} theo kết quả thanh toán
 * (research.md D151; FR-133–FR-135, FR-137, FR-152, FR-219). Đường IPN chỉ kiểm chữ ký, tìm giao dịch, đối chiếu số tiền rồi
 * gọi {@link #apply}; đối soát sau này gọi lại chính phương thức này.
 *
 * <p>Mở bằng {@code SELECT ... FOR UPDATE} dòng {@code payments} nên mọi kết quả của cùng một thanh toán xếp hàng; sau khóa
 * mới kiểm trạng thái giao dịch. Mọi {@code UPDATE} đều có điều kiện theo trạng thái cũ (và {@code version} với
 * {@code payments}), nên bỏ khóa dòng cũng không làm sai (chỉ chậm hơn); chỉ mục {@code uq_payment_transactions_success} là
 * chốt cuối cùng. Chạy trong MỘT giao dịch cùng dòng outbox: ném thì rollback tất cả (FR-137).
 */
@Service
public class PaymentResultService {

    private static final Logger log = LoggerFactory.getLogger(PaymentResultService.class);

    private final PaymentRepository payments;
    private final PaymentTransactionStore transactions;
    private final PaymentEventWriter events;

    public PaymentResultService(PaymentRepository payments, PaymentTransactionStore transactions,
            PaymentEventWriter events) {
        this.payments = payments;
        this.transactions = transactions;
        this.events = events;
    }

    @Transactional
    public ApplyOutcome apply(PaymentResult result) {
        PaymentTransactionStore.Row found = transactions.findByTxnRef(result.txnRef())
                .orElseThrow(() -> new IllegalArgumentException("Không có giao dịch với mã tham chiếu đã cho"));
        Payment payment = payments.lockById(found.paymentId())
                .orElseThrow(() -> new IllegalStateException("Giao dịch " + found.id() + " không có thanh toán"));
        // Đọc lại sau khi giữ khóa: một lần apply khác của cùng thanh toán có thể vừa commit
        PaymentTransactionStore.Row transaction = transactions.findById(found.id())
                .orElseThrow(() -> new IllegalStateException("Giao dịch " + found.id() + " biến mất"));
        if (!"PENDING".equals(transaction.status())) {
            return ApplyOutcome.DUPLICATE;
        }
        if (result.success()) {
            return applySuccess(result, transaction, payment);
        }
        return applyFailure(result, transaction, payment);
    }

    private ApplyOutcome applySuccess(PaymentResult result, PaymentTransactionStore.Row transaction, Payment payment) {
        if (transactions.hasSuccess(payment.getId())) {
            log.warn("Giao dịch thành công thứ hai của đơn {} (txnRef {}, vnp_TransactionNo {}): không đổi dữ liệu",
                    payment.getOrderCode(), result.txnRef(), result.vnpTransactionNo());
            return ApplyOutcome.SECOND_SUCCESS;
        }
        switch (payment.getStatus()) {
            case PENDING -> {
                finish(result, transaction);
                // ck_payments_paid đòi paid_at khi PAID: payDate đã có giá trị thay thế, đây chỉ là chốt an toàn
                Instant paidAt = result.payDate() != null ? result.payDate() : result.receivedAt();
                int changed = payments.changeStatusAt(payment.getId(), PaymentStatus.PENDING.name(),
                        payment.getVersion(), PaymentStatus.PAID.name(), paidAt, null);
                requireChanged(changed, payment);
                events.writeCompleted(subject(payment), paidAt, result.receivedAt());
                return ApplyOutcome.APPLIED;
            }
            case CANCELLED, FAILED ->
                // Nhánh tạm Phase 2: ném lỗi (IPN trả 99, VNPay gọi lại, không đổi dữ liệu); không có hoàn tiền ở Phase 2
                // TEMP-P3: Phase 3 thay bằng giao dịch SUCCESS, payments PAID và lệnh hoàn LATE_PAYMENT (T096)
                throw new IllegalStateException("Thành công của đơn " + payment.getOrderCode() + " đến khi thanh toán đã "
                        + payment.getStatus() + ": hoàn tiền chưa làm ở Phase 2");
            default ->
                throw new IllegalStateException("Thanh toán đơn " + payment.getOrderCode() + " ở trạng thái "
                        + payment.getStatus() + " mà không có giao dịch thành công");
        }
    }

    private ApplyOutcome applyFailure(PaymentResult result, PaymentTransactionStore.Row transaction, Payment payment) {
        finish(result, transaction);
        if (payment.getStatus() == PaymentStatus.PENDING) {
            int changed = payments.changeStatusAt(payment.getId(), PaymentStatus.PENDING.name(), payment.getVersion(),
                    PaymentStatus.FAILED.name(), null, null);
            requireChanged(changed, payment);
            events.writeFailed(subject(payment), result.vnpResponseCode(), result.receivedAt());
        }
        return ApplyOutcome.APPLIED;
    }

    private void finish(PaymentResult result, PaymentTransactionStore.Row transaction) {
        boolean done = transactions.complete(transaction.id(), result.success(), result.bankCode(),
                result.vnpTransactionNo(), result.vnpResponseCode(), result.vnpTransactionStatus(), result.payDate(),
                result.receivedAt());
        if (!done) {
            throw new IllegalStateException("Giao dịch " + transaction.id() + " không còn PENDING dù đã giữ khóa");
        }
    }

    private static void requireChanged(int changed, Payment payment) {
        if (changed != 1) {
            throw new IllegalStateException("Thanh toán " + payment.getId() + " bị đổi dù đã giữ khóa dòng");
        }
    }

    private static Subject subject(Payment payment) {
        return new Subject(payment.getOrderId(), payment.getOrderCode(), payment.getCustomerId(), payment.getAmount());
    }
}
