package vn.giaodoan.payment.refund;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import vn.giaodoan.payment.config.RefundProperties;
import vn.giaodoan.payment.gateway.PaymentGateway;
import vn.giaodoan.payment.gateway.PaymentGatewayException;
import vn.giaodoan.payment.gateway.RefundCommand;
import vn.giaodoan.payment.gateway.RefundOutcome;
import vn.giaodoan.payment.outbox.PaymentEventWriter;
import vn.giaodoan.payment.outbox.PaymentEventWriter.Subject;
import vn.giaodoan.payment.payment.OrderCancelReason;
import vn.giaodoan.payment.payment.Payment;
import vn.giaodoan.payment.payment.PaymentMethod;
import vn.giaodoan.payment.payment.PaymentRepository;
import vn.giaodoan.payment.payment.PaymentStatus;
import vn.giaodoan.payment.payment.PaymentTransactionStore;

/**
 * Hoàn tiền toàn bộ (research.md D153; FR-210–FR-218). <b>Điểm nối (c)</b>: {@link #execute} và {@link #executeDue} dùng
 * chung một lõi, mỗi lần chạy là MỘT giao dịch mới giữ khóa dòng {@code refunds} trong lúc gọi cổng.
 *
 * <p>{@code retry_count} là số lần đã gọi cổng, tính cả lần đầu; đạt {@code max-attempts} thì lệnh {@code FAILED}.
 */
@Service
public class RefundService {

    private static final Logger log = LoggerFactory.getLogger(RefundService.class);

    private static final int LAST_ERROR_MAX_LENGTH = 500;
    private static final int RESPONSE_CODE_MAX_LENGTH = 2;
    private static final int TRANSACTION_NO_MAX_LENGTH = 20;

    /** Lý do hoàn, đúng tập giá trị của {@code ck_refunds_reason}. */
    public enum Reason {
        CUSTOMER_CANCELLED, RESTAURANT_REJECTED, CONFIRMATION_TIMEOUT, LATE_PAYMENT;

        /** Đơn đã trả bị hủy vì {@code cancelReason} (FR-217): hủy vì thanh toán thì tiền là tiền về muộn. */
        public static Reason forCancelReason(OrderCancelReason cancelReason) {
            return switch (cancelReason) {
                case CUSTOMER_CANCELLED -> CUSTOMER_CANCELLED;
                case RESTAURANT_REJECTED -> RESTAURANT_REJECTED;
                case CONFIRMATION_TIMEOUT -> CONFIRMATION_TIMEOUT;
                case PAYMENT_TIMEOUT, PAYMENT_FAILED -> LATE_PAYMENT;
            };
        }
    }

    private final RefundStore refunds;
    private final PaymentRepository payments;
    private final PaymentTransactionStore transactions;
    private final PaymentGateway gateway;
    private final PaymentEventWriter events;
    private final RefundProperties properties;
    private final Clock clock;
    private final TransactionTemplate ownTransaction;

    public RefundService(RefundStore refunds, PaymentRepository payments, PaymentTransactionStore transactions,
            PaymentGateway gateway, PaymentEventWriter events, RefundProperties properties, Clock clock,
            PlatformTransactionManager transactionManager) {
        this.refunds = refunds;
        this.payments = payments;
        this.transactions = transactions;
        this.gateway = gateway;
        this.events = events;
        this.properties = properties;
        this.clock = clock;
        // REQUIRES_NEW: execute có thể chạy ngay trong afterCommit của giao dịch vừa xong (executor đồng bộ)
        this.ownTransaction = new TransactionTemplate(transactionManager);
        this.ownTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * Tạo lệnh hoàn trong giao dịch của người gọi (người gọi đã khóa dòng {@code payments}). Chỉ thanh toán {@code VNPAY}
     * đang {@code PAID} và chưa từng có lệnh hoàn. Trả mã lệnh vừa tạo, hoặc rỗng.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public OptionalLong requestRefund(long paymentId, Reason reason) {
        Payment payment = payments.findById(paymentId)
                .orElseThrow(() -> new IllegalStateException("Không có thanh toán " + paymentId));
        if (payment.getMethod() != PaymentMethod.VNPAY || payment.getStatus() != PaymentStatus.PAID) {
            return OptionalLong.empty();
        }
        String requestId = UUID.randomUUID().toString().replace("-", "");
        return refunds.insertIfNoneEver(paymentId, payment.getAmount(), reason.name(), requestId, clock.instant());
    }

    /** Gọi cổng ngay, không xét lịch. Lệnh không còn {@code PENDING} hoặc đang bị khóa thì không làm gì. */
    public void execute(long refundId) {
        ownTransaction.executeWithoutResult(status -> attempt(refundId, null));
    }

    /** Như {@link #execute} nhưng chỉ khi {@code now ≥ requested_at + retry_count × T}, kiểm sau khi đã giữ khóa. */
    public void executeDue(long refundId, Instant now) {
        ownTransaction.executeWithoutResult(status -> attempt(refundId, now));
    }

    private void attempt(long refundId, Instant dueAt) {
        Optional<RefundStore.Pending> found = refunds.lockPending(refundId);
        if (found.isEmpty()) {
            return;
        }
        RefundStore.Pending refund = found.get();
        if (dueAt != null && dueAt.isBefore(
                refund.requestedAt().plus(properties.retryInterval().multipliedBy(refund.retryCount())))) {
            return;
        }
        Payment payment = payments.findById(refund.paymentId())
                .orElseThrow(() -> new IllegalStateException("Lệnh hoàn " + refundId + " không có thanh toán"));
        if (payment.getStatus() != PaymentStatus.PAID) {
            throw new IllegalStateException("Lệnh hoàn " + refundId + " còn PENDING nhưng thanh toán đơn "
                    + payment.getOrderCode() + " đang " + payment.getStatus());
        }
        PaymentTransactionStore.Success original = transactions.findSuccess(payment.getId())
                .orElseThrow(() -> new IllegalStateException(
                        "Thanh toán đơn " + payment.getOrderCode() + " PAID mà không có giao dịch thành công"));
        RefundCommand command = new RefundCommand(refund.requestId(), original.txnRef(), refund.amount(),
                original.vnpTransactionNo(), original.createdAt(), payment.getOrderCode());
        int attempts = refund.retryCount() + 1;

        RefundOutcome outcome;
        try {
            outcome = gateway.refund(command);
        } catch (PaymentGatewayException e) {
            String code = e.responseCode();
            failedAttempt(refund, payment, attempts,
                    code != null ? "vnp_ResponseCode " + code : e.getClass().getSimpleName(), code);
            return;
        } catch (RuntimeException e) {
            failedAttempt(refund, payment, attempts, e.getClass().getSimpleName(), null);
            return;
        }
        if (outcome.success()) {
            succeeded(refund, payment, attempts, outcome);
        } else {
            failedAttempt(refund, payment, attempts, outcome.detail(), outcome.responseCode());
        }
    }

    /** Lệnh hoàn, thanh toán và sự kiện cùng một giao dịch (FR-214). */
    private void succeeded(RefundStore.Pending refund, Payment payment, int attempts, RefundOutcome outcome) {
        Instant now = clock.instant();
        refunds.markSuccess(refund.id(), attempts, fitting(outcome.responseCode(), RESPONSE_CODE_MAX_LENGTH),
                fitting(outcome.transactionNo(), TRANSACTION_NO_MAX_LENGTH), now);
        int changed = payments.changeStatusAt(payment.getId(), PaymentStatus.PAID.name(), payment.getVersion(),
                PaymentStatus.REFUNDED.name(), null, now);
        if (changed != 1) {
            throw new IllegalStateException("Thanh toán " + payment.getId() + " bị đổi trong lúc hoàn tiền");
        }
        events.writeRefunded(new Subject(payment.getOrderId(), payment.getOrderCode(), payment.getCustomerId(),
                payment.getAmount()), refund.id(), refund.reason(), now, now);
        log.info("Đã hoàn tiền đơn {} (lệnh {}, lần gọi {})", payment.getOrderCode(), refund.id(), attempts);
    }

    private void failedAttempt(RefundStore.Pending refund, Payment payment, int attempts, String error,
            String responseCode) {
        boolean failed = attempts >= properties.maxAttempts();
        String lastError = error == null ? null
                : error.substring(0, Math.min(error.length(), LAST_ERROR_MAX_LENGTH));
        refunds.recordProgress(refund.id(), attempts, lastError, fitting(responseCode, RESPONSE_CODE_MAX_LENGTH),
                failed);
        if (failed) {
            log.warn("Hoàn tiền đơn {} FAILED sau {} lần gọi (lệnh {}): {}. Đã nhận tiền, chưa hoàn, cần xử lý tay",
                    payment.getOrderCode(), attempts, refund.id(), lastError);
        } else {
            log.info("Hoàn tiền đơn {} chưa thành công ở lần gọi {} (lệnh {}), sẽ thử lại", payment.getOrderCode(),
                    attempts, refund.id());
        }
    }

    /** Giá trị dài hơn cột thì bỏ: không để một phản hồi lạ làm rollback cả lần ghi. */
    private static String fitting(String value, int maxLength) {
        return value == null || value.length() > maxLength ? null : value;
    }
}
