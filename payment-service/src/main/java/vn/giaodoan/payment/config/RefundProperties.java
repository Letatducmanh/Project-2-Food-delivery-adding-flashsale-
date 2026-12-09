package vn.giaodoan.payment.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code app.payment.refund.*}: hoàn tiền và hạn chờ gọi cổng thanh toán (research.md D153). Mặc định ở
 * {@code application.yml}. Giá trị sai thì service không khởi động.
 *
 * @param maxAttempts N: số lần gọi Adapter tối đa, tính cả lần đầu (≥ 1)
 * @param retryInterval T: khoảng chờ tối thiểu giữa hai lần thử của cùng một lệnh hoàn (&gt; 0)
 * @param sweepInterval nhịp của bộ quét lệnh hoàn tới hạn (&gt; 0)
 * @param batchSize số lệnh hoàn tối đa mỗi lần quét (≥ 1)
 * @param connectTimeout hạn chờ kết nối tới API cổng thanh toán (&gt; 0)
 * @param readTimeout hạn chờ đọc phản hồi từ API cổng thanh toán (&gt; 0)
 */
@ConfigurationProperties("app.payment.refund")
public record RefundProperties(int maxAttempts, Duration retryInterval, Duration sweepInterval, int batchSize,
        Duration connectTimeout, Duration readTimeout) {

    public RefundProperties {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("app.payment.refund.max-attempts phải ≥ 1");
        }
        requirePositive(retryInterval, "retry-interval");
        requirePositive(sweepInterval, "sweep-interval");
        if (batchSize < 1) {
            throw new IllegalArgumentException("app.payment.refund.batch-size phải ≥ 1");
        }
        requirePositive(connectTimeout, "connect-timeout");
        requirePositive(readTimeout, "read-timeout");
    }

    private static void requirePositive(Duration value, String name) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException("app.payment.refund." + name + " phải > 0");
        }
    }
}
