package vn.giaodoan.payment.reconcile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;

/** Bộ lập lịch đối soát: chỉ gọi dịch vụ, nuốt lỗi của một lượt, nhịp và công tắc lấy từ cấu hình. */
class PaymentReconcileSchedulerTest {

    @Test
    void eachTickRunsTheServiceOnce() {
        PaymentReconcileService service = mock(PaymentReconcileService.class);

        new PaymentReconcileScheduler(service).reconcile();

        verify(service).runOnce();
    }

    @Test
    void aFailingRunDoesNotEscapeSoTheNextTickStillHappens() {
        PaymentReconcileService service = mock(PaymentReconcileService.class);
        when(service.runOnce()).thenThrow(new IllegalStateException("database lỗi"));

        assertThatCode(() -> new PaymentReconcileScheduler(service).reconcile()).doesNotThrowAnyException();
    }

    @Test
    void theRateAndTheSwitchComeFromConfiguration() throws Exception {
        Scheduled scheduled = PaymentReconcileScheduler.class.getMethod("reconcile").getAnnotation(Scheduled.class);
        ConditionalOnProperty condition = PaymentReconcileScheduler.class.getAnnotation(ConditionalOnProperty.class);

        assertThat(scheduled.fixedDelayString()).contains("app.payment.reconcile.interval").contains("60s");
        assertThat(scheduled.initialDelayString()).contains("app.payment.reconcile.interval");
        assertThat(condition.name()).containsExactly("app.payment.reconcile.enabled");
        assertThat(condition.matchIfMissing()).isTrue();
    }
}
