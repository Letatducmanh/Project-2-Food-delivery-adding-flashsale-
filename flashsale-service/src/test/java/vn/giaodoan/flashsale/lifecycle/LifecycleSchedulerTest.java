package vn.giaodoan.flashsale.lifecycle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;

/**
 * Bộ lập lịch THẬT (tasks.md T067; FR-301, FR-307, SC-005; research.md D191): bật {@code app.flashsale.lifecycle.enabled},
 * {@code interval} 200 ms, ĐỒNG HỒ THẬT. Phiên đến giờ được mở và đóng mà KHÔNG gọi {@code runOnce} thủ công; độ trễ không
 * vượt {@code interval} cộng biên độ 10 giây (SC-005); scheduler chạy trên luồng riêng nên không chặn yêu cầu HTTP khi lượt
 * quét đang chậm. Đây là lớp test DUY NHẤT được dùng {@code Thread.sleep} để chờ giờ (D202).
 */
// DirtiesContext: đóng ngữ cảnh sau lớp này để scheduler 200 ms không tiếp tục chạy trên database dùng chung của các lớp test khác
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {"app.flashsale.lifecycle.enabled=true", "app.flashsale.lifecycle.interval=200ms"})
class LifecycleSchedulerTest extends FlashSaleIntegrationTest {

    private static final Duration SC005_BOUND = Duration.ofMillis(200).plusSeconds(10);

    @Autowired
    private ApplicationContext context;

    /** Chờ tối đa {@code timeout} cho tới khi phiên có trạng thái {@code expected}; trả thời điểm đầu tiên quan sát thấy. */
    private Instant awaitStatus(long sessionId, String expected, Duration timeout) throws InterruptedException {
        Instant deadline = Instant.now().plus(timeout);
        while (Instant.now().isBefore(deadline)) {
            if (expected.equals(fixtures.sessionStatus(sessionId))) {
                return Instant.now();
            }
            Thread.sleep(25);
        }
        throw new AssertionError("phiên " + sessionId + " không thành " + expected + " sau " + timeout + ", hiện là "
                + fixtures.sessionStatus(sessionId));
    }

    @Test
    void theRealSchedulerBeanExistsWhenEnabled() {
        assertThat(context.getBeansOfType(LifecycleScheduler.class)).hasSize(1);
    }

    @Test
    void aSessionIsOpenedAndThenClosedByTheSchedulerAloneWithinTheBound() throws Exception {
        Instant start = Instant.now().plusSeconds(3);
        Instant end = start.plusSeconds(4);
        long id = fixtures.insertSession("Phiên tự động", start, end, "SCHEDULED");
        RESTAURANT.putOpenRestaurant(144, "Bún Chả Hàng Mành", 77, 15_000).putSellableDish(901, 144, "Bún chả",
                50_000);
        fixtures.insertItem(id, 901, 144, 77, 10, "APPROVED");

        Instant openedAt = awaitStatus(id, "ACTIVE", Duration.ofSeconds(20));
        Instant endedAt = awaitStatus(id, "ENDED", Duration.ofSeconds(20));

        assertThat(Duration.between(start, openedAt)).as("độ trễ mở so với giờ bắt đầu").isLessThan(SC005_BOUND);
        assertThat(Duration.between(end, endedAt)).as("độ trễ đóng so với giờ kết thúc").isLessThan(SC005_BOUND);
        assertThat(Duration.between(start, openedAt)).as("không mở trước giờ").isGreaterThanOrEqualTo(Duration.ZERO);
        assertThat(fixtures.outboxCount()).as("đúng một sự kiện mở dù scheduler chạy nhiều lượt").isEqualTo(1);
        assertThat(redis.hasKey("fs:session:" + id)).as("đóng phiên không xóa khóa Redis").isTrue();
    }

    @Test
    void aSlowRunDoesNotBlockHttpRequestsBecauseTheSchedulerRunsOnItsOwnThread() throws Exception {
        Instant start = Instant.now().plusSeconds(1);
        long id = fixtures.insertSession("Phiên chậm", start, start.plusSeconds(30), "SCHEDULED");
        RESTAURANT.putOpenRestaurant(144, "Bún Chả Hàng Mành", 77, 15_000).putSellableDish(901, 144, "Bún chả",
                50_000);
        fixtures.insertItem(id, 901, 144, 77, 10, "APPROVED");
        RESTAURANT.delayMillis(1_500);

        Thread.sleep(1_300); // chờ tới khi phiên đến giờ và lượt nạp chậm đang chạy
        long begin = System.nanoTime();
        mvc.perform(asAdmin(get("/admin/sessions"))).andExpect(status().isOk());
        long elapsedMillis = (System.nanoTime() - begin) / 1_000_000;

        assertThat(elapsedMillis).as("yêu cầu HTTP không phải chờ lượt quét chậm").isLessThan(1_000);
        awaitStatus(id, "ACTIVE", Duration.ofSeconds(20));
    }
}

/**
 * Với cấu hình mặc định của profile test ({@code enabled=false}) KHÔNG có bộ lập lịch: phiên đến giờ không được mở nếu không
 * gọi {@code runOnce} (tasks.md T067).
 */
class LifecycleSchedulerDisabledTest extends FlashSaleIntegrationTest {

    @Autowired
    private ApplicationContext context;

    @Test
    void whenDisabledThereIsNoSchedulerBeanAndADueSessionStaysScheduled() throws Exception {
        Instant start = Instant.now().plusSeconds(1);
        long id = fixtures.insertSession("Không tự mở", start, start.plusSeconds(30), "SCHEDULED");

        Thread.sleep(2_500);

        assertThat(context.getBeansOfType(LifecycleScheduler.class)).isEmpty();
        assertThat(fixtures.sessionStatus(id)).isEqualTo("SCHEDULED");
        assertThat(fixtures.outboxCount()).isZero();
    }
}
