package vn.giaodoan.flashsale.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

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
import org.springframework.test.web.servlet.MvcResult;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;

/**
 * Chồng khung giờ khi hai yêu cầu đến cùng lúc (tasks.md T024; FR-103, SC-001): lặp 50 lần, đúng MỘT yêu cầu thành công,
 * yêu cầu còn lại nhận {@code 409 SESSION_OVERLAP} (không phải {@code 500}), và chỉ còn một phiên chưa hủy trong khung giờ.
 * Đây là test đỏ của ĐỘT BIẾN M8 (bắt SQLSTATE {@code 23P01} của ràng buộc EXCLUDE).
 */
class SessionOverlapConcurrentTest extends FlashSaleIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-18T00:00:00Z");
    private static final int ROUNDS = 50;

    @BeforeEach
    void pinClock() {
        clock.setInstant(NOW);
    }

    private MvcResult create(String name, String start, String end) throws Exception {
        return mvc.perform(asAdmin(json(post("/admin/sessions"),
                body("name", name, "startAt", start, "endAt", end)))).andReturn();
    }

    /** Chạy hai việc cùng lúc (chốt bằng CountDownLatch) và trả kết quả theo thứ tự đã đưa vào. */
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

    private static int statusOf(MvcResult result) {
        return result.getResponse().getStatus();
    }

    private static String codeOf(MvcResult result) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), "$.code");
    }

    @Test
    void twoConcurrentCreatesOfTheSameFrameLeaveExactlyOneSession() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            jdbc.update("DELETE FROM flash_sale_sessions");

            List<MvcResult> results = race(List.of(
                    () -> create("Người một", "2026-12-20T10:00:00Z", "2026-12-20T11:00:00Z"),
                    () -> create("Người hai", "2026-12-20T10:30:00Z", "2026-12-20T11:30:00Z")));

            long created = results.stream().filter(r -> statusOf(r) == 201).count();
            long rejected = results.stream().filter(r -> statusOf(r) == 409).count();
            assertThat(created).as("vòng %d: số yêu cầu thành công", round).isEqualTo(1);
            assertThat(rejected).as("vòng %d: số yêu cầu bị từ chối 409", round).isEqualTo(1);
            for (MvcResult result : results) {
                if (statusOf(result) == 409) {
                    assertThat(codeOf(result)).isEqualTo("SESSION_OVERLAP");
                }
                assertThat(statusOf(result)).as("không bao giờ lỗi hệ thống").isNotEqualTo(500);
            }
            assertThat(jdbc.queryForObject("SELECT count(*) FROM flash_sale_sessions WHERE status <> 'CANCELLED'",
                    Integer.class)).as("vòng %d: số phiên chưa hủy", round).isEqualTo(1);
        }
    }

    @Test
    void aCreateRacingAnEditIntoTheSameFrameLeavesNoOverlap() throws Exception {
        for (int round = 0; round < 20; round++) {
            jdbc.update("DELETE FROM flash_sale_sessions");
            long other = fixtures.insertSession("Phiên khác", Instant.parse("2026-12-20T14:00:00Z"),
                    Instant.parse("2026-12-20T15:00:00Z"), "SCHEDULED");

            List<MvcResult> results = race(List.of(
                    () -> create("Phiên mới", "2026-12-20T10:00:00Z", "2026-12-20T11:00:00Z"),
                    () -> mvc.perform(asAdmin(json(put("/admin/sessions/" + other), body("name", "Phiên khác",
                            "startAt", "2026-12-20T10:30:00Z", "endAt", "2026-12-20T11:30:00Z", "version", 0))))
                            .andReturn()));

            long ok = results.stream().filter(r -> statusOf(r) == 200 || statusOf(r) == 201).count();
            assertThat(ok).as("vòng %d: đúng một bên thành công", round).isEqualTo(1);
            for (MvcResult result : results) {
                assertThat(statusOf(result)).as("không bao giờ lỗi hệ thống").isNotEqualTo(500);
                if (statusOf(result) == 409) {
                    assertThat(codeOf(result)).isEqualTo("SESSION_OVERLAP");
                }
            }
            assertThat(jdbc.queryForObject("""
                    SELECT count(*) FROM flash_sale_sessions a JOIN flash_sale_sessions b ON a.id < b.id
                    WHERE a.status <> 'CANCELLED' AND b.status <> 'CANCELLED'
                      AND a.start_at < b.end_at AND b.start_at < a.end_at""", Integer.class)).isZero();
        }
    }
}
