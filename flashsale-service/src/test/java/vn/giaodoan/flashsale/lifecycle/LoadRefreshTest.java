package vn.giaodoan.flashsale.lifecycle;

import static org.assertj.core.api.Assertions.assertThat;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import vn.giaodoan.flashsale.redis.FlashSaleKeys;

/**
 * Làm mới khi phiên đã nạp bị sửa (tasks.md T055, dải 4a: chỉ dùng {@code SessionLoader}; research.md D197): nếu
 * {@code fs:session} lệch database ({@code HMGET name startAt endAt}) thì xóa mọi khóa của phiên rồi nạp lại giá trị mới.
 * Phiên {@code SCHEDULED} chưa bán được suất nào nên xóa không mất thông tin. Các ca cần {@code runOnce} (dọn khóa mồ côi ở
 * bước 5, phiên {@code CANCELLED}) là các phương thức dải 4b ở cuối lớp này.
 */
class LoadRefreshTest extends LifecycleTestBase {

    private static final Instant NEW_START = Instant.parse("2030-01-03T07:00:00Z");
    private static final Instant NEW_END = Instant.parse("2030-01-03T08:30:00Z");

    @Test
    void aSessionKeyThatMatchesTheDatabaseIsLeftAlone() {
        long item = approvedItem(901, 10);
        load();
        redis.opsForValue().decrement("fs:stock:" + item, 4);

        load();

        assertThat(redis.opsForValue().get("fs:stock:" + item)).as("không lệch thì không làm mới").isEqualTo("6");
    }

    @Test
    void aRenamedSessionIsRefreshedAndLoadedAgainWithTheNewName() {
        long item = approvedItem(901, 10);
        load();
        jdbc.update("UPDATE flash_sale_sessions SET name = ? WHERE id = ?", "Tên mới", sessionId);

        load();

        assertThat(redis.opsForHash().get(FlashSaleKeys.session(sessionId), "name")).isEqualTo("Tên mới");
        assertThat(redis.opsForValue().get("fs:stock:" + item)).isEqualTo("10");
    }

    @Test
    void aSessionWhoseTimesChangedIsRefreshedWithTheNewTimesAndTheNewExpiry() {
        long item = approvedItem(901, 10);
        load();
        redis.opsForValue().decrement("fs:stock:" + item, 3);
        jdbc.update("UPDATE flash_sale_sessions SET start_at = ?, end_at = ? WHERE id = ?", Timestamp.from(NEW_START),
                Timestamp.from(NEW_END), sessionId);

        load();

        assertThat(redis.opsForHash().get(FlashSaleKeys.session(sessionId), "startAt"))
                .isEqualTo(Long.toString(NEW_START.toEpochMilli()));
        assertThat(redis.opsForHash().get(FlashSaleKeys.session(sessionId), "endAt"))
                .isEqualTo(Long.toString(NEW_END.toEpochMilli()));
        assertThat(redis.opsForValue().get("fs:stock:" + item)).as("phiên SCHEDULED chưa bán: nạp lại số suất ban đầu")
                .isEqualTo("10");
        long expireAt = expireTimeMillis("fs:item:" + item);
        assertThat(expireAt).isEqualTo(FlashSaleKeys.expireAtMillis(NEW_END, java.time.Duration.ofDays(1)));
    }

    @Test
    void theRefreshAlsoClearsTheKeysOfRegistrationsThatAreNoLongerApproved() {
        long kept = approvedItem(901, 10);
        long dropped = approvedItem(902, 10);
        load();
        jdbc.update("UPDATE flash_sale_items SET status = 'REJECTED', review_note = 'x' WHERE id = ?", dropped);
        jdbc.update("UPDATE flash_sale_sessions SET name = ? WHERE id = ?", "Tên mới", sessionId);

        LoadResult result = load();

        assertThat(result.loadedItemIds()).containsExactly(kept);
        assertThat(redis.hasKey("fs:item:" + dropped)).as("khóa của đăng ký không còn APPROVED bị xóa").isFalse();
        assertThat(redis.hasKey("fs:stock:" + dropped)).isFalse();
    }

    @Test
    void ifRedisIsPausedDuringTheRefreshCheckTheLoadFails() {
        approvedItem(901, 10);
        load();
        jdbc.update("UPDATE flash_sale_sessions SET name = ? WHERE id = ?", "Tên mới", sessionId);
        pauseRedis();

        org.assertj.core.api.Assertions.assertThatThrownBy(this::load).isInstanceOf(LoadFailedException.class);

        unpauseRedis();
        load();
        assertThat(redis.opsForHash().get(FlashSaleKeys.session(sessionId), "name")).isEqualTo("Tên mới");
    }

    // ================================================================ dải 4b: dùng LifecycleService.runOnce

    @Test
    void aCancelledSessionsKeysAreCleanedInOneRun() {
        long item = approvedItem(901, 10);
        load();
        // mô phỏng Admin hủy phiên mà việc xóa khóa Redis sau commit không làm được (khóa mồ côi)
        jdbc.update("UPDATE flash_sale_sessions SET status = 'CANCELLED', cancel_reason = 'Hủy' WHERE id = ?", sessionId);
        assertThat(redis.hasKey("fs:stock:" + item)).isTrue();

        LifecycleSummary summary = lifecycle.runOnce(START.minus(Duration.ofMinutes(1)));

        assertThat(summary.cleaned()).isEqualTo(1);
        assertThat(fsKeys()).isEmpty();
        assertThat(fixtures.outboxCount()).isZero();
    }

    @Test
    void aCancelledSessionPastItsEndIsNotScannedAnymoreSoItsKeysAreLeftToExpire() {
        long item = approvedItem(901, 10);
        load();
        jdbc.update("UPDATE flash_sale_sessions SET status = 'CANCELLED', cancel_reason = 'Hủy' WHERE id = ?", sessionId);

        LifecycleSummary summary = lifecycle.runOnce(END.plusSeconds(1));

        assertThat(summary.cleaned()).isZero();
        assertThat(redis.hasKey("fs:stock:" + item)).as("khóa tự hết hạn bằng TTL, không bị quét").isTrue();
    }

    @Test
    void anOrphanLeftBecauseRedisWasPausedDuringTheCancelIsCleanedByTheNextRun() throws Exception {
        long item = approvedItem(901, 10);
        load();
        pauseRedis();
        mvc.perform(asAdmin(json(post("/admin/sessions/" + sessionId + "/cancel"),
                        body("reason", "Hủy khi Redis chết", "version", 0))))
                .andExpect(status().isOk());
        unpauseRedis();
        assertThat(fixtures.sessionStatus(sessionId)).isEqualTo("CANCELLED");
        // lệnh xóa gửi tới container đang pause có thể vẫn chạy khi unpause: dựng lại khóa mồ côi để chứng minh lượt quét dọn
        redis.opsForHash().put("fs:session:" + sessionId, "name", "còn sót");
        redis.opsForValue().set("fs:stock:" + item, "10");

        LifecycleSummary summary = lifecycle.runOnce(START.minus(Duration.ofMinutes(1)));

        assertThat(summary.cleaned()).isEqualTo(1);
        assertThat(fsKeys()).isEmpty();
    }
}
