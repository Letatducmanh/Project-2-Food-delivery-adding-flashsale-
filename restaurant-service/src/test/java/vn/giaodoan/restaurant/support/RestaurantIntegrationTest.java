package vn.giaodoan.restaurant.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Comparator;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vn.giaodoan.restaurant.cuisine.CuisineTypeRepository;
import vn.giaodoan.restaurant.document.RestaurantDocumentRepository;
import vn.giaodoan.restaurant.outbox.OutboxEventRepository;
import vn.giaodoan.restaurant.restaurant.RestaurantCuisineRepository;
import vn.giaodoan.restaurant.restaurant.RestaurantRepository;

/**
 * Lớp cơ sở cho test tích hợp: khởi động service thật ({@code RANDOM_PORT}, Tomcat thật nên giới hạn multipart được áp)
 * và gọi bằng client HTTP thật {@link java.net.http.HttpClient} của JDK (đã dùng ở {@code identity-service}, không thêm
 * dependency, không dùng RestTemplate hay WebClient). MockMvc không đi qua bộ phân tích multipart nên không dùng cho
 * test tích hợp. PostgreSQL 16 thật qua Testcontainers (dùng chung cả JVM test, Ryuk dọn khi thoát) chạy Flyway V1, V2
 * thật; cần Docker đang chạy.
 *
 * <p>Kho tệp là một thư mục tạm dùng chung cả JVM (đặt vào {@code app.documents.dir}); nội dung bị xóa trước mỗi test.
 * Dùng thư mục chung thay vì {@code @TempDir} từng lớp để mọi lớp test dùng lại cùng một ngữ cảnh Spring thay vì dựng
 * ngữ cảnh mới cho mỗi lớp. Các test gọi service bằng header {@code X-User-Id} và {@code X-User-Roles} như Gateway gắn.
 *
 * <p>Kho ảnh món (tính năng 005) là một thư mục tạm thứ hai đặt vào {@code app.dish-images.dir}, tách khỏi kho giấy tờ.
 *
 * <p>Trước mỗi test, dữ liệu của test trước bị xóa: {@code outbox_events}, {@code dishes}, {@code menu_categories},
 * {@code restaurant_documents}, {@code restaurant_cuisines}, {@code restaurants} (không đụng {@code cuisine_types} do V2
 * nạp) và nội dung hai kho tệp.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "management.server.port=0")
@ActiveProfiles("test")
public abstract class RestaurantIntegrationTest {

    /** Phân tích JSON trong test (Jackson 3, gói {@code tools.jackson}). */
    protected static final JsonMapper JSON = JsonMapper.builder().build();

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16");
    private static final Path DOCUMENTS_DIR = createTempDir("restaurant-test-documents-");
    /** Kho ảnh món (tính năng 005): thư mục tạm riêng, tách khỏi kho giấy tờ như ở service thật. */
    private static final Path DISH_IMAGES_DIR = createTempDir("restaurant-test-images-");
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void infrastructure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("app.documents.dir", () -> DOCUMENTS_DIR.toString());
        registry.add("app.dish-images.dir", () -> DISH_IMAGES_DIR.toString());
        RedisTestSupport.register(registry);
    }

    @LocalServerPort
    protected int port;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected RestaurantRepository restaurantRepository;

    @Autowired
    protected RestaurantCuisineRepository restaurantCuisineRepository;

    @Autowired
    protected RestaurantDocumentRepository restaurantDocumentRepository;

    @Autowired
    protected CuisineTypeRepository cuisineTypeRepository;

    @Autowired
    protected OutboxEventRepository outboxEventRepository;

    /** Thư mục kho tệp mà service đang dùng trong test. */
    protected static Path documentsDir() {
        return DOCUMENTS_DIR;
    }

    /** Thư mục kho ảnh món mà service đang dùng trong test (tính năng 005). */
    protected static Path dishImagesDir() {
        return DISH_IMAGES_DIR;
    }

    /** Tạo trực tiếp nhà hàng và giấy tờ ở trạng thái bất kỳ bằng repository (xem {@link RestaurantFixtures}). */
    protected RestaurantFixtures fixtures() {
        return new RestaurantFixtures(restaurantRepository, restaurantCuisineRepository, restaurantDocumentRepository,
                DOCUMENTS_DIR);
    }

    /** Danh tính do Gateway gắn qua {@code X-User-Id} và {@code X-User-Roles}; {@code anonymous()} không gắn header nào. */
    public record Identity(Long userId, String roles) {

        public static Identity merchant(long userId) {
            return new Identity(userId, "MERCHANT");
        }

        public static Identity admin(long userId) {
            return new Identity(userId, "ADMIN");
        }

        public static Identity customer(long userId) {
            return new Identity(userId, "CUSTOMER");
        }

        public static Identity anonymous() {
            return new Identity(null, null);
        }

        void applyTo(HttpRequest.Builder builder) {
            if (userId != null) {
                builder.header("X-User-Id", userId.toString());
            }
            if (roles != null) {
                builder.header("X-User-Roles", roles);
            }
        }
    }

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

    /** Gửi yêu cầu đã dựng và đọc trọn thân phản hồi. */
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

    protected Response get(String path, Identity who) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri(path)).timeout(Duration.ofSeconds(30)).GET();
        who.applyTo(builder);
        return send(builder.build());
    }

    /** {@code GET} kèm header phụ (ví dụ {@code If-None-Match}), cặp tên-giá trị xen kẽ. */
    protected Response getWith(String path, Identity who, String... headerNameValuePairs) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri(path)).timeout(Duration.ofSeconds(30)).GET();
        who.applyTo(builder);
        for (int i = 0; i + 1 < headerNameValuePairs.length; i += 2) {
            builder.header(headerNameValuePairs[i], headerNameValuePairs[i + 1]);
        }
        return send(builder.build());
    }

    /** Gửi phương thức bất kỳ không thân (ví dụ {@code DELETE}, {@code HEAD}). */
    protected Response call(String method, String path, Identity who) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri(path)).timeout(Duration.ofSeconds(30))
                .method(method, HttpRequest.BodyPublishers.noBody());
        who.applyTo(builder);
        return send(builder.build());
    }

    protected Response delete(String path, Identity who) {
        return call("DELETE", path, who);
    }

    protected Response postJson(String path, Identity who, String json) {
        return sendJson("POST", path, who, json);
    }

    protected Response putJson(String path, Identity who, String json) {
        return sendJson("PUT", path, who, json);
    }

    /** Gửi yêu cầu không thân (ví dụ duyệt hồ sơ). */
    protected Response post(String path, Identity who) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri(path)).timeout(Duration.ofSeconds(30))
                .POST(HttpRequest.BodyPublishers.noBody());
        who.applyTo(builder);
        return send(builder.build());
    }

    /** Gửi {@code multipart/form-data} do {@link RestaurantRequests.Multipart} dựng (có {@code Content-Length}). */
    protected Response postMultipart(String path, Identity who, RestaurantRequests.Multipart body) {
        return send(multipartRequest(path, who, body, false));
    }

    /** Gửi {@code PUT multipart/form-data} (sửa món, tính năng 005; có {@code Content-Length}). */
    protected Response putMultipart(String path, Identity who, RestaurantRequests.Multipart body) {
        return send(multipartRequest("PUT", path, who, body, false));
    }

    /** Dựng yêu cầu multipart; {@code chunked = true} thì tải theo luồng, không có {@code Content-Length}. */
    protected HttpRequest multipartRequest(String path, Identity who, RestaurantRequests.Multipart body,
            boolean chunked) {
        return multipartRequest("POST", path, who, body, chunked);
    }

    /** Như trên với phương thức tùy chọn ({@code POST} hoặc {@code PUT}). */
    protected HttpRequest multipartRequest(String method, String path, Identity who,
            RestaurantRequests.Multipart body, boolean chunked) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri(path))
                .timeout(Duration.ofSeconds(120))
                .header("Content-Type", body.contentType())
                .method(method, chunked ? body.chunkedPublisher() : body.publisher());
        who.applyTo(builder);
        return builder.build();
    }

    private Response sendJson(String method, String path, Identity who, String json) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri(path))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));
        who.applyTo(builder);
        return send(builder.build());
    }

    @BeforeEach
    protected void cleanData() {
        jdbc.update("DELETE FROM outbox_events");
        jdbc.update("DELETE FROM dishes");
        jdbc.update("DELETE FROM menu_categories");
        jdbc.update("DELETE FROM restaurant_documents");
        jdbc.update("DELETE FROM restaurant_cuisines");
        jdbc.update("DELETE FROM restaurants");
        emptyDir(DOCUMENTS_DIR);
        emptyDir(DISH_IMAGES_DIR);
        // Đệm Redis (tính năng 006): gỡ tạm dừng còn sót của test trước rồi xóa mọi khóa
        RedisTestSupport.unpause();
        RedisTestSupport.flushAll();
    }

    private static void emptyDir(Path dir) {
        try (Stream<Path> files = Files.walk(dir)) {
            files.sorted(Comparator.reverseOrder())
                    .filter(path -> !path.equals(dir))
                    .forEach(path -> {
                        try {
                            Files.delete(path);
                        } catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Path createTempDir(String prefix) {
        try {
            Path dir = Files.createTempDirectory(prefix);
            Runtime.getRuntime().addShutdownHook(new Thread(() -> deleteQuietly(dir)));
            return dir;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void deleteQuietly(Path dir) {
        try (Stream<Path> files = Files.walk(dir)) {
            files.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
        } catch (IOException | RuntimeException ignored) {
            // dọn tạm khi thoát: bỏ qua lỗi
        }
    }
}
