package vn.giaodoan.flashsale.support;

import java.util.Collection;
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
 *
 * <p>Tính năng 015 (đối soát) thêm móc chạy ngay trước và ngay sau {@code ROLLBACK} để dựng thứ tự của test đua, và lỗi
 * ném thay cho lệnh xóa nhiều khóa. Test cài móc phải gọi {@link #clearHooks()} khi xong.
 */
public class ScriptSpyRedisTemplate extends StringRedisTemplate {

    private final AtomicInteger reserves = new AtomicInteger();
    private final AtomicInteger reserved = new AtomicInteger();
    private final AtomicInteger rollbacks = new AtomicInteger();
    private volatile RuntimeException rollbackFailure;
    private volatile Runnable beforeRollback;
    private volatile Runnable afterRollback;
    private volatile RuntimeException deleteFailure;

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
            run(beforeRollback);
        }
        T result = super.execute(script, keys, args);
        if (script == FlashSaleScripts.RESERVE && Long.valueOf(0).equals(result)) {
            reserved.incrementAndGet();
        }
        if (script == FlashSaleScripts.ROLLBACK) {
            run(afterRollback);
        }
        return result;
    }

    @Override
    public Long delete(Collection<String> keys) {
        RuntimeException failure = deleteFailure;
        if (failure != null) {
            throw failure;
        }
        return super.delete(keys);
    }

    private static void run(Runnable hook) {
        if (hook != null) {
            hook.run();
        }
    }

    /** Chạy trên luồng gọi, trước khi {@code ROLLBACK} được gửi. */
    public void beforeRollback(Runnable hook) {
        beforeRollback = hook;
    }

    /** Chạy trên luồng gọi, sau khi {@code ROLLBACK} đã trả về. */
    public void afterRollback(Runnable hook) {
        afterRollback = hook;
    }

    public void failDeleteWith(RuntimeException failure) {
        deleteFailure = failure;
    }

    public void clearHooks() {
        beforeRollback = null;
        afterRollback = null;
        rollbackFailure = null;
        deleteFailure = null;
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
