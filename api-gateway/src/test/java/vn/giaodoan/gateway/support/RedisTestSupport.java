package vn.giaodoan.gateway.support;

import java.io.IOException;
import java.io.UncheckedIOException;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.Container.ExecResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Redis thật qua Testcontainers, dùng chung một container cho cả JVM test (Ryuk dọn khi thoát).
 * Cần Docker đang chạy.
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

    /** Đặt host và cổng Redis cho gateway trong {@code @DynamicPropertySource}. */
    public static void register(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", RedisTestSupport::host);
        registry.add("spring.data.redis.port", RedisTestSupport::port);
    }

    public static void set(String key, String value) {
        cli("SET", key, value);
    }

    public static void set(String key, String value, long ttlSeconds) {
        cli("SET", key, value, "EX", Long.toString(ttlSeconds));
    }

    /** Giá trị khóa, chuỗi rỗng nếu khóa không tồn tại. */
    public static String get(String key) {
        return cli("GET", key);
    }

    public static void del(String... keys) {
        String[] args = new String[keys.length + 1];
        args[0] = "DEL";
        System.arraycopy(keys, 0, args, 1, keys.length);
        cli(args);
    }

    /** Danh sách khóa khớp mẫu, mỗi khóa một dòng; rỗng nếu không có. */
    public static String keys(String pattern) {
        return cli("KEYS", pattern);
    }

    public static void flushAll() {
        cli("FLUSHALL");
    }

    /**
     * Làm Redis ngừng phản hồi bằng cách tạm dừng (pause) container, không tắt hẳn: cổng host được giữ
     * nguyên nên các kết nối của gateway không bị trỏ sai sau khi {@link #start()}. Kết nối treo cho đến
     * khi vượt timeout, đúng tình huống "Redis không trả lời" cần kiểm tra.
     */
    public static synchronized void stop() {
        if (!paused) {
            CONTAINER.getDockerClient().pauseContainerCmd(CONTAINER.getContainerId()).exec();
            paused = true;
        }
    }

    /** Cho Redis chạy lại sau {@link #stop()}. */
    public static synchronized void start() {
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
