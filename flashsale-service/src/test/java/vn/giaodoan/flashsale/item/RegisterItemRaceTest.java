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
 * Đăng ký đồng thời (tasks.md T039; FR-205; research.md D190): hai yêu cầu cho cùng món cùng phiên, lặp 50 lần, đúng một
 * {@code 201}, bên kia {@code 409 ITEM_ALREADY_REGISTERED} (từ ràng buộc {@code uq_flash_sale_items_session_dish}, không
 * {@code 500}). Và đăng ký đua với việc Admin hủy phiên: số bản ghi khớp kết quả, không {@code 500}.
 */
class RegisterItemRaceTest extends FlashSaleIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-18T00:00:00Z");

    @BeforeEach
    void seed() {
        clock.setInstant(NOW);
        RESTAURANT.putOpenRestaurant(144, "Bún Chả Hàng Mành", 77, 15_000)
                .putSellableDish(901, 144, "Bún chả", 45_000);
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

    private MvcResult register(long sessionId) throws Exception {
        return mvc.perform(asMerchant(77, json(post("/merchant/items"), body("sessionId", sessionId, "dishId", 901,
                "salePrice", 29_000, "totalQuantity", 100)))).andReturn();
    }

    @Test
    void twoConcurrentRegistrationsOfTheSameDishLeaveExactlyOneRow() throws Exception {
        for (int round = 0; round < 50; round++) {
            jdbc.update("DELETE FROM flash_sale_items");
            jdbc.update("DELETE FROM flash_sale_sessions");
            long sessionId = fixtures.insertSession("Phiên", Instant.parse("2026-12-20T05:00:00Z"),
                    Instant.parse("2026-12-20T06:00:00Z"), "SCHEDULED");

            List<MvcResult> results = race(List.of(() -> register(sessionId), () -> register(sessionId)));

            long created = results.stream().filter(r -> r.getResponse().getStatus() == 201).count();
            long conflicts = results.stream().filter(r -> r.getResponse().getStatus() == 409).count();
            assertThat(created).as("vòng %d: số đăng ký thành công", round).isEqualTo(1);
            assertThat(conflicts).as("vòng %d: số bên nhận 409", round).isEqualTo(1);
            for (MvcResult result : results) {
                if (result.getResponse().getStatus() == 409) {
                    assertThat((String) JsonPath.read(result.getResponse().getContentAsString(), "$.code"))
                            .isEqualTo("ITEM_ALREADY_REGISTERED");
                }
            }
            assertThat(jdbc.queryForObject("SELECT count(*) FROM flash_sale_items", Integer.class)).isEqualTo(1);
        }
    }

    @Test
    void aRegistrationRacingTheCancellationOfTheSessionIsEitherStoredOrRejectedNeverBroken() throws Exception {
        RESTAURANT.delayMillis(30);
        for (int round = 0; round < 20; round++) {
            jdbc.update("DELETE FROM flash_sale_items");
            jdbc.update("DELETE FROM flash_sale_sessions");
            long sessionId = fixtures.insertSession("Phiên", Instant.parse("2026-12-20T05:00:00Z"),
                    Instant.parse("2026-12-20T06:00:00Z"), "SCHEDULED");

            List<MvcResult> results = race(List.of(
                    () -> register(sessionId),
                    () -> mvc.perform(asAdmin(json(post("/admin/sessions/" + sessionId + "/cancel"),
                            body("reason", "Hủy cùng lúc", "version", 0)))).andReturn()));

            for (MvcResult result : results) {
                assertThat(result.getResponse().getStatus()).as("vòng %d: không lỗi hệ thống", round)
                        .isIn(200, 201, 409);
            }
            int stored = jdbc.queryForObject("SELECT count(*) FROM flash_sale_items", Integer.class);
            assertThat(stored).as("vòng %d: bản ghi khớp kết quả đăng ký", round)
                    .isEqualTo(results.get(0).getResponse().getStatus() == 201 ? 1 : 0);
            if (results.get(0).getResponse().getStatus() == 409) {
                assertThat((String) JsonPath.read(results.get(0).getResponse().getContentAsString(), "$.code"))
                        .isEqualTo("SESSION_NOT_SCHEDULED");
            }
        }
    }
}
