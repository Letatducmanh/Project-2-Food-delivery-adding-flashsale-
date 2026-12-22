package vn.giaodoan.flashsale.lifecycle;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;

/**
 * Mở phiên đúng giờ (tasks.md T056; FR-305, FR-307, SC-005; research.md D191, D196): điều khiển bằng đối số {@code now} của
 * {@code runOnce}, không {@code Thread.sleep}. Một mili giây trước giờ bắt đầu KHÔNG mở; đúng giờ bắt đầu mở ({@code ACTIVE},
 * {@code version + 1}, đúng một dòng outbox); đúng giờ kết thúc thì không còn mở được. Mở tự nạp trước (A10). Là test đỏ của
 * ĐỘT BIẾN M3.
 */
class OpenThresholdTest extends LifecycleTestBase {

    @Test
    void oneMillisecondBeforeTheStartTheSessionIsNotOpened() {
        approvedItem(901, 10);

        LifecycleSummary summary = lifecycle.runOnce(START.minusMillis(1));

        assertThat(statusOf(sessionId)).isEqualTo("SCHEDULED");
        assertThat(summary.opened()).isZero();
        assertThat(fixtures.sessionVersion(sessionId)).isZero();
        assertThat(fixtures.outboxCount()).isZero();
    }

    @Test
    void exactlyAtTheStartTheSessionIsOpenedWithOneOutboxRowAndTheVersionRaisedByOne() {
        approvedItem(901, 10);
        approvedItem(902, 20);

        LifecycleSummary summary = lifecycle.runOnce(START);

        assertThat(statusOf(sessionId)).isEqualTo("ACTIVE");
        assertThat(summary.opened()).isEqualTo(1);
        assertThat(fixtures.sessionVersion(sessionId)).isEqualTo(1);
        assertThat(fixtures.outboxCount()).isEqualTo(1);
        assertThat(summary.failedSessionIds()).isEmpty();
    }

    @Test
    void oneMillisecondAfterTheStartTheSessionIsOpenedToo() {
        approvedItem(901, 10);

        lifecycle.runOnce(START.plusMillis(1));

        assertThat(statusOf(sessionId)).isEqualTo("ACTIVE");
    }

    @Test
    void openingLoadsTheItemsFirstEvenWithoutAnEarlierPreloadRun() {
        long item1 = approvedItem(901, 10);
        long item2 = approvedItem(902, 20);
        assertThat(fsKeys()).isEmpty();

        lifecycle.runOnce(START);

        assertThat(fsKeys()).contains("fs:session:" + sessionId, "fs:item:" + item1, "fs:stock:" + item1,
                "fs:item:" + item2, "fs:stock:" + item2);
        assertThat(redis.opsForValue().get("fs:stock:" + item2)).isEqualTo("20");
    }

    @Test
    void exactlyAtTheEndTheSessionIsNotOpenedAnymoreItJustEnds() {
        approvedItem(901, 10);

        LifecycleSummary summary = lifecycle.runOnce(END);

        assertThat(statusOf(sessionId)).isEqualTo("ENDED");
        assertThat(summary.opened()).isZero();
        assertThat(summary.lapsed()).isEqualTo(1);
        assertThat(fixtures.outboxCount()).isZero();
    }

    @Test
    void aRunLongBeforeTheWindowDoesNothingAndAsksNothing() {
        approvedItem(901, 10);
        int before = RESTAURANT.requestCount();

        LifecycleSummary summary = lifecycle.runOnce(START.minus(Duration.ofDays(1)));

        assertThat(statusOf(sessionId)).isEqualTo("SCHEDULED");
        assertThat(fsKeys()).isEmpty();
        assertThat(RESTAURANT.requestCount()).isEqualTo(before);
        assertThat(summary.loaded() + summary.opened() + summary.closed() + summary.lapsed() + summary.cleaned()).isZero();
    }

    @Test
    void aSessionIsOpenedExactlyOnceEvenIfRunOnceKeepsRunning() {
        approvedItem(901, 10);

        lifecycle.runOnce(START);
        LifecycleSummary again = lifecycle.runOnce(START.plusSeconds(5));
        lifecycle.runOnce(START.plusSeconds(10));

        assertThat(again.opened()).isZero();
        assertThat(fixtures.outboxCount()).isEqualTo(1);
        assertThat(fixtures.sessionVersion(sessionId)).isEqualTo(1);
    }

    @Test
    void theTimestampsAreTakenOnlyFromTheNowArgumentNotFromTheClockBean() {
        approvedItem(901, 10);
        // đồng hồ của service ghim ở 2030-01-01 (xa trước giờ bắt đầu); runOnce nhận now = START thì vẫn mở
        assertThat(clock.instant()).isBefore(START);

        lifecycle.runOnce(START);

        assertThat(statusOf(sessionId)).isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject("SELECT updated_at = ? FROM flash_sale_sessions WHERE id = ?", Boolean.class,
                java.sql.Timestamp.from(START), sessionId)).isTrue();
    }
}
