package vn.giaodoan.order.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.Container.ExecResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Lớp cơ sở cho test tích hợp của order-service: khởi động service thật ({@code RANDOM_PORT}) và gọi bằng client HTTP
 * {@link HttpClient} của JDK như restaurant-service (đi qua Tomcat thật, nên đường dẫn lạ như {@code //cart} được xử lý như
 * khi chạy thật). PostgreSQL 16 và Redis 8 thật qua Testcontainers, dùng chung cả JVM test (Ryuk dọn khi thoát); cần
 * Docker đang chạy. restaurant-service là {@link FakeRestaurantServer} (research.md D82), nối qua
 * {@code spring.cloud.discovery.client.simple.instances}; Eureka tắt ở profile test.
 *
 * <p>Đồng hồ của service là {@link MutableClock} (bean {@code @Primary}); trước mỗi test đồng hồ trở lại giờ thật, bốn bảng
 * của đơn bị xóa, Redis bị xóa sạch và máy chủ giả trở về trạng thái rỗng.
 *
 * <p>Lớp test cần dừng hẳn Redis KHÔNG được dừng container chung ở đây ({@code @DirtiesContext} không dựng lại container):
 * phải dùng container Redis riêng của lớp đó (tasks.md T025).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "management.server.port=0")
@ActiveProfiles("test")
@Import(OrderIntegrationTest.TestClockConfig.class)
public abstract class OrderIntegrationTest {

    /** Phân tích JSON trong test (Jackson 3, gói {@code tools.jackson}). */
    protected static final JsonMapper JSON = JsonMapper.builder().build();

    // max_connections 300 (mặc định 100): mỗi ngữ cảnh Spring có pool Hikari riêng (tới 10 kết nối) và các ngữ cảnh khác
    // nhau về thuộc tính được giữ lại cả JVM; hơn chục ngữ cảnh thì mặc định 100 hết ("too many clients already")
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16")
            .withCommand("postgres", "-c", "max_connections=300");
    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:8")).withExposedPorts(6379);
    protected static final FakeRestaurantServer RESTAURANT = FakeRestaurantServer.shared();
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    static {
        POSTGRES.start();
        REDIS.start();
    }

    @DynamicPropertySource
    static void infrastructure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("spring.cloud.discovery.client.simple.instances.restaurant-service[0].uri", RESTAURANT::baseUrl);
    }

    /** Đồng hồ đổi được dùng chung cho service và test. */
    @TestConfiguration(proxyBeanMethods = false)
    static class TestClockConfig {

        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock();
        }
    }

    @LocalServerPort
    protected int port;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected MutableClock clock;

    @BeforeEach
    protected void resetState() {
        jdbc.update("DELETE FROM outbox_events");
        jdbc.update("DELETE FROM order_status_history");
        jdbc.update("DELETE FROM order_items");
        jdbc.update("DELETE FROM orders");
        redis("FLUSHALL");
        RESTAURANT.reset();
        clock.reset();
    }

    // ---------------------------------------------------------------- danh tính

    /** Danh tính do Gateway gắn qua {@code X-User-Id} và {@code X-User-Roles}; {@link #anonymous()} không gắn header nào. */
    public record Identity(String userId, String roles) {

        public static Identity anonymous() {
            return new Identity(null, null);
        }

        void applyTo(HttpRequest.Builder builder) {
            if (userId != null) {
                builder.header("X-User-Id", userId);
            }
            if (roles != null) {
                builder.header("X-User-Roles", roles);
            }
        }
    }

    protected static Identity asCustomer(long id) {
        return new Identity(Long.toString(id), "CUSTOMER");
    }

    protected static Identity asMerchant(long id) {
        return new Identity(Long.toString(id), "MERCHANT");
    }

    protected static Identity anonymous() {
        return Identity.anonymous();
    }

    // ---------------------------------------------------------------- gọi service

    /** Phản hồi của service: mã HTTP, header và thân dạng byte. */
    public record Response(int status, HttpHeaders headers, byte[] body) {

        public String text() {
            return new String(body, StandardCharsets.UTF_8);
        }

        public JsonNode json() {
            return JSON.readTree(body);
        }

        public String header(String name) {
            return headers.firstValue(name).orElse(null);
        }
    }

    protected URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    protected Response send(HttpRequest request) {
        try {
            HttpResponse<byte[]> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofByteArray());
            return new Response(response.statusCode(), response.headers(), response.body());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /** Phương thức bất kỳ, không thân. Các cặp tên-giá trị header xen kẽ ở {@code headers}. */
    protected Response call(String method, String path, Identity who, String... headers) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri(path)).timeout(Duration.ofSeconds(30))
                .method(method, HttpRequest.BodyPublishers.noBody());
        who.applyTo(builder);
        addHeaders(builder, headers);
        return send(builder.build());
    }

    protected Response get(String path, Identity who) {
        return call("GET", path, who);
    }

    protected Response delete(String path, Identity who) {
        return call("DELETE", path, who);
    }

    /** Gửi JSON với phương thức cho trước; các cặp tên-giá trị header xen kẽ ở {@code headers}. */
    protected Response sendJson(String method, String path, Identity who, String json, String... headers) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri(path))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));
        who.applyTo(builder);
        addHeaders(builder, headers);
        return send(builder.build());
    }

    protected Response postJson(String path, Identity who, String json, String... headers) {
        return sendJson("POST", path, who, json, headers);
    }

    private static void addHeaders(HttpRequest.Builder builder, String... headers) {
        for (int i = 0; i + 1 < headers.length; i += 2) {
            builder.header(headers[i], headers[i + 1]);
        }
    }

    // ---------------------------------------------------------------- Redis

    /** Chạy {@code redis-cli} trong container Redis dùng chung; trả đầu ra đã cắt khoảng trắng hai đầu. */
    protected static String redis(String... args) {
        String[] command = new String[args.length + 1];
        command[0] = "redis-cli";
        System.arraycopy(args, 0, command, 1, args.length);
        try {
            ExecResult result = REDIS.execInContainer(command);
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
