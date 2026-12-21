package vn.giaodoan.flashsale.lifecycle;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * Đóng phiên đúng giờ (tasks.md T059; FR-305, FR-311, SC-005; research.md D198): một mili giây trước giờ kết thúc vẫn
 * {@code ACTIVE}; đúng giờ kết thúc thì {@code ENDED}. Đóng KHÔNG xóa khóa Redis, KHÔNG đối soát, KHÔNG ghi sự kiện. Đóng
 * chạy trước mở trong cùng lượt: phiên cũ hết hạn không chặn phiên mới. Là test đỏ của ĐỘT BIẾN M4.
 */
class CloseThresholdTest extends LifecycleTestBase {

    @Test
    void oneMillisecondBeforeTheEndTheSessionIsStillActive() {
        approvedItem(901, 10);
        lifecycle.runOnce(START);

        LifecycleSummary summary = lifecycle.runOnce(END.minusMillis(1));

        assertThat(statusOf(sessionId)).isEqualTo("ACTIVE");
        assertThat(summary.closed()).isZero();
    }

    @Test
    void exactlyAtTheEndTheSessionIsClosedWithoutTouchingRedisOrWritingAnythingElse() {
        long item = approvedItem(901, 10);
        lifecycle.runOnce(START);
        redis.opsForValue().decrement("fs:stock:" + item, 3);
        List<String> keysBefore = fsKeys();
        Long ttlBefore = expireTimeOf("fs:stock:" + item);

        LifecycleSummary summary = lifecycle.runOnce(END);

        assertThat(statusOf(sessionId)).isEqualTo("ENDED");
        assertThat(summary.closed()).isEqualTo(1);
        assertThat(fsKeys()).as("không xóa khóa nào khi đóng").isEqualTo(keysBefore);
        assertThat(redis.opsForValue().get("fs:stock:" + item)).isEqualTo("7");
        assertThat(expireTimeOf("fs:stock:" + item)).isLessThanOrEqualTo(ttlBefore).isGreaterThan(ttlBefore - 5_000);
        assertThat(fixtures.outboxCount()).as("chỉ có sự kiện mở").isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM flash_sale_reconciliations", Integer.class))
                .as("013 không đối soát").isZero();
    }

    @Test
    void closingRunsBeforeOpeningSoAnExpiredSessionNeverBlocksTheNextOne() {
        approvedItem(901, 10);
        lifecycle.runOnce(START);
        long next = scheduledSession("Phiên liền sau", END, END.plusSeconds(3600));
        RESTAURANT.putSellableDish(950, RESTAURANT_ID, "Món 950", 50_000);
        fixtures.insertItem(next, 950, RESTAURANT_ID, MERCHANT, 5, "APPROVED");

        LifecycleSummary summary = lifecycle.runOnce(END);

        assertThat(statusOf(sessionId)).isEqualTo("ENDED");
        assertThat(statusOf(next)).isEqualTo("ACTIVE");
        assertThat(summary.closed()).isEqualTo(1);
        assertThat(summary.opened()).isEqualTo(1);
        assertThat(fixtures.outboxCount()).isEqualTo(2);
    }

    @Test
    void aScheduledSessionPastItsEndIsClosedByTheMakeUpStepWithNoLoadAndNoEvent() {
        jdbc.update("DELETE FROM flash_sale_sessions WHERE id = ?", sessionId); // chỉ giữ phiên đang kiểm
        long never = scheduledSession("Chưa từng mở", END.plusSeconds(7200), END.plusSeconds(10800));

        LifecycleSummary summary = lifecycle.runOnce(END.plusSeconds(10800));

        assertThat(statusOf(never)).isEqualTo("ENDED");
        assertThat(summary.lapsed()).isEqualTo(1);
        assertThat(fixtures.outboxCount()).isZero();
        assertThat(fsKeys()).isEmpty();
    }
}
