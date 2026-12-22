package vn.giaodoan.flashsale.lifecycle;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.test.context.TestPropertySource;

/**
 * Một lượt {@code runOnce} (tasks.md T066; FR-301, FR-302, FR-306; research.md D191): mỗi phiên xử lý riêng, lỗi một phiên
 * không làm hỏng phiên khác; {@code batch-size} giới hạn số phiên mỗi bước mỗi lượt (đặt 2); cửa sổ nạp trước {@code 1h}
 * (đặt lại để vài phiên cùng nằm trong cửa sổ); thứ tự đóng, đóng bù, mở, nạp trước, dọn mồ côi; {@link LifecycleSummary} đúng
 * số liệu; mỗi lượt có việc ghi MỘT dòng INFO, lượt không có việc không ghi INFO.
 */
@TestPropertySource(properties = {"app.flashsale.lifecycle.batch-size=2", "app.flashsale.lifecycle.preload-window=1h"})
class LifecycleIsolationTest extends LifecycleTestBase {

    private static final Duration TEN_MINUTES = Duration.ofMinutes(10);

    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private Logger serviceLogger;

    @BeforeEach
    void captureLogsAndStartFromAnEmptyTable() {
        jdbc.update("DELETE FROM flash_sale_sessions WHERE id = ?", sessionId);
        serviceLogger = (Logger) LoggerFactory.getLogger(LifecycleService.class);
        serviceLogger.setLevel(Level.ALL);
        logs.start();
        serviceLogger.addAppender(logs);
    }

    @AfterEach
    void detachLogs() {
        serviceLogger.detachAppender(logs);
    }

    private List<ILoggingEvent> infoLines() {
        return logs.list.stream().filter(event -> event.getLevel() == Level.INFO).toList();
    }

    /** Phiên tương lai {@code index} (bắt đầu {@code now + 10 phút × (index + 1)}) kèm một đăng ký đã duyệt. */
    private long futureSessionWithAnItem(Instant now, int index) {
        Instant start = now.plus(TEN_MINUTES.multipliedBy(index + 1L));
        long id = fixtures.insertSession("Tương lai " + index, start, start.plus(Duration.ofMinutes(5)), "SCHEDULED");
        RESTAURANT.putSellableDish(3000 + index, RESTAURANT_ID, "Món " + index, 50_000);
        fixtures.insertItem(id, 3000 + index, RESTAURANT_ID, MERCHANT, 10, "APPROVED");
        return id;
    }

    // ----- cô lập lỗi -----

    @Test
    void aFailedSessionDoesNotStopTheOthersInTheSameRun() {
        Instant now = START;
        long first = futureSessionWithAnItem(now, 0);
        long second = futureSessionWithAnItem(now, 1);
        // yêu cầu thứ nhất tới restaurant-service lỗi (một lỗi không đủ mở mạch), các yêu cầu sau bình thường
        RESTAURANT.respondWithStatusOnRequest(1, 500);

        LifecycleSummary summary = lifecycle.runOnce(now);

        assertThat(summary.failedSessionIds()).containsExactly(first);
        assertThat(summary.loaded()).as("phiên thứ hai vẫn được nạp").isEqualTo(1);
        assertThat(redis.hasKey("fs:session:" + second)).isTrue();
        assertThat(redis.hasKey("fs:session:" + first)).isFalse();
        assertThat(statusOf(first)).isEqualTo("SCHEDULED");
        assertThat(infoLines()).hasSize(1);
        assertThat(infoLines().get(0).getFormattedMessage()).contains(Long.toString(first));
    }

    // ----- batch-size -----

    @Test
    void batchSizeLimitsTheSessionsClosedPerRunAndTheNextRunContinues() {
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            Instant start = START.minus(Duration.ofDays(1)).plus(TEN_MINUTES.multipliedBy(2L * i));
            ids.add(fixtures.insertSession("Đang diễn ra " + i, start, start.plus(Duration.ofMinutes(5)), "ACTIVE"));
        }
        Instant now = START;

        assertThat(lifecycle.runOnce(now).closed()).isEqualTo(2);
        assertThat(lifecycle.runOnce(now).closed()).isEqualTo(2);
        assertThat(lifecycle.runOnce(now).closed()).isEqualTo(1);
        assertThat(lifecycle.runOnce(now).closed()).isZero();

        for (long id : ids) {
            assertThat(statusOf(id)).isEqualTo("ENDED");
        }
    }

    @Test
    void batchSizeAlsoLimitsTheMakeUpAndThePreloadSteps() {
        Instant now = START;
        for (int i = 0; i < 3; i++) {
            Instant start = START.minus(Duration.ofDays(1)).plus(TEN_MINUTES.multipliedBy(2L * i));
            fixtures.insertSession("Quá hạn " + i, start, start.plus(Duration.ofMinutes(5)), "SCHEDULED");
        }
        for (int i = 0; i < 4; i++) {
            futureSessionWithAnItem(now, i);
        }

        LifecycleSummary summary = lifecycle.runOnce(now);

        assertThat(summary.lapsed()).isEqualTo(2);
        assertThat(summary.loaded()).as("nạp trước tối đa 2 phiên mỗi lượt").isEqualTo(2);
    }

    // ----- cửa sổ nạp trước -----

    @Test
    void onlySessionsStartingWithinThePreloadWindowAreLoaded() {
        Instant now = START;
        long inside = fixtures.insertSession("Trong cửa sổ", now.plus(Duration.ofMinutes(59)),
                now.plus(Duration.ofMinutes(60)), "SCHEDULED");
        long outside = fixtures.insertSession("Ngoài cửa sổ", now.plus(Duration.ofMinutes(61)),
                now.plus(Duration.ofMinutes(62)), "SCHEDULED");

        LifecycleSummary summary = lifecycle.runOnce(now);

        assertThat(summary.loaded()).isEqualTo(1);
        assertThat(redis.hasKey("fs:session:" + inside)).isTrue();
        assertThat(redis.hasKey("fs:session:" + outside)).isFalse();
    }

    // ----- thứ tự các bước và số liệu -----

    @Test
    void theFiveStepsRunInOrderAndTheSummaryCountsEachOfThem() {
        Instant now = START;
        long active = fixtures.insertSession("Hết giờ", now.minus(Duration.ofHours(3)), now.minus(Duration.ofHours(2)),
                "ACTIVE");
        long lapsed = fixtures.insertSession("Quá hạn", now.minus(Duration.ofHours(5)), now.minus(Duration.ofHours(4)),
                "SCHEDULED");
        long due = fixtures.insertSession("Đến giờ", now.minus(Duration.ofMinutes(1)), now.plus(Duration.ofMinutes(20)),
                "SCHEDULED");
        long upcoming = futureSessionWithAnItem(now.plus(Duration.ofMinutes(20)), 0);
        long cancelled = fixtures.insertSession("Đã hủy", now.plus(Duration.ofHours(10)), now.plus(Duration.ofHours(11)),
                "CANCELLED");
        redis.opsForHash().put("fs:session:" + cancelled, "name", "khóa mồ côi");

        LifecycleSummary summary = lifecycle.runOnce(now);

        assertThat(statusOf(active)).isEqualTo("ENDED");
        assertThat(statusOf(lapsed)).isEqualTo("ENDED");
        assertThat(statusOf(due)).isEqualTo("ACTIVE");
        assertThat(statusOf(upcoming)).isEqualTo("SCHEDULED");
        assertThat(redis.hasKey("fs:session:" + upcoming)).isTrue();
        assertThat(redis.hasKey("fs:session:" + cancelled)).as("khóa mồ côi bị dọn").isFalse();
        assertThat(summary.closed()).isEqualTo(1);
        assertThat(summary.lapsed()).isEqualTo(1);
        assertThat(summary.opened()).isEqualTo(1);
        assertThat(summary.loaded()).isEqualTo(1);
        assertThat(summary.cleaned()).isEqualTo(1);
        assertThat(summary.failedSessionIds()).isEmpty();
        assertThat(fixtures.outboxCount()).isEqualTo(1);
    }

    // ----- nhật ký -----

    @Test
    void aRunWithWorkWritesOneInfoLineAndARunWithoutWorkWritesNone() {
        long due = fixtures.insertSession("Đến giờ", START, START.plusSeconds(600), "SCHEDULED");

        lifecycle.runOnce(START);
        assertThat(infoLines()).hasSize(1);
        assertThat(infoLines().get(0).getFormattedMessage()).contains("1");

        logs.list.clear();
        lifecycle.runOnce(START.plusSeconds(1));
        assertThat(statusOf(due)).isEqualTo("ACTIVE");
        assertThat(infoLines()).as("lượt không có việc không ghi INFO").isEmpty();
    }
}
