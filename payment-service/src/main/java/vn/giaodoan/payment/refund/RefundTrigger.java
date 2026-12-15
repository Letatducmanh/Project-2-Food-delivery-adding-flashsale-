package vn.giaodoan.payment.refund;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Lần gọi hoàn tiền đầu tiên "ngay sau khi tạo lệnh" (research.md D153): chạy sau commit trên {@code refundTaskExecutor}.
 * Mọi lỗi dừng ở đây: lệnh vẫn {@code PENDING} trong database và {@link RefundRetryScheduler} nhặt lại.
 */
@Component
public class RefundTrigger {

    private static final Logger log = LoggerFactory.getLogger(RefundTrigger.class);

    private final TaskExecutor executor;
    private final RefundService refunds;

    public RefundTrigger(@Qualifier("refundTaskExecutor") TaskExecutor executor, RefundService refunds) {
        this.executor = executor;
        this.refunds = refunds;
    }

    /** Trong giao dịch thì chờ commit (rollback thì không chạy); ngoài giao dịch thì giao ngay. */
    public void trigger(long refundId) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            submit(refundId);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                submit(refundId);
            }
        });
    }

    private void submit(long refundId) {
        try {
            executor.execute(() -> run(refundId));
        } catch (TaskRejectedException e) {
            log.warn("Hàng đợi hoàn tiền đầy: lệnh {} chờ bộ quét", refundId);
        }
    }

    private void run(long refundId) {
        try {
            refunds.execute(refundId);
        } catch (RuntimeException e) {
            log.error("Lỗi khi chạy lệnh hoàn {} ({}): chờ bộ quét", refundId, e.getClass().getSimpleName());
        }
    }
}
