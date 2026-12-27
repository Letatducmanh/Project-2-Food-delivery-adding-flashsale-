package vn.giaodoan.flashsale.support;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.github.dockerjava.api.DockerClient;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.json.JsonMapper;
import vn.giaodoan.flashsale.redis.FlashSaleKeys;
import vn.giaodoan.flashsale.redis.FlashSaleRedisLoader;

/**
 * Lớp cơ sở cho test tích hợp của flashsale-service (tasks.md T011; research.md D202): khởi động service thật
 * ({@code RANDOM_PORT}, cổng quản trị ngẫu nhiên) với PostgreSQL 16 và Redis 8 THẬT qua Testcontainers, dùng chung cả JVM
 * test (Ryuk dọn khi thoát); cần Docker đang chạy. Flyway chạy {@code database/flashsale-service/V1__init_schema.sql}.
 * Gọi API bằng {@code MockMvc} (đã cấu hình sẵn).
 *
 * <p>Đồng hồ của service là {@link MutableClock} (bean {@code @Primary}); trước mỗi test đồng hồ trở lại giờ thật, các bảng
 * của service bị xóa và Redis bị xóa sạch. Bộ lập lịch tắt (profile test): test gọi {@code LifecycleService.runOnce}
 * trực tiếp.
 *
 * <p><b>Test "Redis chết"</b> dùng {@link #pauseRedis()} và {@link #unpauseRedis()} (pause/unpause container, giữ nguyên
 * cổng ánh xạ). KHÔNG stop/start: cổng ánh xạ đổi nên Lettuce không nối lại. {@code @AfterEach} luôn gọi
 * {@link #unpauseRedis()}.
 *
 * <p>restaurant-service là {@link FakeRestaurantServer} (tasks.md T035, research.md D202), nối qua
 * {@code spring.cloud.discovery.client.simple.instances} như {@code OrderIntegrationTest}; Eureka tắt ở profile test.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "management.server.port=0")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(FlashSaleIntegrationTest.TestClockConfig.class)
public abstract class FlashSaleIntegrationTest {

    // max_connections 300 (mặc định 100): mỗi ngữ cảnh Spring có pool Hikari riêng và các ngữ cảnh khác nhau về thuộc tính
    // được giữ lại cả JVM; hơn chục ngữ cảnh thì mặc định 100 hết ("too many clients already")
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16")
            .withCommand("postgres", "-c", "max_connections=300");
    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:8")).withExposedPorts(6379);

    /** restaurant-service giả (T035), dùng chung cả JVM test; nối qua {@code spring.cloud.discovery.client.simple.instances}. */
    protected static final FakeRestaurantServer RESTAURANT = FakeRestaurantServer.shared();

    static {
        POSTGRES.start();
        REDIS.start();
        warmUpRedisClient();
    }

    /**
     * Mở một kết nối riêng với giới hạn chờ dài rồi đóng: kết nối ĐẦU TIÊN của JVM mất khoảng 0,8 đến 1,3 giây (nạp lớp
     * Lettuce và Netty), vượt 500 ms của {@code spring.data.redis.timeout} nên ca đầu của lớp đầu thỉnh thoảng lỗi
     * {@code RedisConnectionFailureException}. Cấu hình Redis của service không đổi.
     */
    private static void warmUpRedisClient() {
        LettuceConnectionFactory factory = new LettuceConnectionFactory(
                new RedisStandaloneConfiguration(REDIS.getHost(), REDIS.getMappedPort(6379)),
                LettuceClientConfiguration.builder().commandTimeout(Duration.ofSeconds(30)).build());
        factory.afterPropertiesSet();
        factory.start();
        try (RedisConnection connection = factory.getConnection()) {
            connection.ping();
        } finally {
            factory.destroy();
        }
    }

    /** Địa chỉ PostgreSQL thật, cho test đặt {@code TcpRelay} giữa service và cơ sở dữ liệu (tính năng 015). */
    protected static String postgresJdbcUrl() {
        return POSTGRES.getJdbcUrl();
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

    @LocalManagementPort
    protected int managementPort;

    /** Phân tích và dựng JSON trong test (Jackson 3, gói {@code tools.jackson}). */
    protected static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected StringRedisTemplate redis;

    @Autowired
    protected MutableClock clock;

    /** Mạch của lời gọi order-lookup dùng chung cả ngữ cảnh: đặt lại trước mỗi test để lỗi giả không làm mạch mở lây sang test khác. */
    @Autowired
    private CircuitBreakerRegistry circuitBreakers;

    /** Dữ liệu mẫu ghi thẳng bằng JDBC; tạo lại sau mỗi lần {@link #resetState()}. */
    protected FlashSaleFixtures fixtures;

    @BeforeEach
    protected void resetState() {
        fixtures = new FlashSaleFixtures(jdbc);
        RESTAURANT.reset();
        circuitBreakers.getAllCircuitBreakers().forEach(CircuitBreaker::reset);
        unpauseRedis();
        jdbc.update("DELETE FROM flash_sale_reconciliations");
        jdbc.update("DELETE FROM flash_sale_reservations");
        jdbc.update("DELETE FROM flash_sale_items");
        jdbc.update("DELETE FROM outbox_events");
        jdbc.update("DELETE FROM processed_events");
        jdbc.update("DELETE FROM flash_sale_sessions");
        redis.getConnectionFactory().getConnection().serverCommands().flushAll();
        clock.reset();
    }

    @AfterEach
    protected void alwaysUnpauseRedis() {
        unpauseRedis();
    }

    // ---------------------------------------------------------------- danh tính và thân yêu cầu

    /** Gắn danh tính Admin như Gateway ({@code X-User-Id}, {@code X-User-Roles}). */
    protected static MockHttpServletRequestBuilder asAdmin(MockHttpServletRequestBuilder request) {
        return request.header("X-User-Id", "1").header("X-User-Roles", "ADMIN");
    }

    /** Gắn danh tính khách {@code userId}. */
    protected static MockHttpServletRequestBuilder asCustomer(long userId, MockHttpServletRequestBuilder request) {
        return request.header("X-User-Id", Long.toString(userId)).header("X-User-Roles", "CUSTOMER");
    }

    /** Gắn danh tính Merchant {@code userId}. */
    protected static MockHttpServletRequestBuilder asMerchant(long userId, MockHttpServletRequestBuilder request) {
        return request.header("X-User-Id", Long.toString(userId)).header("X-User-Roles", "MERCHANT");
    }

    /** Thân JSON từ các cặp tên, giá trị (giá trị {@code null} được ghi là {@code null}). */
    protected static String body(Object... pairs) {
        java.util.Map<String, Object> map = new java.util.LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((String) pairs[i], pairs[i + 1]);
        }
        return JSON.writeValueAsString(map);
    }

    protected static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String content) {
        return request.contentType(MediaType.APPLICATION_JSON).content(content);
    }

    // ---------------------------------------------------------------- phiên đang bán (tính năng 014)

    /** Hạn sống khóa sau giờ kết thúc, đúng mặc định {@code app.flashsale.lifecycle.key-ttl-after-end}. */
    private static final Duration KEY_TTL_AFTER_END = Duration.ofDays(1);

    @Autowired
    protected FlashSaleRedisLoader redisLoader;

    /** Phiên {@code ACTIVE} đang trong khung giờ, đã nạp {@code fs:session} bằng script nạp thật của 013. */
    protected record ActiveSession(long id, Instant startAt, Instant endAt) {
    }

    /** Tham chiếu tới một phiên do test tự tạo, để dùng {@link #loadedItem} (tính năng 015). */
    protected static ActiveSession sessionRef(long id, Instant startAt, Instant endAt) {
        return new ActiveSession(id, startAt, endAt);
    }

    /** Tạo phiên {@code ACTIVE} (bắt đầu một giờ trước, kết thúc một giờ sau) và nạp khóa phiên. Mỗi test tối đa một. */
    protected ActiveSession activeSession() {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        Instant startAt = now.minus(Duration.ofHours(1));
        Instant endAt = now.plus(Duration.ofHours(1));
        long id = fixtures.insertSession("Flash Sale trưa", startAt, endAt, "ACTIVE");
        redisLoader.loadSession(id, Map.of("name", "Flash Sale trưa", "startAt", Long.toString(startAt.toEpochMilli()),
                "endAt", Long.toString(endAt.toEpochMilli())), FlashSaleKeys.expireAtMillis(endAt, KEY_TTL_AFTER_END));
        return new ActiveSession(id, startAt, endAt);
    }

    /** Thêm món {@code APPROVED} vào phiên và nạp {@code fs:item}, {@code fs:stock} bằng script nạp thật của 013. */
    protected long loadedItem(ActiveSession session, long dishId, int totalQuantity, int maxPerCustomer,
            String dishImageUrl) {
        long itemId = fixtures.insertApprovedItem(session.id(), dishId, totalQuantity, maxPerCustomer, dishImageUrl);
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("sessionId", Long.toString(session.id()));
        fields.put("dishId", Long.toString(dishId));
        fields.put("dishName", "Món " + dishId);
        fields.put("restaurantId", "144");
        fields.put("salePrice", "30000");
        fields.put("originalPrice", "50000");
        fields.put("totalQuantity", Integer.toString(totalQuantity));
        fields.put("maxPerCustomer", Integer.toString(maxPerCustomer));
        fields.put("status", "APPROVED");
        redisLoader.loadItem(itemId, fields, totalQuantity,
                FlashSaleKeys.expireAtMillis(session.endAt(), KEY_TTL_AFTER_END));
        return itemId;
    }

    /** Ảnh chụp mọi thứ đường mua được phép đổi của một món, để so trước và sau. */
    protected record SaleState(String stock, Set<String> buyers, Long itemExpireAt, Long stockExpireAt,
            Long buyersExpireAt, int soldQuantity, int reservations, int outboxRows) {
    }

    protected SaleState saleState(long itemId) {
        return new SaleState(redis.opsForValue().get(FlashSaleKeys.stock(itemId)),
                redis.opsForSet().members(FlashSaleKeys.buyers(itemId)),
                expireTimeMillis(FlashSaleKeys.item(itemId)), expireTimeMillis(FlashSaleKeys.stock(itemId)),
                expireTimeMillis(FlashSaleKeys.buyers(itemId)), fixtures.soldQuantity(itemId),
                fixtures.reservationCount(itemId), fixtures.outboxCount());
    }

    // ---------------------------------------------------------------- Redis chết

    /** Tạm dừng container Redis dùng chung (giữ cổng ánh xạ). Lệnh tới Redis sẽ hết hạn chờ 500 ms. */
    protected static void pauseRedis() {
        DockerClient docker = DockerClientFactory.instance().client();
        if (!isRedisPaused(docker)) {
            docker.pauseContainerCmd(REDIS.getContainerId()).exec();
        }
    }

    /** Bỏ tạm dừng; an toàn khi container chưa bị tạm dừng. */
    protected static void unpauseRedis() {
        DockerClient docker = DockerClientFactory.instance().client();
        if (isRedisPaused(docker)) {
            docker.unpauseContainerCmd(REDIS.getContainerId()).exec();
        }
    }

    private static boolean isRedisPaused(DockerClient docker) {
        return Boolean.TRUE.equals(docker.inspectContainerCmd(REDIS.getContainerId()).exec().getState().getPaused());
    }

    /** Thời điểm hết hạn TUYỆT ĐỐI của khóa (lệnh {@code PEXPIRETIME}, mili giây epoch); {@code -1} nếu không hết hạn, {@code -2} nếu không có khóa. */
    protected Long expireTimeMillis(String key) {
        // Lettuce không có lệnh PEXPIRETIME trong CommandType nên gọi qua EVAL
        return redis.execute(new org.springframework.data.redis.core.script.DefaultRedisScript<>(
                "return redis.call('PEXPIRETIME', KEYS[1])", Long.class), java.util.List.of(key));
    }

    /** Mã các khóa {@code fs:*} hiện có trong Redis (sắp tăng dần), để khẳng định "chưa ghi gì". */
    protected List<String> fsKeys() {
        List<String> keys = new ArrayList<>(redis.keys("fs:*"));
        keys.sort(String::compareTo);
        return keys;
    }
}
