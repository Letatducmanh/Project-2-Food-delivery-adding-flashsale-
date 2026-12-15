package vn.giaodoan.order.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import vn.giaodoan.order.support.OrderIntegrationTest;

/**
 * Bộ phát outbox và bộ hủy đơn quá hạn đều là {@code @Scheduled}: với một luồng (mặc định của Spring Boot), bộ phát bị chặn
 * khi Kafka ngừng (tới {@code delivery.timeout.ms} = 10 giây mỗi lượt) sẽ làm bộ hủy đơn trễ quá cận
 * {@code G + nhịp quét + 10 giây} của SC-006. Pool phải có hai luồng ({@code spring.task.scheduling.pool.size} ở
 * {@code application.yml}); cùng cách và cùng test với payment-service.
 */
class SchedulingPoolTest extends OrderIntegrationTest {

    @Autowired
    ThreadPoolTaskScheduler scheduler;

    @Test
    void theSchedulerHasTwoThreadsSoABlockedOutboxPublisherCannotHoldUpTheExpirySweeper() {
        assertThat(scheduler.getScheduledThreadPoolExecutor().getCorePoolSize()).isEqualTo(2);
    }
}
