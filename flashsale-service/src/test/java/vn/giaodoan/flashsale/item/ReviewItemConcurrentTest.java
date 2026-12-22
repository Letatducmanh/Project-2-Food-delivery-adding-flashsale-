package vn.giaodoan.flashsale.item;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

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
 * Hai Admin xử lý cùng một đăng ký đồng thời (tasks.md T041; FR-211, SC-003; research.md D190): lặp 50 lần, đúng một bên
 * thành công ({@code 200}), bên kia {@code 409 ITEM_ALREADY_REVIEWED}; trạng thái cuối khớp bên thắng, không bị ghi đè.
 */
class ReviewItemConcurrentTest extends FlashSaleIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-18T00:00:00Z");

    @BeforeEach
    void pinClock() {
        clock.setInstant(NOW);
    }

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

    private MvcResult approve(long itemId) throws Exception {
        return mvc.perform(asAdmin(post("/admin/items/" + itemId + "/approve"))).andReturn();
    }

    private MvcResult reject(long itemId) throws Exception {
        return mvc.perform(asAdmin(json(post("/admin/items/" + itemId + "/reject"), body("reason", "Từ chối"))))
                .andReturn();
    }

    @Test
    void twoAdminsOnTheSameRegistrationLeaveExactlyOneWinnerWhoseResultIsNeverOverwritten() throws Exception {
        for (int round = 0; round < 50; round++) {
            jdbc.update("DELETE FROM flash_sale_items");
            jdbc.update("DELETE FROM flash_sale_sessions");
            long sessionId = fixtures.insertSession("Phiên", Instant.parse("2026-12-20T05:00:00Z"),
                    Instant.parse("2026-12-20T06:00:00Z"), "SCHEDULED");
            long itemId = fixtures.insertItem(sessionId, 901, 144, 77, 100, "PENDING");
            boolean approveVsReject = round % 2 == 1;

            List<MvcResult> results = race(approveVsReject
                    ? List.of(() -> approve(itemId), () -> reject(itemId))
                    : List.of(() -> approve(itemId), () -> approve(itemId)));

            long ok = results.stream().filter(r -> r.getResponse().getStatus() == 200).count();
            long conflicts = results.stream().filter(r -> r.getResponse().getStatus() == 409).count();
            assertThat(ok).as("vòng %d: số bên thành công", round).isEqualTo(1);
            assertThat(conflicts).as("vòng %d: số bên nhận 409", round).isEqualTo(1);
            MvcResult winner = results.stream().filter(r -> r.getResponse().getStatus() == 200).findFirst().orElseThrow();
            MvcResult loser = results.stream().filter(r -> r.getResponse().getStatus() == 409).findFirst().orElseThrow();
            assertThat((String) JsonPath.read(loser.getResponse().getContentAsString(), "$.code"))
                    .isEqualTo("ITEM_ALREADY_REVIEWED");
            String finalStatus = jdbc.queryForObject("SELECT status FROM flash_sale_items", String.class);
            assertThat(finalStatus).as("vòng %d: trạng thái cuối khớp bên thắng", round)
                    .isEqualTo(JsonPath.read(winner.getResponse().getContentAsString(), "$.status"));
            assertThat(jdbc.queryForObject("SELECT version FROM flash_sale_items", Integer.class))
                    .as("vòng %d: chỉ một lần ghi", round).isEqualTo(1);
        }
    }
}
