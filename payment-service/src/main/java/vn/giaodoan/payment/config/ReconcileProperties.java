package vn.giaodoan.payment.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code app.payment.reconcile.*}: job đối soát giao dịch VNPay còn {@code PENDING} khi IPN thất lạc (củng cố sau 011, việc 2
 * của mục 7.3 {@code docs/cat-giam-pham-vi.md}). Giá trị sai thì service không khởi động.
 *
 * @param enabled bật bộ lập lịch (mặc định bật; test tắt bằng thuộc tính hệ thống của surefire và gọi {@code runOnce()})
 * @param interval nhịp quét, fixedDelay (mặc định 60 giây); phải dương
 * @param batchSize số giao dịch tối đa mỗi lượt (mặc định 20); ≥ 1
 * @param grace ân hạn sau {@code payment_transactions.expires_at} (hạn thanh toán của đơn) trước khi giao dịch bị hỏi
 *        (mặc định 5 phút); không âm
 * @param maxAttempts số lần hỏi cổng tối đa cho một giao dịch (mặc định 10); ≥ 1
 * @param minGap khoảng cách tối thiểu giữa hai lần hỏi cùng một giao dịch (mặc định 5 phút); không âm
 */
@ConfigurationProperties("app.payment.reconcile")
public record ReconcileProperties(@DefaultValue("true") boolean enabled, @DefaultValue("60s") Duration interval,
        @DefaultValue("20") int batchSize, @DefaultValue("5m") Duration grace, @DefaultValue("10") int maxAttempts,
        @DefaultValue("5m") Duration minGap) {

    public ReconcileProperties {
        if (interval == null || interval.isZero() || interval.isNegative()) {
            throw new IllegalArgumentException("app.payment.reconcile.interval phải > 0");
        }
        if (batchSize < 1) {
            throw new IllegalArgumentException("app.payment.reconcile.batch-size phải ≥ 1");
        }
        if (grace == null || grace.isNegative()) {
            throw new IllegalArgumentException("app.payment.reconcile.grace không được âm");
        }
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("app.payment.reconcile.max-attempts phải ≥ 1");
        }
        if (minGap == null || minGap.isNegative()) {
            throw new IllegalArgumentException("app.payment.reconcile.min-gap không được âm");
        }
    }
}
