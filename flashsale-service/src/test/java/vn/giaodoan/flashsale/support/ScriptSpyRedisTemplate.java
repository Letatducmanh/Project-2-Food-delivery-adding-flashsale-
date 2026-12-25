package vn.giaodoan.flashsale.support;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import vn.giaodoan.flashsale.redis.FlashSaleScripts;

/**
 * Lớp bọc chỉ có trong mã test (tính năng 014; research.md D221): đếm số lần gọi {@code RESERVE} (và số lần Redis trả "đã
 * giữ") và {@code ROLLBACK} rồi
 * chuyển tiếp nguyên vẹn; có thể cài sẵn lỗi ném thay cho lời gọi. Mã chính không có bộ đếm nào.
 */
public class ScriptSpyRedisTemplate extends StringRedisTemplate {

    private final AtomicInteger reserves = new AtomicInteger();
    private final AtomicInteger reserved = new AtomicInteger();
    private final AtomicInteger rollbacks = new AtomicInteger();
    private volatile RuntimeException rollbackFailure;

    public ScriptSpyRedisTemplate(RedisConnectionFactory connectionFactory) {
        super(connectionFactory);
    }

    @Override
    public <T> T execute(RedisScript<T> script, List<String> keys, Object... args) {
        if (script == FlashSaleScripts.RESERVE) {
            reserves.incrementAndGet();
        }
        if (script == FlashSaleScripts.ROLLBACK) {
            rollbacks.incrementAndGet();
            RuntimeException failure = rollbackFailure;
            if (failure != null) {
                throw failure;
            }
        }
        T result = super.execute(script, keys, args);
        if (script == FlashSaleScripts.RESERVE && Long.valueOf(0).equals(result)) {
            reserved.incrementAndGet();
        }
        return result;
    }

    public int reserves() {
        return reserves.get();
    }

    /** Số lần {@code RESERVE} trả về "đã giữ" (mã 0). */
    public int reserved() {
        return reserved.get();
    }

    public int rollbacks() {
        return rollbacks.get();
    }

    public void failRollbackWith(RuntimeException failure) {
        rollbackFailure = failure;
    }

    public void resetCounts() {
        reserves.set(0);
        reserved.set(0);
        rollbacks.set(0);
    }
}
