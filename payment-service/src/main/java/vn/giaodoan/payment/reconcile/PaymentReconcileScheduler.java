package vn.giaodoan.payment.reconcile;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Bộ lập lịch của job đối soát giao dịch VNPay treo (củng cố sau 011, việc 2). Chỉ gọi {@link PaymentReconcileService#runOnce}
 * (nên lớp này không có lời gọi cổng thanh toán nào). Nhịp {@code app.payment.reconcile.interval} (mặc định 60 giây,
 * fixedDelay nên không chồng lượt); tắt bằng {@code app.payment.reconcile.enabled=false}. Lỗi của một lượt chỉ được ghi nhật
 * ký, nhịp sau chạy lại.
 */
@Component
@ConditionalOnProperty(name = "app.payment.reconcile.enabled", havingValue = "true", matchIfMissing = true)
public class PaymentReconcileScheduler {

    private static final Logger log = LoggerFactory.getLogger(PaymentReconcileScheduler.class);

    private final PaymentReconcileService service;

    public PaymentReconcileScheduler(PaymentReconcileService service) {
        this.service = service;
    }

    @Scheduled(fixedDelayString = "${app.payment.reconcile.interval:60s}",
            initialDelayString = "${app.payment.reconcile.interval:60s}")
    public void reconcile() {
        try {
            service.runOnce();
        } catch (RuntimeException e) {
            log.error("Lượt đối soát giao dịch lỗi ({}); nhịp sau chạy lại", e.getClass().getSimpleName());
        }
    }
}
