package vn.giaodoan.flashsale.publicview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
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
import vn.giaodoan.flashsale.lifecycle.LifecycleTestBase;

/**
 * Đường công khai khi Redis lỗi hoặc thiếu khóa (tasks.md T069; research.md D200, FR-308): Redis tạm dừng thì
 * {@code GET /sessions} vẫn {@code 200} trong vài giây (hạn chờ 500 ms): phiên {@code SCHEDULED} đầy đủ từ database, mỗi
 * phiên {@code ACTIVE} có {@code itemsAvailable: false} và {@code items: []} (KHÔNG liệt kê món từ database vì sẽ lộ món bị
 * bỏ qua), kèm WARN. {@code fs:stock} không phải số thì món bị ẩn kèm WARN. Phiên {@code ACTIVE} mất hết khóa thì
 * {@code items: []}, {@code itemsAvailable: true}, kèm WARN "phiên ACTIVE không có khóa Redis". Ngày dùng là năm 2030.
 */
class PublicSessionRedisDownTest extends LifecycleTestBase {

    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private Logger serviceLogger;
    private Level previousLevel;

    @BeforeEach
    void captureLogs() {
        serviceLogger = (Logger) LoggerFactory.getLogger("vn.giaodoan.flashsale");
        previousLevel = serviceLogger.getLevel();
        serviceLogger.setLevel(Level.ALL);
        logs.start();
        serviceLogger.addAppender(logs);
    }

    @AfterEach
    void detachLogs() {
        serviceLogger.detachAppender(logs);
        serviceLogger.setLevel(previousLevel);
    }

    private List<String> warnings() {
        return logs.list.stream().filter(event -> event.getLevel() == Level.WARN)
                .map(ILoggingEvent::getFormattedMessage).toList();
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> sessionsOf(String body) {
        return (List<Map<String, Object>>) JSON.readValue(body, Map.class).get("sessions");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> itemsOf(Map<String, Object> session) {
        return (List<Map<String, Object>>) session.get("items");
    }

    private String publicBody() throws Exception {
        return mvc.perform(get("/sessions")).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    }

    private Map<String, Object> sessionWithId(List<Map<String, Object>> sessions, long id) {
        return sessions.stream().filter(s -> ((Number) s.get("sessionId")).longValue() == id).findFirst().orElseThrow();
    }

    /** Phiên mặc định đã MỞ với hai món đã nạp, cộng một phiên SCHEDULED ngày 5 có một đăng ký đã duyệt. */
    private long openActiveAndAddAScheduledSession() {
        approvedItem(901, 10);
        approvedItem(902, 10);
        lifecycle.runOnce(START);
        assertThat(statusOf(sessionId)).isEqualTo("ACTIVE");
        Instant start = Instant.parse("2030-01-05T05:00:00Z");
        long later = fixtures.insertSession("Phiên sau", start, start.plusSeconds(3600), "SCHEDULED");
        RESTAURANT.putSellableDish(950, RESTAURANT_ID, "Món 950", 50_000);
        fixtures.insertItem(later, 950, RESTAURANT_ID, MERCHANT, 10, "APPROVED");
        return later;
    }

    @Test
    void whenRedisIsPausedTheListStillAnswers200WithTheScheduledSessionsAndTheActiveOnesWithoutItems()
            throws Exception {
        long later = openActiveAndAddAScheduledSession();
        pauseRedis();

        long begin = System.nanoTime();
        String body = publicBody();
        Duration elapsed = Duration.ofNanos(System.nanoTime() - begin);

        assertThat(elapsed).as("hạn chờ Redis 500 ms, không treo").isLessThan(Duration.ofSeconds(8));
        List<Map<String, Object>> sessions = sessionsOf(body);
        assertThat(sessions).hasSize(2);
        Map<String, Object> active = sessionWithId(sessions, sessionId);
        assertThat(active).containsEntry("status", "ACTIVE").containsEntry("itemsAvailable", false)
                .containsEntry("name", "Flash Sale trưa");
        assertThat(itemsOf(active)).as("không liệt kê món từ database cho phiên ACTIVE").isEmpty();
        Map<String, Object> scheduled = sessionWithId(sessions, later);
        assertThat(scheduled).containsEntry("status", "SCHEDULED").containsEntry("itemsAvailable", true);
        assertThat(itemsOf(scheduled)).hasSize(1);
        assertThat(warnings()).as("có WARN về Redis").isNotEmpty();
    }

    @Test
    void afterRedisIsBackTheActiveSessionListsItsItemsAgain() throws Exception {
        openActiveAndAddAScheduledSession();
        pauseRedis();
        publicBody();
        unpauseRedis();

        Map<String, Object> active = sessionWithId(sessionsOf(publicBody()), sessionId);

        assertThat(active).containsEntry("itemsAvailable", true);
        assertThat(itemsOf(active)).hasSize(2);
    }

    @Test
    void aStockValueThatIsNotANumberHidesThatItemAndWarns() throws Exception {
        long good = approvedItem(901, 10);
        long broken = approvedItem(902, 10);
        lifecycle.runOnce(START);
        redis.opsForValue().set("fs:stock:" + broken, "không-phải-số");

        Map<String, Object> active = sessionWithId(sessionsOf(publicBody()), sessionId);

        assertThat(itemsOf(active)).extracting(i -> ((Number) i.get("itemId")).longValue()).containsExactly(good);
        assertThat(active).containsEntry("itemsAvailable", true);
        assertThat(warnings()).anyMatch(line -> line.contains(Long.toString(broken)));
    }

    @Test
    void anActiveSessionWhoseKeysAreAllMissingListsNoItemsAndWarns() throws Exception {
        approvedItem(901, 10);
        approvedItem(902, 10);
        lifecycle.runOnce(START);
        redis.getConnectionFactory().getConnection().serverCommands().flushAll();

        Map<String, Object> active = sessionWithId(sessionsOf(publicBody()), sessionId);

        assertThat(active).containsEntry("itemsAvailable", true);
        assertThat(itemsOf(active)).isEmpty();
        assertThat(warnings()).anyMatch(line -> line.contains("phiên ACTIVE không có khóa Redis")
                && line.contains(Long.toString(sessionId)));
    }

    @Test
    void anActiveSessionWithNoApprovedRegistrationAtAllDoesNotWarn() throws Exception {
        lifecycle.runOnce(START);
        assertThat(statusOf(sessionId)).isEqualTo("ACTIVE");

        Map<String, Object> active = sessionWithId(sessionsOf(publicBody()), sessionId);

        assertThat(itemsOf(active)).isEmpty();
        assertThat(active).containsEntry("itemsAvailable", true);
        assertThat(warnings()).as("phiên rỗng là bình thường").noneMatch(line -> line.contains("không có khóa Redis"));
    }
}
