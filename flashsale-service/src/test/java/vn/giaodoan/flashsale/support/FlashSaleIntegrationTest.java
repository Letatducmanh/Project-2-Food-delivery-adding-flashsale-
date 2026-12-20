package vn.giaodoan.flashsale.support;

import java.util.ArrayList;
import java.util.List;

import com.github.dockerjava.api.DockerClient;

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
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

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
 * <p>Lớp này chỉ nêu điểm gắn chung (PostgreSQL, Redis, đồng hồ, dọn trạng thái) và KHÔNG tham chiếu lớp của Phase sau: máy
 * chủ giả restaurant-service được nối ở tasks.md T035 (thêm vào lớp này hoặc một lớp con).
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

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected StringRedisTemplate redis;

    @Autowired
    protected MutableClock clock;

    @BeforeEach
    protected void resetState() {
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

    /** Mã các khóa {@code fs:*} hiện có trong Redis (sắp tăng dần), để khẳng định "chưa ghi gì". */
    protected List<String> fsKeys() {
        List<String> keys = new ArrayList<>(redis.keys("fs:*"));
        keys.sort(String::compareTo);
        return keys;
    }
}
