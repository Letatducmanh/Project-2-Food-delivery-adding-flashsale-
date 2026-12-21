package vn.giaodoan.flashsale.lifecycle;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * Lỡ giờ (tasks.md T057; FR-313, SC-011; research.md D198): bộ lập lịch "dừng" qua giờ bắt đầu. Còn trong khung giờ thì mở
 * MUỘN ngay lượt đầu ({@code occurredAt} là giờ mở thực, {@code startAt} là giờ đã lưu); đã qua giờ kết thúc mà chưa từng mở
 * thì {@code SCHEDULED → ENDED} thẳng, KHÔNG nạp Redis, KHÔNG gọi order-lookup, KHÔNG ghi outbox; {@code ACTIVE} quá giờ kết
 * thúc được đóng ở lượt đầu.
 */
class OpenLateTest extends LifecycleTestBase {

    @Test
    void aSessionMissedByTenMinutesIsOpenedLateOnTheFirstRunWithTheRealOpeningTime() {
        approvedItem(901, 10);
        Instant late = START.plus(Duration.ofMinutes(10));

        LifecycleSummary summary = lifecycle.runOnce(late);

        assertThat(statusOf(sessionId)).isEqualTo("ACTIVE");
        assertThat(summary.opened()).isEqualTo(1);
        JsonNode payload = payloadOf(onlyOutboxRow());
        assertThat(Instant.parse(payload.get("occurredAt").asString())).isEqualTo(late);
        assertThat(Instant.parse(payload.get("startAt").asString())).isEqualTo(START);
        assertThat(Instant.parse(payload.get("endAt").asString())).isEqualTo(END);
        assertThat(jdbc.queryForObject("SELECT start_at = ? AND end_at = ? FROM flash_sale_sessions WHERE id = ?",
                Boolean.class, java.sql.Timestamp.from(START), java.sql.Timestamp.from(END), sessionId))
                .as("giờ đã lưu không bị đổi").isTrue();
    }

    @Test
    void aSessionPastItsEndThatWasNeverOpenedEndsDirectlyWithNothingLoadedAndNoEvent() {
        approvedItem(901, 10);
        approvedItem(902, 10);
        int before = RESTAURANT.requestCount();

        LifecycleSummary summary = lifecycle.runOnce(END.plusSeconds(30));

        assertThat(statusOf(sessionId)).isEqualTo("ENDED");
        assertThat(summary.lapsed()).isEqualTo(1);
        assertThat(summary.opened()).isZero();
        assertThat(fsKeys()).as("không nạp Redis").isEmpty();
        assertThat(RESTAURANT.requestCount()).as("0 lời gọi order-lookup").isEqualTo(before);
        assertThat(fixtures.outboxCount()).as("không ghi sự kiện mở").isZero();
    }

    @Test
    void anActiveSessionPastItsEndIsClosedOnTheFirstRun() {
        long active = fixtures.insertSession("Đang diễn ra quá giờ", START.minus(Duration.ofHours(3)),
                START.minus(Duration.ofHours(2)), "ACTIVE");

        LifecycleSummary summary = lifecycle.runOnce(START.minus(Duration.ofHours(2)).plusMillis(1));

        assertThat(statusOf(active)).isEqualTo("ENDED");
        assertThat(summary.closed()).isEqualTo(1);
        assertThat(fixtures.outboxCount()).as("đóng phiên không ghi sự kiện").isZero();
    }

    @Test
    void aLongStoppedSchedulerCatchesUpOnTheFirstRunInOneGo() {
        long old = fixtures.insertSession("Quá hạn chưa mở", START.minus(Duration.ofDays(2)),
                START.minus(Duration.ofDays(2)).plusSeconds(3600), "SCHEDULED");
        long oldActive = fixtures.insertSession("Đang diễn ra quá hạn", START.minus(Duration.ofDays(1)),
                START.minus(Duration.ofDays(1)).plusSeconds(3600), "ACTIVE");
        approvedItem(901, 10);

        LifecycleSummary summary = lifecycle.runOnce(START.plusSeconds(60));

        assertThat(statusOf(old)).isEqualTo("ENDED");
        assertThat(statusOf(oldActive)).isEqualTo("ENDED");
        assertThat(statusOf(sessionId)).isEqualTo("ACTIVE");
        assertThat(summary.lapsed()).isEqualTo(1);
        assertThat(summary.closed()).isEqualTo(1);
        assertThat(summary.opened()).isEqualTo(1);
        assertThat(fixtures.outboxCount()).as("chỉ phiên mở muộn có sự kiện").isEqualTo(1);
    }
}
