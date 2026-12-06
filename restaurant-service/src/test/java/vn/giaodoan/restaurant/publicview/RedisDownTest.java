package vn.giaodoan.restaurant.publicview;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.springframework.test.annotation.DirtiesContext;
import vn.giaodoan.restaurant.menu.DishStatus;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.support.RedisTestSupport;

/**
 * Đường đọc khi Redis treo hoặc dừng hẳn (tính năng 006, FR-022, D47; Story 6 kịch bản 8). Lớp dùng <b>container Redis
 * riêng</b> với cổng host cố định (research.md D60) nên cổng không đổi sau khi dừng rồi bật lại, và không ảnh hưởng
 * container dùng chung. Mỗi ca đọc thành công trước (service đã nối được), xóa bản đệm vừa nạp rồi mới giả lỗi. Ngoại lệ
 * đã biết của FR-022 (service chưa từng nối được) không có test.
 */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class RedisDownTest extends PublicWriteTestBase {

    private static final RedisTestSupport.FixedPortRedis REDIS = RedisTestSupport.fixedPortRedis();

    /** Chủ của quán dùng cho các ca đọc; quán của các ca ghi (W01 đến W17) thuộc {@link #OWNER}. */
    private static final long READ_OWNER = 41;

    /**
     * Trỏ service vào container riêng. Không dùng {@code @DynamicPropertySource} ở lớp con: hàm của lớp cơ sở được chạy
     * sau nên giá trị của lớp cơ sở thắng. Bean {@link DynamicPropertyRegistrar} chạy sau mọi hàm đó nên thắng (test
     * kiểm lại cổng trước mỗi ca).
     */
    @TestConfiguration(proxyBeanMethods = false)
    static class DedicatedRedis {

        @Bean
        DynamicPropertyRegistrar dedicatedRedisProperties() {
            return registry -> {
                registry.add("spring.data.redis.host", REDIS::host);
                registry.add("spring.data.redis.port", REDIS::port);
            };
        }
    }

    @LocalManagementPort
    private int managementPort;

    @Autowired
    private Environment environment;

    private long id;
    private String detailPath;
    private String menuPath;
    private String detailKey;
    private String menuKey;

    private final ListAppender<ILoggingEvent> serviceLog = new ListAppender<>();

    @BeforeEach
    void restaurantAndConnectedService() throws InterruptedException {
        REDIS.restore();
        // Cấu hình của lớp này phải thắng cấu hình Redis dùng chung của lớp cơ sở
        assertThat(environment.getProperty("spring.data.redis.port", Integer.class)).isEqualTo(REDIS.port());
        id = fixtures().restaurant(READ_OWNER).name("Tên lúc làm ấm").approval(ApprovalStatus.APPROVED)
                .operating(OperatingStatus.OPEN).create().restaurant().getId();
        dishes().dish(id).name("Cơm tấm").price(40_000).status(DishStatus.APPROVED).create();
        detailPath = "/restaurants/" + id;
        menuPath = "/restaurants/" + id + "/menu";
        detailKey = "restaurant:detail::" + id;
        menuKey = "restaurant:menu::" + id;

        readUntilCached();
        // Service đang nối đúng container riêng: khóa có ở đó, không có ở container dùng chung
        assertThat(REDIS.keys("restaurant:*")).containsExactly(detailKey, menuKey);
        assertThat(RedisTestSupport.keys("restaurant:*")).isEmpty();
        REDIS.del(detailKey, menuKey);
        assertThat(REDIS.keys("restaurant:*")).isEmpty();
        // Dữ liệu đổi sau khi làm ấm: câu trả lời đúng chỉ có thể đến từ database
        jdbc.update("UPDATE restaurants SET name = 'Tên mới' WHERE id = ?", id);
        jdbc.update("UPDATE dishes SET price = 45000 WHERE restaurant_id = ?", id);

        serviceLog.start();
        serviceLogger().addAppender(serviceLog);
    }

    @AfterEach
    void restoreRedis() {
        serviceLogger().detachAppender(serviceLog);
        REDIS.restore();
    }

    private static Logger serviceLogger() {
        return (Logger) LoggerFactory.getLogger("vn.giaodoan.restaurant");
    }

    /** Đọc cho tới khi cả hai khóa được nạp (sau khi bật lại Redis, service cần một lúc để nối lại). */
    private void readUntilCached() throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(60).toNanos();
        while (true) {
            assertThat(get(detailPath, Identity.anonymous()).status()).isEqualTo(200);
            assertThat(get(menuPath, Identity.anonymous()).status()).isEqualTo(200);
            if (REDIS.keys("restaurant:*").size() == 2) {
                return;
            }
            assertThat(System.nanoTime()).as("service nối lại Redis trong 60 giây").isLessThan(deadline);
            Thread.sleep(200);
        }
    }

    /** Một lượt đọc: trả dữ liệu đúng, ghi đúng một dòng WARN; trả thời gian tính bằng mili giây. */
    private long readOnce(String state, String path, String expected) {
        serviceLog.list.clear();
        long start = System.nanoTime();
        Response response = get(path, Identity.anonymous());
        long millis = Duration.ofNanos(System.nanoTime() - start).toMillis();
        List<String> warnings = List.copyOf(serviceLog.list).stream()
                .filter(event -> event.getLevel().isGreaterOrEqual(Level.WARN))
                .map(ILoggingEvent::getFormattedMessage)
                .toList();
        System.out.println("RedisDownTest " + state + " " + path + " = " + millis + " ms, WARN: " + warnings);

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.text()).contains(expected);
        assertThat(warnings).as("đúng một dòng WARN cho một lượt đọc").hasSize(1);
        assertThat(warnings.get(0)).startsWith("Redis lỗi: thao tác=read, khóa=restaurant:")
                .contains("quán=" + id + ",")
                .doesNotContain("Tên mới", "45000");
        return millis;
    }

    private void assertHealthIsUp() throws IOException, InterruptedException {
        HttpResponse<String> health = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + managementPort + "/actuator/health"))
                        .timeout(Duration.ofSeconds(10)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(health.statusCode()).isEqualTo(200);
        assertThat(health.body()).contains("\"status\":\"UP\"");
    }

    @Test
    void whileRedisHangsAReadWaitsOnceAndDoesNotRefill() throws Exception {
        REDIS.pause();

        long detail = readOnce("treo", detailPath, "Tên mới");
        long menu = readOnce("treo", menuPath, "45000");

        assertThat(detail).as("chi tiết: một lần chờ 500 ms").isLessThan(1000);
        assertThat(menu).as("thực đơn: một lần chờ 500 ms").isLessThan(1000);
        assertHealthIsUp();

        REDIS.unpause();
        // Chờ Redis xử lý hết lệnh còn nằm trong kết nối từ lúc treo
        Thread.sleep(1000);
        assertThat(REDIS.keys("restaurant:*")).as("không nạp lại sau lỗi").isEmpty();
    }

    @Test
    void whileRedisIsStoppedAReadDoesNotWaitAndTheServiceRecovers() throws Exception {
        REDIS.stop();

        long detail = readOnce("dừng hẳn", detailPath, "Tên mới");
        long menu = readOnce("dừng hẳn", menuPath, "45000");

        assertThat(detail).as("chi tiết: lệnh bị từ chối ngay").isLessThan(500);
        assertThat(menu).as("thực đơn: lệnh bị từ chối ngay").isLessThan(500);
        assertHealthIsUp();

        // Bật lại cùng cổng: service tự nối lại, dữ liệu đúng và được đệm trở lại
        REDIS.restore();
        assertThat(REDIS.keys("restaurant:*")).isEmpty();
        readUntilCached();
        assertThat(REDIS.get(detailKey)).contains("Tên mới");
        assertThat(REDIS.get(menuKey)).contains("45000");
    }

    // ===== danh sách loại hình khi Redis treo hoặc dừng (Story 3 kịch bản 4, T105) =====

    private static final String CUISINE_KEY = "cuisine-types::all";

    /**
     * Một lượt đọc {@code GET /cuisine-types} trong lúc Redis lỗi: trả đúng dữ liệu của database (11 loại vì một loại đã
     * ngừng dùng), ghi đúng một dòng WARN không có nội dung đệm; trả thời gian tính bằng mili giây.
     */
    private long readCuisineTypesOnce(String state) {
        serviceLog.list.clear();
        long start = System.nanoTime();
        Response response = get("/cuisine-types", Identity.anonymous());
        long millis = Duration.ofNanos(System.nanoTime() - start).toMillis();
        List<String> warnings = List.copyOf(serviceLog.list).stream()
                .filter(event -> event.getLevel().isGreaterOrEqual(Level.WARN))
                .map(ILoggingEvent::getFormattedMessage)
                .toList();
        System.out.println("RedisDownTest " + state + " /cuisine-types = " + millis + " ms, WARN: " + warnings);

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.json()).as("dữ liệu đúng từ database").hasSize(11);
        assertThat(response.text()).doesNotContain("mon-chay");
        assertThat(warnings).as("đúng một dòng WARN cho một lượt đọc").hasSize(1);
        assertThat(warnings.get(0)).startsWith("Redis lỗi: thao tác=read, khóa=cuisine-types, quán=-, lỗi=")
                .doesNotContain("{\"v\":1", "Cơm", "/icons/");
        return millis;
    }

    /** Đọc làm ấm rồi xóa khóa, để sau đó chỉ database mới trả được dữ liệu; đổi một loại thành ngừng dùng. */
    private void warmThenDropCuisineKeyAndDeactivateOneType() {
        assertThat(get("/cuisine-types", Identity.anonymous()).json()).hasSize(12);
        assertThat(REDIS.keys("cuisine-types::*")).containsExactly(CUISINE_KEY);
        REDIS.del(CUISINE_KEY);
        assertThat(REDIS.keys("cuisine-types::*")).isEmpty();
        jdbc.update("UPDATE cuisine_types SET is_active = FALSE WHERE slug = 'mon-chay'");
    }

    @Test
    void cuisineTypesWhileRedisHangsWaitOnceAndDoNotRefill() throws Exception {
        warmThenDropCuisineKeyAndDeactivateOneType();
        try {
            REDIS.pause();

            long millis = readCuisineTypesOnce("treo");

            assertThat(millis).as("một lần chờ 500 ms").isLessThan(1000);
            assertHealthIsUp();
            REDIS.unpause();
            Thread.sleep(1000);
            assertThat(REDIS.keys("cuisine-types::*")).as("không nạp lại sau lỗi").isEmpty();
        } finally {
            jdbc.update("UPDATE cuisine_types SET is_active = TRUE WHERE slug = 'mon-chay'");
        }
    }

    @Test
    void cuisineTypesWhileRedisIsStoppedDoNotWaitAndTheCacheComesBack() throws Exception {
        warmThenDropCuisineKeyAndDeactivateOneType();
        try {
            REDIS.stop();

            long millis = readCuisineTypesOnce("dừng hẳn");

            assertThat(millis).as("lệnh bị từ chối ngay").isLessThan(500);
            assertHealthIsUp();

            REDIS.restore();
            assertThat(REDIS.keys("cuisine-types::*")).isEmpty();
        } finally {
            jdbc.update("UPDATE cuisine_types SET is_active = TRUE WHERE slug = 'mon-chay'");
        }
        // Bật lại cùng cổng: service tự nối lại và đệm lại danh sách
        long deadline = System.nanoTime() + Duration.ofSeconds(60).toNanos();
        while (REDIS.keys("cuisine-types::*").isEmpty()) {
            assertThat(get("/cuisine-types", Identity.anonymous()).status()).isEqualTo(200);
            assertThat(System.nanoTime()).as("service nối lại Redis trong 60 giây").isLessThan(deadline);
            Thread.sleep(200);
        }
        assertThat(REDIS.get(CUISINE_KEY)).startsWith("{\"v\":1,\"data\":[");
    }

    // ===== ghi khi Redis treo hoặc dừng (Story 6 kịch bản 9, SC-008, ở mức restaurant-service) =====

    /** Phản hồi rút gọn để so sánh hai lần chạy: mã HTTP và tên các trường ở tầng đầu. */
    private static String shape(Response response) {
        if (response.body().length == 0) {
            return response.status() + " (không thân)";
        }
        JsonNode json = response.json();
        return response.status() + " " + (json.isObject() ? new java.util.TreeSet<>(json.propertyNames()) : "mảng");
    }

    /**
     * Chạy đủ mười bảy thao tác ghi với Redis đang ở trạng thái đã đặt: thao tác nào cũng thành công với phản hồi như khi
     * Redis chạy, mất một lượt chờ Redis (tối đa) và ghi đúng một dòng WARN không chứa nội dung đệm hay dữ liệu cá nhân.
     */
    private void runEveryWrite(String state, long maxMillisPerWrite, Map<Integer, String> healthyShapes) {
        Seed seed = seedAll();
        List<String> sensitive = List.of("Quán đổi tên", "Quán thử", "Phở", "0912 345 678", "0901", "99 Lê Lợi",
                "Món vi phạm", "Hồ sơ chưa đạt", "{\"v\":1");
        long total = 0;
        for (int operation = 1; operation <= 17; operation++) {
            serviceLog.list.clear();
            long start = System.nanoTime();
            Response response = run(operation, seed);
            long millis = Duration.ofNanos(System.nanoTime() - start).toMillis();
            total += millis;
            List<String> warnings = List.copyOf(serviceLog.list).stream()
                    .filter(event -> event.getLevel().isGreaterOrEqual(Level.WARN))
                    .map(ILoggingEvent::getFormattedMessage).toList();
            System.out.println("RedisDownTest ghi " + state + " W" + String.format("%02d", operation) + " = " + millis
                    + " ms, HTTP " + response.status() + ", WARN: " + warnings);

            assertThat(response.status()).as("W%02d: %s", operation, response.text()).isEqualTo(expectedStatus(operation));
            assertThat(warnings).as("W%02d: đúng một dòng WARN", operation).hasSize(1);
            assertThat(warnings.get(0)).startsWith("Redis lỗi: thao tác=invalidate, khóa=restaurant:detail+menu, quán="
                    + affectedRestaurant(operation, seed) + ",").doesNotContain(sensitive.toArray(String[]::new));
            assertThat(millis).as("W%02d: một lượt chờ Redis", operation).isLessThan(maxMillisPerWrite);
            if (healthyShapes != null) {
                assertThat(shape(response)).as("W%02d: phản hồi như khi Redis chạy", operation)
                        .isEqualTo(healthyShapes.get(operation));
            }
        }
        System.out.println("RedisDownTest ghi " + state + " tổng 17 thao tác = " + total + " ms");
        // Mọi thay đổi đã vào database
        assertThat(dishRow(seed.dishEdit()).get("approval_status")).isEqualTo("PENDING");
        assertThat(((Number) dishRow(seed.dishPrice()).get("price")).longValue()).isEqualTo(70_000);
        assertThat(dishRow(seed.dishAvailability()).get("is_available")).isEqualTo(false);
        assertThat(dishRow(seed.dishDelete()).get("deleted_at")).isNotNull();
        assertThat(restaurantRow(seed.restaurant()).get("name")).isEqualTo("Quán đổi tên");
        assertThat(restaurantRow(seed.restaurant()).get("operating_status")).isEqualTo("PAUSED");
        assertThat(restaurantRow(seed.restaurantToApprove()).get("approval_status")).isEqualTo("APPROVED");
        assertThat(restaurantRow(seed.restaurantToReject()).get("approval_status")).isEqualTo("REJECTED");
    }

    /** Phản hồi của mười bảy thao tác khi Redis chạy bình thường, trên một bộ dữ liệu riêng. */
    private Map<Integer, String> healthyShapes() {
        Seed seed = seedAll();
        Map<Integer, String> shapes = new java.util.LinkedHashMap<>();
        for (int operation = 1; operation <= 17; operation++) {
            Response response = run(operation, seed);
            assertThat(response.status()).as("W%02d khi Redis chạy", operation).isEqualTo(expectedStatus(operation));
            shapes.put(operation, shape(response));
        }
        cleanData();
        REDIS.flushAll();
        return shapes;
    }

    @Test
    void everyWriteSucceedsWhileRedisHangs() throws Exception {
        // Dữ liệu của lượt chạy so sánh bị xóa trước khi dựng lại quán đọc của BeforeEach
        Map<Integer, String> healthy = healthyShapes();
        restaurantAndConnectedService();

        REDIS.pause();
        runEveryWrite("treo", 1_500, healthy);
        assertHealthIsUp();
        REDIS.unpause();
        Thread.sleep(1000);
    }

    @Test
    void everyWriteSucceedsWhileRedisIsStopped() throws Exception {
        Map<Integer, String> healthy = healthyShapes();
        restaurantAndConnectedService();

        REDIS.stop();
        runEveryWrite("dừng hẳn", 1_500, healthy);
        assertHealthIsUp();
    }
}
