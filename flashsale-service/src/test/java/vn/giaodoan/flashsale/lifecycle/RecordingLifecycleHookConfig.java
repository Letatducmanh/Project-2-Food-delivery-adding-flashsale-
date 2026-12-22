package vn.giaodoan.flashsale.lifecycle;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongConsumer;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Thay seam {@link LifecycleHook} mặc định (rỗng) bằng một seam test điều khiển được (tasks.md T061, T062): test đặt hành
 * động ({@link Recording#actOnNextLoads}) chạy SAU {@code SessionLoader.load} và TRƯỚC giao dịch mở. Dùng bằng
 * {@code @Import(RecordingLifecycleHookConfig.class)}; hành động mặc định là không làm gì.
 */
@TestConfiguration(proxyBeanMethods = false)
public class RecordingLifecycleHookConfig {

    public static final class Recording implements LifecycleHook {

        private final AtomicReference<LongConsumer> action = new AtomicReference<>(id -> { });

        /** Đặt hành động chạy ở mỗi lần {@code afterLoad} (ví dụ: tăng {@code version} của phiên bằng JDBC). */
        public void actOnNextLoads(LongConsumer consumer) {
            action.set(consumer);
        }

        /** Gỡ seam: từ lúc này không làm gì. */
        public void clear() {
            action.set(id -> { });
        }

        @Override
        public void afterLoad(long sessionId) {
            action.get().accept(sessionId);
        }
    }

    @Bean
    @Primary
    Recording recordingLifecycleHook() {
        return new Recording();
    }
}
