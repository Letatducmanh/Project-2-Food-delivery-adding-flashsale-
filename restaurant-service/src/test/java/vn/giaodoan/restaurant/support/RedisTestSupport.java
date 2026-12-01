package vn.giaodoan.restaurant.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.util.List;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.Container.ExecResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Redis thật qua Testcontainers, dùng chung một container cho cả JVM test (Ryuk dọn khi thoát); cùng mẫu với
 * {@code RedisTestSupport} của {@code api-gateway} (research.md D60). Cần Docker đang chạy. Lớp test cần dừng hẳn Redis
 * dùng container riêng của {@link #fixedPortRedis()}.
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

    /** Container Redis <b>thứ hai</b> với cổng host cố định, chọn lúc chạy (research.md D60). */
    public static FixedPortRedis fixedPortRedis() {
        return new FixedPortRedis(freePort());
    }

    /**
     * Một container Redis riêng của một lớp test: dừng hẳn rồi bật lại mà cổng host không đổi, nên service tự nối lại
     * được. Lớp dùng nó tự xóa dữ liệu, tạm dừng, dừng và khôi phục; {@code FLUSHALL} và {@code pause} của container
     * dùng chung không đụng tới nó. Ryuk dọn khi JVM test thoát.
     */
    public static final class FixedPortRedis {

        private final GenericContainer<?> container =
                new GenericContainer<>(DockerImageName.parse("redis:8")).withExposedPorts(6379);
        private final int port;
        private boolean paused;
        private boolean stopped;

        private FixedPortRedis(int port) {
            this.port = port;
            container.setPortBindings(List.of(port + ":6379"));
            container.start();
        }

        public String host() {
            return container.getHost();
        }

        public int port() {
            return port;
        }

        public String get(String key) {
            return cliOn(container, "GET", key);
        }

        public void del(String... keys) {
            String[] args = new String[keys.length + 1];
            args[0] = "DEL";
            System.arraycopy(keys, 0, args, 1, keys.length);
            cliOn(container, args);
        }

        public List<String> keys(String pattern) {
            return cliOn(container, "KEYS", pattern).lines().filter(line -> !line.isBlank()).sorted().toList();
        }

        public void flushAll() {
            cliOn(container, "FLUSHALL");
        }

        /** Redis treo: kết nối còn nhưng không trả lời. */
        public synchronized void pause() {
            container.getDockerClient().pauseContainerCmd(container.getContainerId()).exec();
            paused = true;
        }

        public synchronized void unpause() {
            if (paused) {
                container.getDockerClient().unpauseContainerCmd(container.getContainerId()).exec();
                paused = false;
            }
        }

        /** Dừng hẳn container (như {@code docker stop}); container và cổng host cố định được giữ để bật lại. */
        public synchronized void stop() {
            container.getDockerClient().stopContainerCmd(container.getContainerId()).exec();
            stopped = true;
        }

        /** Đưa về trạng thái chạy, rỗng dữ liệu: gỡ treo, bật lại nếu đã dừng, chờ trả lời, xóa mọi khóa. */
        public synchronized void restore() {
            unpause();
            if (stopped) {
                container.getDockerClient().startContainerCmd(container.getContainerId()).exec();
                awaitPong();
                stopped = false;
            }
            flushAll();
        }

        private void awaitPong() {
            long deadline = System.nanoTime() + 30_000_000_000L;
            while (true) {
                try {
                    if (cliOn(container, "PING").equals("PONG")) {
                        return;
                    }
                } catch (RuntimeException notReady) {
                    if (System.nanoTime() > deadline) {
                        throw notReady;
                    }
                }
                if (System.nanoTime() > deadline) {
                    throw new IllegalStateException("Redis không trả lời sau khi bật lại");
                }
                try {
                    Thread.sleep(100);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
            }
        }
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String cli(String... args) {
        return cliOn(CONTAINER, args);
    }

    private static String cliOn(GenericContainer<?> container, String... args) {
        String[] command = new String[args.length + 1];
        command[0] = "redis-cli";
        System.arraycopy(args, 0, command, 1, args.length);
        try {
            ExecResult result = container.execInContainer(command);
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
