package vn.giaodoan.restaurant.publicview;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.support.RedisTestSupport;
import vn.giaodoan.restaurant.support.RestaurantRequests.Multipart;
import vn.giaodoan.restaurant.support.StoreState;
import vn.giaodoan.restaurant.support.TestFiles;

/**
 * Story 4 kịch bản 4 (tính năng 007, Phase 5; mẫu D60 và {@code RedisDownTest} của 006): ghi ảnh và mô tả vẫn thành công
 * khi Redis treo. Redis dùng chung của test được tạm dừng bằng {@link RedisTestSupport#pause()} rồi {@code unpause()};
 * KHÔNG dừng Redis dev. Ngưỡng thời gian lấy đúng của 006: một thao tác ghi dưới 1 500 ms, một lượt đọc dưới 1 000 ms.
 *
 * <p>Hành vi của {@code PublicCacheInvalidator} khi Redis treo: lệnh script làm mất hiệu lực vượt thời hạn chờ 500 ms ở
 * phía service (một dòng {@code WARN}, người gọi không thấy lỗi), nhưng lệnh đã nằm trong kết nối nên Redis chạy nó khi
 * hoạt động lại. Vì vậy sau {@code unpause()} test chờ 1 giây (như 006) rồi kiểm: lần đọc chi tiết kế tiếp thấy dữ liệu
 * mới, và nếu khóa chi tiết có trong đệm thì đó là bản mới. Trạng thái khóa ngay sau {@code unpause()} được in ra để ghi
 * vào Kết quả.
 */
class RestaurantMediaRedisDownTest extends PublicWriteTestBase {

    private static final long MAX_WRITE_MILLIS = 1_500;
    private static final long MAX_READ_MILLIS = 1_000;

    private long id;
    private String detailKey;
    private final ListAppender<ILoggingEvent> serviceLog = new ListAppender<>();

    @BeforeEach
    void approvedRestaurantWithAWarmCache() {
        id = fixtures().restaurant(OWNER).name("Quán Redis treo").approval(ApprovalStatus.APPROVED)
                .operating(OperatingStatus.OPEN).create().restaurant().getId();
        detailKey = "restaurant:detail::" + id;
        JsonNode warm = detail();
        assertThat(warm.get("hasLogo").asBoolean()).isFalse();
        assertThat(RedisTestSupport.get(detailKey)).as("đệm đã nạp").startsWith("{\"v\":2,");
        serviceLog.start();
        serviceLogger().addAppender(serviceLog);
    }

    @AfterEach
    void restoreRedis() {
        serviceLogger().detachAppender(serviceLog);
        RedisTestSupport.unpause();
    }

    private static Logger serviceLogger() {
        return (Logger) LoggerFactory.getLogger("vn.giaodoan.restaurant");
    }

    private JsonNode detail() {
        Response response = get("/restaurants/" + id, Identity.anonymous());
        assertThat(response.status()).as(response.text()).isEqualTo(200);
        return response.json();
    }

    private List<String> warnings() {
        return List.copyOf(serviceLog.list).stream().filter(event -> event.getLevel().isGreaterOrEqual(Level.WARN))
                .map(ILoggingEvent::getFormattedMessage).toList();
    }

    private record Timed<T>(T value, long millis, List<String> warnings) {
    }

    private <T> Timed<T> timed(Supplier<T> action) {
        serviceLog.list.clear();
        long start = System.nanoTime();
        T value = action.get();
        long millis = Duration.ofNanos(System.nanoTime() - start).toMillis();
        return new Timed<>(value, millis, warnings());
    }

    /** Ghi khi Redis treo: {@code 200}, đúng một {@code WARN} của việc xóa đệm, không chậm quá ngưỡng của 006. */
    private void writeWhileRedisHangs(String name, Supplier<Response> write) {
        Timed<Response> result = timed(write);
        System.out.println("RestaurantMediaRedisDownTest ghi " + name + " = " + result.millis() + " ms, HTTP "
                + result.value().status() + ", WARN: " + result.warnings());

        assertThat(result.value().status()).as(result.value().text()).isEqualTo(200);
        assertThat(result.warnings()).as("%s: đúng một dòng WARN", name).hasSize(1);
        assertThat(result.warnings().get(0))
                .startsWith("Redis lỗi: thao tác=invalidate, khóa=restaurant:detail+menu, quán=" + id + ",")
                .doesNotContain("Mô tả khi Redis treo", ".jpg", ".png");
        assertThat(result.millis()).as("%s: một lượt chờ Redis", name).isLessThan(MAX_WRITE_MILLIS);
    }

    /** Đọc chi tiết khi Redis treo: lấy từ database, đúng một {@code WARN} của lượt đọc. */
    private JsonNode readWhileRedisHangs() {
        Timed<JsonNode> result = timed(this::detail);
        System.out.println("RestaurantMediaRedisDownTest đọc khi treo = " + result.millis() + " ms, WARN: "
                + result.warnings());

        assertThat(result.warnings()).as("đúng một dòng WARN cho lượt đọc").hasSize(1);
        assertThat(result.warnings().get(0)).startsWith("Redis lỗi: thao tác=read, khóa=restaurant:");
        assertThat(result.millis()).as("đọc: một lượt chờ Redis").isLessThan(MAX_READ_MILLIS);
        return result.value();
    }

    /** Sau khi Redis hoạt động lại: lần đọc kế tiếp thấy dữ liệu mới; khóa chi tiết (nếu có) là bản mới. */
    private JsonNode readAfterRedisIsBack(String expectedFragment) throws InterruptedException {
        RedisTestSupport.unpause();
        // Chờ Redis xử lý hết lệnh còn nằm trong kết nối từ lúc treo (như RedisDownTest của 006)
        Thread.sleep(1000);
        String keyRightAfterUnpause = RedisTestSupport.get(detailKey);
        System.out.println("RestaurantMediaRedisDownTest sau unpause: khóa chi tiết "
                + (keyRightAfterUnpause.isEmpty() ? "không còn" : "còn: " + keyRightAfterUnpause)
                + ", gen = " + RedisTestSupport.get("restaurant:gen::" + id));

        JsonNode fresh = detail();
        String cached = RedisTestSupport.get(detailKey);
        if (!cached.isEmpty()) {
            assertThat(cached).as("khóa chi tiết sau khi Redis trở lại là bản mới").contains(expectedFragment);
        }
        return fresh;
    }

    @Test
    void settingALogoSucceedsWhileRedisHangsAndTheNextReadIsFresh() throws Exception {
        long version = versionSeenBy(owner());
        RedisTestSupport.pause();

        writeWhileRedisHangs("logo", () -> putMultipart(ME + "/logo", owner(), new Multipart()
                .field("version", Long.toString(version)).file("image", "anh.jpg", "image/jpeg", TestFiles.jpeg())));

        assertThat(restaurantRow(id).get("logo_url")).as("cột đã ghi").isNotNull();
        assertThat(StoreState.restaurantImageFiles(dishImagesDir())).as("tệp đã ghi")
                .containsExactly((String) restaurantRow(id).get("logo_url"));
        assertThat(readWhileRedisHangs().get("hasLogo").asBoolean()).as("đọc từ database khi treo").isTrue();

        JsonNode fresh = readAfterRedisIsBack("\"hasLogo\":true");
        assertThat(fresh.get("hasLogo").asBoolean()).isTrue();
        assertThat(get("/restaurants/" + id + "/logo", Identity.anonymous()).body()).isEqualTo(TestFiles.jpeg());
    }

    @Test
    void settingADescriptionSucceedsWhileRedisHangsAndTheNextReadIsFresh() throws Exception {
        long version = versionSeenBy(owner());
        RedisTestSupport.pause();

        writeWhileRedisHangs("mô tả", () -> putJson(ME + "/description", owner(),
                json(Map.of("version", version, "description", "Mô tả khi Redis treo"))));

        assertThat(restaurantRow(id).get("description")).isEqualTo("Mô tả khi Redis treo");
        assertThat(readWhileRedisHangs().get("description").asString()).isEqualTo("Mô tả khi Redis treo");

        JsonNode fresh = readAfterRedisIsBack("khi Redis treo");
        assertThat(fresh.get("description").asString()).isEqualTo("Mô tả khi Redis treo");
    }
}
