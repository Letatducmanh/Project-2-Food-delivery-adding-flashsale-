package vn.giaodoan.payment.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Luồng chạy lần hoàn tiền đầu tiên sau commit (research.md D153): luồng của IPN và của consumer Kafka không bị giữ chờ cổng
 * thanh toán. Hàng đợi có hạn; đầy thì lệnh vẫn {@code PENDING} trong database và bộ quét nhặt.
 */
@Configuration(proxyBeanMethods = false)
public class RefundExecutorConfig {

    static final int THREADS = 2;
    static final int QUEUE_CAPACITY = 100;

    @Bean
    TaskExecutor refundTaskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(THREADS);
        executor.setMaxPoolSize(THREADS);
        executor.setQueueCapacity(QUEUE_CAPACITY);
        executor.setThreadNamePrefix("refund-");
        return executor;
    }
}
