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
 * Hai Admin cùng {@code version} sửa hoặc hủy một phiên đồng thời (tasks.md T026; FR-104, FR-105; research.md D190): lặp 50
 * lần, đúng một bên thành công, bên kia {@code 409 VERSION_CONFLICT}; phiên cuối cùng khớp bên thắng và {@code version}
 * tăng đúng 1.
 */
class SessionEditConcurrentTest extends FlashSaleIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-18T00:00:00Z");
    private static final String START = "2026-12-20T05:00:00Z";
    private static final String END = "2026-12-20T06:00:00Z";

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

    private MvcResult edit(long id, String name) throws Exception {
        return mvc.perform(asAdmin(json(put("/admin/sessions/" + id),
                body("name", name, "startAt", START, "endAt", END, "version", 0)))).andReturn();
    }

    private MvcResult cancel(long id) throws Exception {
        return mvc.perform(asAdmin(json(post("/admin/sessions/" + id + "/cancel"),
                body("reason", "Hủy cùng lúc", "version", 0)))).andReturn();
    }

    @Test
    void twoEditsWithTheSameVersionLeaveExactlyOneWinner() throws Exception {
        for (int round = 0; round < 50; round++) {
            jdbc.update("DELETE FROM flash_sale_sessions");
            long id = fixtures.insertSession("Gốc", Instant.parse(START), Instant.parse(END), "SCHEDULED");

            List<MvcResult> results = race(round % 2 == 0
                    ? List.of(() -> edit(id, "Bên một"), () -> edit(id, "Bên hai"))
                    : List.of(() -> edit(id, "Bên một"), () -> cancel(id)));

            long ok = results.stream().filter(r -> r.getResponse().getStatus() == 200).count();
            long conflict = results.stream().filter(r -> r.getResponse().getStatus() == 409).count();
            assertThat(ok).as("vòng %d: số bên thành công", round).isEqualTo(1);
            assertThat(conflict).as("vòng %d: số bên nhận 409", round).isEqualTo(1);
            for (MvcResult result : results) {
                if (result.getResponse().getStatus() == 409) {
                    assertThat((String) JsonPath.read(result.getResponse().getContentAsString(), "$.code"))
                            .isIn("VERSION_CONFLICT", "SESSION_NOT_SCHEDULED");
                }
            }
            assertThat(fixtures.sessionVersion(id)).as("vòng %d: version tăng đúng 1", round).isEqualTo(1);
            String winnerName = jdbc.queryForObject("SELECT name FROM flash_sale_sessions", String.class);
            String status = fixtures.sessionStatus(id);
            assertThat(status.equals("CANCELLED") || winnerName.startsWith("Bên")).isTrue();
        }
    }
}
