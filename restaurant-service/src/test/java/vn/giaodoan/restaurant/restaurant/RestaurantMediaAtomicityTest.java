package vn.giaodoan.restaurant.restaurant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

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
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.storage.RestaurantImageStorage;
import vn.giaodoan.restaurant.support.MerchantIntegrationTest;
import vn.giaodoan.restaurant.support.RedisTestSupport;
import vn.giaodoan.restaurant.support.RestaurantRequests.Multipart;
import vn.giaodoan.restaurant.support.StoreState;
import vn.giaodoan.restaurant.support.TestFiles;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;

/**
 * Story 1 kịch bản 9, FR-005 (tính năng 007; mẫu {@code DishAtomicityTest}): đặt hoặc xóa ảnh trọn vẹn hoặc không gì cả.
 * Lỗi ghi tệp: ảnh cũ còn dùng được, không {@code .part}, không tệp mới. Lỗi DB sau khi tệp mới đã ghi: rollback, tệp mới
 * bị xóa, tệp cũ còn, cột và {@code version} không đổi. Rollback sau khi đã đăng ký xóa đệm: bản đệm và số thế hệ không
 * đổi (việc đo #2: {@code @MockitoSpyBean} trên {@code RestaurantRepository}, ném ở {@code findById} chạy SAU
 * {@code invalidateAfterCommit} trong cùng giao dịch). Dọn tệp cũ thất bại sau commit: vẫn {@code 200}, đúng một dòng
 * cảnh báo không chứa khóa, tệp cũ thành mồ côi (hạn chế đã biết, như 005).
 */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class RestaurantMediaAtomicityTest extends MerchantIntegrationTest {

    private static final String SIMULATED = "mô phỏng: mất kết nối cơ sở dữ liệu";
    private static final String WRITER_LOGGER = "vn.giaodoan.restaurant.restaurant.RestaurantMediaWriter";

    @MockitoSpyBean
    private RestaurantRepository spiedRestaurants;

    @MockitoSpyBean
    private RestaurantImageStorage storage;

    private ListAppender<ILoggingEvent> logs;
    private Logger rootLogger;

    private long id;
    private String oldLogo;

    @BeforeEach
    void restaurantWithALogoAndLogCapture() {
        rootLogger = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        logs = new ListAppender<>();
        logs.start();
        rootLogger.addAppender(logs);
        id = fixtures().restaurant(OWNER).approval(ApprovalStatus.APPROVED).logoImage(storage).create().restaurant()
                .getId();
        oldLogo = (String) restaurantRow(id).get("logo_url");
        // fixture vừa gọi saveAndFlush và store qua chính hai spy: chỉ đếm lời gọi của thao tác được thử
        clearInvocations(spiedRestaurants, storage);
    }

    @AfterEach
    void releaseLogs() {
        rootLogger.detachAppender(logs);
    }

    private Response putLogo(long version) {
        return putMultipart(ME + "/logo", owner(), new Multipart().field("version", Long.toString(version))
                .file("image", "moi.png", "image/png", TestFiles.png()));
    }

    private List<String> files() {
        return StoreState.restaurantImageFiles(dishImagesDir());
    }

    private void assertNoParts() {
        assertThat(StoreState.filesIn(dishImagesDir())).noneMatch(name -> name.endsWith(".part"));
    }

    private void assertInternalErrorWithoutLeak(Response response) {
        assertThat(response.status()).as(response.text()).isEqualTo(500);
        JsonNode body = response.json();
        assertThat(body.get("code").asString()).isEqualTo("INTERNAL_ERROR");
        assertThat(response.text()).doesNotContain(SIMULATED).doesNotContain(oldLogo)
                .doesNotContain(dishImagesDir().toString()).doesNotContain("Exception").doesNotContain(".part");
    }

    /** Ảnh cũ vẫn phục vụ được ở đường xem của chủ quán. */
    private void assertOldLogoStillServed() {
        Response image = get(ME + "/logo", owner());
        assertThat(image.status()).isEqualTo(200);
        assertThat(image.header("ETag")).isEqualTo("\"" + oldLogo + "\"");
    }

    private Object failDatabase(Object ignored) {
        throw new DataAccessResourceFailureException(SIMULATED);
    }

    private List<ILoggingEvent> writerWarnings() {
        return logs.list.stream().filter(event -> event.getLevel() == Level.WARN)
                .filter(event -> event.getLoggerName().equals(WRITER_LOGGER)).toList();
    }

    private void assertNoLogContains(String key) {
        assertThat(logs.list).noneMatch(event -> event.getFormattedMessage().contains(key));
        assertThat(logs.list).noneMatch(event -> event.getFormattedMessage().contains(key.substring(0, 36)));
    }

    // ===== ghi tệp thất bại =====

    @Test
    void aFailureWritingTheFileKeepsTheOldImageAndLeavesNoFile() {
        Map<String, Object> row = restaurantRow(id);
        doAnswer(invocation -> {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR,
                    "Đã xảy ra lỗi, vui lòng thử lại sau");
        }).when(storage).store(any(), any());

        Response response = putLogo(versionSeenBy(owner()));

        assertInternalErrorWithoutLeak(response);
        assertThat(restaurantRow(id)).isEqualTo(row);
        assertThat(files()).containsExactly(oldLogo);
        assertNoParts();
        verify(spiedRestaurants, never()).saveAndFlush(any(Restaurant.class));
        assertOldLogoStillServed();
    }

    // ===== ghi DB thất bại sau khi tệp mới đã ghi =====

    @Test
    void aDatabaseFailureAfterTheFileIsStoredRollsBackAndRemovesTheNewFile() {
        Map<String, Object> row = restaurantRow(id);
        doAnswer(this::failDatabase).when(spiedRestaurants).saveAndFlush(any(Restaurant.class));

        Response response = putLogo(versionSeenBy(owner()));

        assertInternalErrorWithoutLeak(response);
        verify(storage).store(any(), any());
        assertThat(restaurantRow(id)).as("cột và version không đổi").isEqualTo(row);
        assertThat(files()).as("tệp mới bị xóa, tệp cũ còn").containsExactly(oldLogo);
        assertNoParts();
        assertOldLogoStillServed();
    }

    /** Việc đo #2: lỗi ở {@code findById} chạy SAU {@code invalidateAfterCommit} vẫn rollback và không xóa đệm. */
    @Test
    void aRollbackAfterTheInvalidationWasRegisteredLeavesTheCacheAndGenerationUntouched() {
        Map<String, Object> row = restaurantRow(id);
        RedisTestSupport.set("restaurant:detail::" + id, "{\"v\":2,\"data\":{}}");
        RedisTestSupport.set("restaurant:menu::" + id, "{\"v\":1,\"data\":{}}");
        String generation = RedisTestSupport.get("restaurant:gen::" + id);
        doAnswer(this::failDatabase).when(spiedRestaurants).findById(id);

        Response response = putLogo(versionSeenBy(owner()));

        assertInternalErrorWithoutLeak(response);
        assertThat(restaurantRow(id)).isEqualTo(row);
        assertThat(files()).containsExactly(oldLogo);
        assertThat(RedisTestSupport.keys("restaurant:*::" + id)).as("hai khóa còn nguyên")
                .contains("restaurant:detail::" + id, "restaurant:menu::" + id);
        assertThat(RedisTestSupport.get("restaurant:gen::" + id)).as("số thế hệ không đổi").isEqualTo(generation);
    }

    @Test
    void aRollbackWhileClearingKeepsTheColumnTheFileAndTheCache() {
        Map<String, Object> row = restaurantRow(id);
        RedisTestSupport.set("restaurant:detail::" + id, "{\"v\":2,\"data\":{}}");
        RedisTestSupport.set("restaurant:menu::" + id, "{\"v\":1,\"data\":{}}");
        doAnswer(this::failDatabase).when(spiedRestaurants).findById(id);

        Response response = delete(ME + "/logo?version=" + versionSeenBy(owner()), owner());

        assertInternalErrorWithoutLeak(response);
        assertThat(restaurantRow(id)).isEqualTo(row);
        assertThat(files()).containsExactly(oldLogo);
        assertThat(RedisTestSupport.keys("restaurant:*::" + id)).contains("restaurant:detail::" + id,
                "restaurant:menu::" + id);
    }

    // ===== dọn tệp cũ thất bại sau commit =====

    @Test
    void aFailureDeletingTheReplacedFileAfterCommitStillSucceedsAndLogsOneWarningWithoutTheKey() {
        doThrow(new IllegalStateException("mô phỏng: không xóa được")).when(storage).delete(oldLogo);
        long version = versionSeenBy(owner());

        Response response = putLogo(version);

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        String newLogo = (String) restaurantRow(id).get("logo_url");
        assertThat(newLogo).isNotEqualTo(oldLogo);
        assertThat(files()).as("tệp cũ thành mồ côi").containsExactlyInAnyOrder(oldLogo, newLogo);
        assertThat(writerWarnings()).hasSize(1);
        assertNoLogContains(oldLogo);
        assertNoLogContains(newLogo);
    }

    @Test
    void aFailureDeletingTheClearedFileAfterCommitStillSucceedsAndLogsOneWarningWithoutTheKey() {
        doThrow(new IllegalStateException("mô phỏng: không xóa được")).when(storage).delete(oldLogo);

        Response response = delete(ME + "/logo?version=" + versionSeenBy(owner()), owner());

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.json().get("hasLogo").asBoolean()).isFalse();
        assertThat(restaurantRow(id).get("logo_url")).isNull();
        assertThat(files()).containsExactly(oldLogo);
        assertThat(writerWarnings()).hasSize(1);
        assertNoLogContains(oldLogo);
    }
}
