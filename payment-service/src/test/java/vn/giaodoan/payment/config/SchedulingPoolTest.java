package vn.giaodoan.payment.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import vn.giaodoan.payment.support.PaymentIntegrationTest;

/**
 * Bộ quét lệnh hoàn, job đối soát và bộ phát outbox đều là {@code @Scheduled}: với một luồng (mặc định của Spring Boot), bộ quét chờ cổng
 * thanh toán chậm sẽ giữ cả bộ phát {@code payment-events}. Pool phải có ba luồng (hai việc chờ cổng, một bộ phát)
 * ({@code spring.task.scheduling.pool.size} ở {@code application.yml}).
 */
class SchedulingPoolTest extends PaymentIntegrationTest {

    @Autowired
    ThreadPoolTaskScheduler scheduler;

    @Test
    void theSchedulerHasThreeThreadsSoTheRefundSweeperAndTheReconcileJobCannotHoldUpTheOutboxPublisher() {
        assertThat(scheduler.getScheduledThreadPoolExecutor().getCorePoolSize()).isEqualTo(3);
    }
}
