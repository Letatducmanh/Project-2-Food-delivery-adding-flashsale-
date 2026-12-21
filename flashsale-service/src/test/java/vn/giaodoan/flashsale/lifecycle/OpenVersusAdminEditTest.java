package vn.giaodoan.flashsale.lifecycle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Mở phiên đua với Admin (tasks.md T061; FR-104, FR-105, FR-305; research.md D190, D196), ba phương thức.
 *
 * <p>(1) <b>TEST PHÒNG THỦ</b> cho điều kiện {@code version} của câu {@code UPDATE} mở: dùng seam {@link LifecycleHook}
 * (chạy sau {@code SessionLoader.load}, trước giao dịch mở), test tăng {@code version} của phiên bằng JDBC. Với đường hợp
 * lệ điều kiện {@code version} là THỪA: Admin không sửa được phiên đã tới giờ bắt đầu qua API (PUT bắt buộc {@code startAt}
 * mới ở tương lai nên điều kiện {@code start_at <= :now} chặn trước), còn hủy thì điều kiện {@code status} chặn. Test này là
 * test đỏ của biến thể (b) TÙY CHỌN của ĐỘT BIẾN M5. (2) Đua thật, không seam. (3) Hủy trong seam.
 */
@Import(RecordingLifecycleHookConfig.class)
class OpenVersusAdminEditTest extends LifecycleTestBase {

    @Autowired
    private RecordingLifecycleHookConfig.Recording hook;

    @BeforeEach
    void clearTheSeam() {
        hook.clear();
    }

    // ---------------------------------------------------------------- (1) test phòng thủ cho điều kiện version

    @Test
    void aVersionChangedBetweenTheLoadAndTheOpenMakesTheOpenUpdateTouchZeroRowsThenTheNextRunOpensNormally() {
        approvedItem(901, 10);
        hook.actOnNextLoads(id -> jdbc.update("UPDATE flash_sale_sessions SET version = version + 1 WHERE id = ?", id));

        LifecycleSummary first = lifecycle.runOnce(START);

        assertThat(statusOf(sessionId)).as("UPDATE mở nhận 0 dòng: vẫn SCHEDULED").isEqualTo("SCHEDULED");
        assertThat(first.opened()).isZero();
        assertThat(first.failedSessionIds()).isEmpty();
        assertThat(fixtures.outboxCount()).as("không có dòng outbox của lượt mở không thành công").isZero();
        assertThat(fixtures.sessionVersion(sessionId)).isEqualTo(1);

        hook.clear();
        LifecycleSummary second = lifecycle.runOnce(START.plusSeconds(5));

        assertThat(statusOf(sessionId)).isEqualTo("ACTIVE");
        assertThat(second.opened()).isEqualTo(1);
        assertThat(fixtures.outboxCount()).isEqualTo(1);
        assertThat(fixtures.sessionVersion(sessionId)).isEqualTo(2);
    }

    // ---------------------------------------------------------------- (3) hủy trong seam

    @Test
    void aCancellationBetweenTheLoadAndTheOpenLeavesTheSessionCancelledWithNoEventAndNoKeys() throws Exception {
        approvedItem(901, 10);
        hook.actOnNextLoads(id -> {
            try {
                mvc.perform(asAdmin(json(post("/admin/sessions/" + id + "/cancel"),
                                body("reason", "Hủy giữa nạp và mở", "version", 0))))
                        .andExpect(status().isOk());
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        });

        LifecycleSummary summary = lifecycle.runOnce(START);

        assertThat(statusOf(sessionId)).isEqualTo("CANCELLED");
        assertThat(summary.opened()).isZero();
        assertThat(summary.failedSessionIds()).isEmpty();
        assertThat(fixtures.outboxCount()).as("không có sự kiện mở cho phiên đã hủy").isZero();
        assertThat(fsKeys()).as("khóa Redis được dọn sau khi hủy").isEmpty();
    }

    // ---------------------------------------------------------------- (2) đua thật, không seam

    private static List<MvcResult> race(List<Callable<MvcResult>> jobs) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(jobs.size());
        try {
            CountDownLatch ready = new CountDownLatch(jobs.size());
            CountDownLatch go = new CountDownLatch(1);
            List<Future<MvcResult>> futures = new ArrayList<>();
            for (Callable<MvcResult> job : jobs) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await();
                    return job.call();
                }));
            }
            ready.await();
            go.countDown();
            List<MvcResult> results = new ArrayList<>();
            for (Future<MvcResult> future : futures) {
                results.add(future.get());
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void anAdminEditRacingTheOpenIsEitherAppliedBeforeOrRejectedAfterNeverBothAndNeverAStaleActiveSession()
            throws Exception {
        Instant now = START.plusSeconds(1);
        Instant newStart = START.plus(Duration.ofHours(2));
        Instant newEnd = newStart.plus(Duration.ofHours(1));
        for (int round = 0; round < 50; round++) {
            jdbc.update("DELETE FROM flash_sale_items");
            jdbc.update("DELETE FROM outbox_events");
            jdbc.update("DELETE FROM flash_sale_sessions");
            redis.getConnectionFactory().getConnection().serverCommands().flushAll();
            long id = fixtures.insertSession("Phiên", START, END, "SCHEDULED");
            RESTAURANT.putSellableDish(901, RESTAURANT_ID, "Món 901", 50_000);
            fixtures.insertItem(id, 901, RESTAURANT_ID, MERCHANT, 10, "APPROVED");

            List<MvcResult> results = race(List.of(
                    () -> mvc.perform(asAdmin(json(put("/admin/sessions/" + id), body("name", "Phiên đã sửa",
                            "startAt", newStart.toString(), "endAt", newEnd.toString(), "version", 0)))).andReturn(),
                    () -> {
                        lifecycle.runOnce(now);
                        return null;
                    }));

            int editStatus = results.get(0).getResponse().getStatus();
            String status = statusOf(id);
            assertThat(editStatus).as("vòng %d: sửa không lỗi hệ thống", round).isIn(200, 409);
            if (editStatus == 200) {
                assertThat(status).as("vòng %d: sửa thành công thì phiên không bao giờ ACTIVE", round)
                        .isEqualTo("SCHEDULED");
                assertThat(fixtures.outboxCount()).as("vòng %d: không có outbox của lượt mở không thành công", round)
                        .isZero();
            } else {
                assertThat((String) JsonPath.read(results.get(0).getResponse().getContentAsString(), "$.code"))
                        .as("vòng %d: sửa bị từ chối", round).isIn("SESSION_NOT_SCHEDULED", "VERSION_CONFLICT");
                assertThat(status).as("vòng %d: sửa bị từ chối vì phiên đã mở", round).isEqualTo("ACTIVE");
                assertThat(fixtures.outboxCount()).isEqualTo(1);
                assertThat(redis.opsForHash().get("fs:session:" + id, "startAt"))
                        .as("vòng %d: phiên ACTIVE không lệch giờ so với database", round)
                        .isEqualTo(Long.toString(START.toEpochMilli()));
            }
        }
    }
}
