package vn.giaodoan.flashsale.config;

import java.time.Duration;

import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadConfig;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Bulkhead của đường mua (tính năng 014; FR-202; research.md D218): semaphore, KHÔNG chờ (đầy là từ chối ngay), đếm theo
 * từng bản service. Dựng bằng mã để không dùng chung cấu hình {@code resilience4j.bulkhead} của OpenFeign (chờ 100 ms).
 */
@Configuration(proxyBeanMethods = false)
public class PurchaseBulkheadConfig {

    @Bean
    Bulkhead purchaseBulkhead(FlashSaleProperties properties) {
        return Bulkhead.of("purchase", BulkheadConfig.custom()
                .maxConcurrentCalls(properties.purchase().maxConcurrent())
                .maxWaitDuration(Duration.ZERO)
                .build());
    }
}
