package vn.giaodoan.gateway.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;

/**
 * Redis từ chối kết nối: cổng Redis trỏ tới một cổng không có tiến trình nào nghe, không đụng container
 * Redis dùng chung của các lớp test khác (nên là lớp test riêng, có ngữ cảnh Spring riêng).
 */
@ExtendWith(OutputCaptureExtension.class)
class RevocationRedisRefusedTest extends GatewayIntegrationTest {

    /** Chọn một lần: mở rồi đóng ngay một cổng ngẫu nhiên để chắc chắn không ai nghe. */
    private static final int CLOSED_PORT = closedPort();

    private static int closedPort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @DynamicPropertySource
    static void redisPointsToClosedPort(DynamicPropertyRegistry registry) {
        // url thắng host/port do lớp cơ sở đặt (DynamicPropertySource của lớp con không chắc chạy sau lớp cha)
        registry.add("spring.data.redis.url", () -> "redis://127.0.0.1:" + CLOSED_PORT);
    }

    @Test
    void connectionRefusedIs503FastWithWarningAndPublicRouteStillWorks(CapturedOutput output) {
        long start = System.nanoTime();
        assertStandardError(client().get().uri("/api/order-service/ping").exchange(), 503, "SERVICE_UNAVAILABLE");
        Duration protectedElapsed = Duration.ofNanos(System.nanoTime() - start);

        start = System.nanoTime();
        anonymous().get().uri("/api/payment-service/vnpay/ipn").exchange().expectStatus().isOk();
        Duration publicElapsed = Duration.ofNanos(System.nanoTime() - start);

        assertThat(protectedElapsed).as("503 khi Redis từ chối kết nối").isLessThan(Duration.ofSeconds(2));
        assertThat(publicElapsed).as("route công khai không bị chậm").isLessThan(Duration.ofSeconds(1));
        assertThat(output.getAll().lines()
                .filter(line -> line.contains("Không kiểm tra được trạng thái thu hồi token") && line.contains("WARN")))
                .as("log cảnh báo").isNotEmpty();
    }
}
