package vn.giaodoan.flashsale.redis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;

/**
 * Xóa khóa Redis của phiên sau khi Admin sửa hoặc hủy (tasks.md T027; FR-104, FR-105; research.md D197; contracts/redis-keys.md
 * mục 3): database commit trước, Redis xóa sau và lỗi Redis KHÔNG làm yêu cầu lỗi.
 */
class SessionKeyInvalidatorTest extends FlashSaleIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-18T00:00:00Z");
    private static final String START = "2026-12-20T05:00:00Z";
    private static final String END = "2026-12-20T06:00:00Z";

    @Autowired
    private SessionKeyInvalidator invalidator;

    private long sessionId;
    private long approvedItem;
    private long pendingItem;

    @BeforeEach
    void seed() {
        clock.setInstant(NOW);
        sessionId = fixtures.insertSession("Phiên", Instant.parse(START), Instant.parse(END), "SCHEDULED");
        approvedItem = fixtures.insertItem(sessionId, 901, 144, 77, 10, "APPROVED");
        pendingItem = fixtures.insertItem(sessionId, 902, 144, 77, 10, "PENDING");
        loadKeys(sessionId, approvedItem, pendingItem);
    }

    private void loadKeys(long session, long... items) {
        redis.opsForHash().put("fs:session:" + session, "name", "Phiên");
        for (long item : items) {
            redis.opsForHash().put("fs:item:" + item, "dishId", "1");
            redis.opsForValue().set("fs:stock:" + item, "10");
            redis.opsForSet().add("fs:buyers:" + item, "5");
        }
    }

    @Test
    void invalidateDeletesTheSessionKeyAndAllFourKindsOfKeysOfEveryRegistration() {
        invalidator.invalidate(sessionId);

        assertThat(fsKeys()).isEmpty();
    }

    @Test
    void anotherSessionsKeysAreUntouched() {
        long other = fixtures.insertSession("Phiên khác", Instant.parse("2026-12-21T05:00:00Z"),
                Instant.parse("2026-12-21T06:00:00Z"), "SCHEDULED");
        long otherItem = fixtures.insertItem(other, 903, 150, 78, 5, "APPROVED");
        loadKeys(other, otherItem);

        invalidator.invalidate(sessionId);

        assertThat(fsKeys()).containsExactlyInAnyOrder("fs:session:" + other, "fs:item:" + otherItem,
                "fs:stock:" + otherItem, "fs:buyers:" + otherItem);
    }

    @Test
    void aSessionWithoutAnyKeyIsANoOp() {
        redis.delete(fsKeys());

        invalidator.invalidate(sessionId);

        assertThat(fsKeys()).isEmpty();
    }

    @Test
    void editingTheSessionThroughTheApiDeletesItsKeysAfterTheCommit() throws Exception {
        mvc.perform(asAdmin(json(put("/admin/sessions/" + sessionId),
                        body("name", "Tên mới", "startAt", START, "endAt", END, "version", 0))))
                .andExpect(status().isOk());

        assertThat(fixtures.sessionVersion(sessionId)).isEqualTo(1);
        assertThat(fsKeys()).isEmpty();
    }

    @Test
    void cancellingTheSessionThroughTheApiDeletesItsKeys() throws Exception {
        mvc.perform(asAdmin(json(post("/admin/sessions/" + sessionId + "/cancel"),
                        body("reason", "Hủy", "version", 0))))
                .andExpect(status().isOk());

        assertThat(fixtures.sessionStatus(sessionId)).isEqualTo("CANCELLED");
        assertThat(fsKeys()).isEmpty();
    }

    @Test
    void aRejectedEditLeavesTheKeysAlone() throws Exception {
        mvc.perform(asAdmin(json(put("/admin/sessions/" + sessionId),
                        body("name", "Tên", "startAt", START, "endAt", END, "version", 5))))
                .andExpect(status().isConflict());

        assertThat(fsKeys()).hasSize(7);
    }

    @Test
    void whenRedisIsDownTheEditStillSucceedsAndTheDatabaseIsChanged() throws Exception {
        pauseRedis();

        mvc.perform(asAdmin(json(put("/admin/sessions/" + sessionId),
                        body("name", "Tên mới", "startAt", START, "endAt", END, "version", 0))))
                .andExpect(status().isOk());
        mvc.perform(asAdmin(json(post("/admin/sessions/" + sessionId + "/cancel"),
                        body("reason", "Hủy khi Redis chết", "version", 1))))
                .andExpect(status().isOk());

        unpauseRedis();
        assertThat(fixtures.sessionStatus(sessionId)).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("SELECT name FROM flash_sale_sessions", String.class)).isEqualTo("Tên mới");
        // Không khẳng định về khóa Redis: lệnh xóa đã gửi tới container đang bị tạm dừng có thể vẫn được thực hiện khi bỏ tạm
        // dừng (client chỉ bỏ chờ sau 500 ms). Điều cần chứng minh là yêu cầu của Admin KHÔNG lỗi và database đã đổi.
    }
}
