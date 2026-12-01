package vn.giaodoan.restaurant.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.Container.ExecResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Redis thật qua Testcontainers, dùng chung một container cho cả JVM test (Ryuk dọn khi thoát); cùng mẫu với
 * {@code RedisTestSupport} của {@code api-gateway} (research.md D60). Cần Docker đang chạy.
 */
public final class RedisTestSupport {

    private static final GenericContainer<?> CONTAINER =
            new GenericContainer<>(DockerImageName.parse("redis:8")).withExposedPorts(6379);

    private static boolean paused;

    static {
        CONTAINER.start();
    }

    private RedisTestSupport() {
    }

    public static String host() {
        return CONTAINER.getHost();
    }

    public static int port() {
        return CONTAINER.getMappedPort(6379);
    }

    /** Đặt host và cổng Redis cho service trong {@code @DynamicPropertySource}. */
    public static void register(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", RedisTestSupport::host);
        registry.add("spring.data.redis.port", RedisTestSupport::port);
    }

    public static void set(String key, String value) {
        cli("SET", key, value);
    }

    /** Giá trị khóa, chuỗi rỗng nếu khóa không tồn tại (khoảng trắng hai đầu bị cắt). */
    public static String get(String key) {
        return cli("GET", key);
    }

    public static void del(String... keys) {
        String[] args = new String[keys.length + 1];
        args[0] = "DEL";
        System.arraycopy(keys, 0, args, 1, keys.length);
        cli(args);
    }

    /** Danh sách khóa khớp mẫu; rỗng nếu không có. */
    public static List<String> keys(String pattern) {
        return cli("KEYS", pattern).lines().filter(line -> !line.isBlank()).sorted().toList();
    }

    /** Thời gian sống còn lại tính bằng mili giây; {@code -1} khi khóa không đặt hạn, {@code -2} khi không có khóa. */
    public static long ttlMillis(String key) {
        return Long.parseLong(cli("PTTL", key));
    }

    public static void flushAll() {
        cli("FLUSHALL");
    }

    /**
     * Làm Redis ngừng phản hồi bằng cách tạm dừng (pause) container, không tắt hẳn: cổng host được giữ nguyên nên kết
     * nối của service không bị trỏ sai sau {@link #unpause()}. Lệnh treo cho đến khi vượt thời hạn chờ.
     */
    public static synchronized void pause() {
        if (!paused) {
            CONTAINER.getDockerClient().pauseContainerCmd(CONTAINER.getContainerId()).exec();
            paused = true;
        }
    }

    /** Cho Redis chạy lại sau {@link #pause()}; không làm gì khi không bị tạm dừng. */
    public static synchronized void unpause() {
        if (paused) {
            CONTAINER.getDockerClient().unpauseContainerCmd(CONTAINER.getContainerId()).exec();
            paused = false;
        }
    }

    private static String cli(String... args) {
        String[] command = new String[args.length + 1];
        command[0] = "redis-cli";
        System.arraycopy(args, 0, command, 1, args.length);
        try {
            ExecResult result = CONTAINER.execInContainer(command);
            if (result.getExitCode() != 0) {
                throw new IllegalStateException("redis-cli lỗi: " + result.getStderr());
            }
            return result.getStdout().trim();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
