package vn.giaodoan.order.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code app.flashsale-order.*} (tính năng 015, research.md D226, D229, D242; contracts/config-delta.md mục 1). Giá trị sai
 * làm service không khởi động.
 *
 * @param consumer     bên nhận {@code flashsale-events}
 * @param write        giới hạn thời gian của giao dịch ghi đơn
 * @param lookupMaxIds số mã giữ chỗ tối đa của một lần hỏi nội bộ
 */
@ConfigurationProperties("app.flashsale-order")
public record FlashSaleOrderProperties(@DefaultValue Consumer consumer, @DefaultValue Write write,
        @DefaultValue("50") int lookupMaxIds) {

    private static final String PREFIX = "app.flashsale-order.";
    /** Tổng tối đa của W và I: ân hạn 30 giây của flashsale-service dựa vào chặn này (D226). */
    private static final Duration MAX_WRITE_PLUS_IDLE = Duration.ofSeconds(15);
    private static final int MAX_LOOKUP_IDS = 100;

    public FlashSaleOrderProperties {
        if (lookupMaxIds < 1 || lookupMaxIds > MAX_LOOKUP_IDS) {
            throw new IllegalArgumentException(PREFIX + "lookup-max-ids phải từ 1 đến " + MAX_LOOKUP_IDS);
        }
    }

    /**
     * @param dependencyRetryInterval khoảng chờ giữa hai lần thử khi phụ thuộc tạm thời không dùng được
     * @param concurrency             số luồng nhận
     * @param maxPollRecords          số bản ghi tối đa mỗi lần lấy
     */
    public record Consumer(@DefaultValue("3s") Duration dependencyRetryInterval, @DefaultValue("3") int concurrency,
            @DefaultValue("20") int maxPollRecords) {

        public Consumer {
            positive(dependencyRetryInterval, "consumer.dependency-retry-interval");
            atLeastOne(concurrency, "consumer.concurrency");
            atLeastOne(maxPollRecords, "consumer.max-poll-records");
        }
    }

    /**
     * @param lockTimeout      {@code lock_timeout} của giao dịch ghi đơn
     * @param statementTimeout {@code statement_timeout}
     * @param idleTimeout      {@code idle_in_transaction_session_timeout} (I)
     * @param maxDuration      ngân sách ghi ở phía ứng dụng (W)
     */
    public record Write(@DefaultValue("3s") Duration lockTimeout, @DefaultValue("5s") Duration statementTimeout,
            @DefaultValue("5s") Duration idleTimeout, @DefaultValue("10s") Duration maxDuration) {

        public Write {
            positive(lockTimeout, "write.lock-timeout");
            positive(statementTimeout, "write.statement-timeout");
            positive(idleTimeout, "write.idle-timeout");
            positive(maxDuration, "write.max-duration");
            if (maxDuration.plus(idleTimeout).compareTo(MAX_WRITE_PLUS_IDLE) > 0) {
                throw new IllegalArgumentException(PREFIX + "write.max-duration cộng " + PREFIX
                        + "write.idle-timeout không được quá " + MAX_WRITE_PLUS_IDLE.toSeconds() + " giây");
            }
        }
    }

    private static void positive(Duration value, String key) {
        // PostgreSQL nhận mili giây và 0 nghĩa là không giới hạn, nên giá trị dưới 1 ms cũng bị từ chối
        if (value.toMillis() < 1) {
            throw new IllegalArgumentException(PREFIX + key + " phải lớn hơn 0");
        }
    }

    private static void atLeastOne(int value, String key) {
        if (value < 1) {
            throw new IllegalArgumentException(PREFIX + key + " phải ≥ 1");
        }
    }
}
