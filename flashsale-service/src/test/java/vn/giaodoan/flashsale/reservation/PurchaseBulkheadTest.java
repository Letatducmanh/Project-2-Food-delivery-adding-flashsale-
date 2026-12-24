package vn.giaodoan.flashsale.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;
import vn.giaodoan.flashsale.support.ScriptSpyConfig;
import vn.giaodoan.flashsale.support.ScriptSpyRedisTemplate;

/**
 * Bulkhead của đường mua (tính năng 014, T050, kịch bản C6; US2-4, FR-202): đủ số đang xử lý thì yêu cầu kế tiếp bị từ
 * chối NGAY, không chạm Redis, các đường khác vẫn phục vụ. Đây là test đỏ của đột biến B1.
 */
@Import(ScriptSpyConfig.class)
@TestPropertySource(properties = {"app.flashsale.purchase.max-concurrent=5",
        "app.flashsale.purchase.readback.lock-timeout=30s"})
class PurchaseBulkheadTest extends FlashSaleIntegrationTest {

    private static final int SLOTS = 5;
    private static final int REQUESTS = 20;

    @MockitoSpyBean
    private ReservationWriter writer;

    @Autowired
    private ScriptSpyRedisTemplate spy;

    private record Answer(int status, String body) {
    }

    private Answer buy(long customer, long itemId) throws Exception {
        String order = body("itemId", itemId, "quantity", 1, "recipientName", "A", "recipientPhone", "0901234567",
                "deliveryStreet", "1", "deliveryWard", "B", "deliveryProvince", "C");
        var response = mvc.perform(asCustomer(customer, json(post("/reservations"), order))).andReturn().getResponse();
        return new Answer(response.getStatus(), response.getContentAsString(StandardCharsets.UTF_8));
    }

    @Test
    void onlyTheConfiguredNumberRunAndTheRestAreRefusedAtOnce() throws Exception {
        ActiveSession session = activeSession();
        try (ExecutorService pool = Executors.newFixedThreadPool(REQUESTS)) {
            for (int round = 0; round < 5; round++) {
                oneRound(pool, loadedItem(session, 900 + round, 100, 1, null));
            }
        }
    }

    private void oneRound(ExecutorService pool, long itemId) throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        doAnswer(call -> {
            release.await(60, TimeUnit.SECONDS);
            return call.callRealMethod();
        }).when(writer).write(anyLong(), any(), any(), any());
        spy.resetCounts();

        List<Future<Answer>> answers = new ArrayList<>();
        try {
            CountDownLatch start = new CountDownLatch(1);
            for (int i = 0; i < REQUESTS; i++) {
                long customer = 1000 + i;
                answers.add(pool.submit(() -> {
                    start.await();
                    return buy(customer, itemId);
                }));
            }
            start.countDown();

            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
            while (done(answers) < REQUESTS - SLOTS && System.nanoTime() < deadline) {
                Thread.sleep(20);
            }
            assertThat(done(answers)).as("bị từ chối ngay trong khi các yêu cầu kia còn đang chạy")
                    .isEqualTo(REQUESTS - SLOTS);
            for (Future<Answer> answer : answers) {
                if (answer.isDone()) {
                    assertThat(answer.get().status()).isEqualTo(503);
                    assertThat(answer.get().body()).contains("PURCHASE_BUSY");
                }
            }
            assertThat(spy.reserves()).as("yêu cầu bị từ chối không chạm Redis").isEqualTo(SLOTS);
            assertThat(redis.opsForValue().get("fs:stock:" + itemId)).isEqualTo(Integer.toString(100 - SLOTS));
            assertThat(mvc.perform(get("/sessions")).andReturn().getResponse().getStatus()).isEqualTo(200);
        } finally {
            release.countDown();
        }

        int created = 0;
        for (Future<Answer> answer : answers) {
            if (answer.get(30, TimeUnit.SECONDS).status() == 201) {
                created++;
            }
        }
        assertThat(created).isEqualTo(SLOTS);
        // có chỗ trống thì yêu cầu kế tiếp chạy
        assertThat(buy(2000, itemId).status()).isEqualTo(201);
    }

    private static long done(List<Future<Answer>> answers) {
        return answers.stream().filter(Future::isDone).count();
    }
}
