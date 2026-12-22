package vn.giaodoan.flashsale.lifecycle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;

import org.junit.jupiter.api.Test;

/**
 * Duyệt muộn = nạp bổ sung, không chặn duyệt (tasks.md T064; FR-316, điều kiện 1 của plan; research.md D196): đăng ký được
 * duyệt khi phiên đã nạp xong mà còn {@code SCHEDULED} thì lượt quét kế tiếp nạp bổ sung riêng món đó, KHÔNG đụng khóa của món
 * đã nạp; duyệt ngay trước giờ mở thì lượt mở nạp trước khi mở.
 */
class LateApprovalTest extends LifecycleTestBase {

    @Test
    void anApprovalAfterThePreloadIsLoadedByTheNextRunWithoutTouchingTheItemsAlreadyLoaded() throws Exception {
        long loaded = approvedItem(901, 10);
        lifecycle.runOnce(START.minus(Duration.ofMinutes(2)));
        redis.opsForValue().decrement("fs:stock:" + loaded, 4);
        RESTAURANT.putSellableDish(902, RESTAURANT_ID, "Món 902", 50_000);
        long late = fixtures.insertItem(sessionId, 902, RESTAURANT_ID, MERCHANT, 25, "PENDING");

        mvc.perform(asAdmin(post("/admin/items/" + late + "/approve"))).andExpect(status().isOk());
        assertThat(redis.hasKey("fs:item:" + late)).as("API duyệt không tự nạp").isFalse();
        LifecycleSummary summary = lifecycle.runOnce(START.minus(Duration.ofMinutes(1)));

        assertThat(summary.loaded()).isEqualTo(1);
        assertThat(redis.opsForValue().get("fs:stock:" + late)).isEqualTo("25");
        assertThat(redis.opsForHash().get("fs:item:" + late, "dishId")).isEqualTo("902");
        assertThat(redis.opsForValue().get("fs:stock:" + loaded)).as("món đã nạp không bị đụng").isEqualTo("6");
        assertThat(statusOf(sessionId)).isEqualTo("SCHEDULED");
    }

    @Test
    void anApprovalRightBeforeTheOpenIsLoadedByTheOpeningRunItself() throws Exception {
        approvedItem(901, 10);
        lifecycle.runOnce(START.minus(Duration.ofMinutes(2)));
        RESTAURANT.putSellableDish(902, RESTAURANT_ID, "Món 902", 50_000);
        long late = fixtures.insertItem(sessionId, 902, RESTAURANT_ID, MERCHANT, 7, "PENDING");
        mvc.perform(asAdmin(post("/admin/items/" + late + "/approve"))).andExpect(status().isOk());

        LifecycleSummary summary = lifecycle.runOnce(START);

        assertThat(summary.opened()).isEqualTo(1);
        assertThat(statusOf(sessionId)).isEqualTo("ACTIVE");
        assertThat(redis.opsForValue().get("fs:stock:" + late)).isEqualTo("7");
        assertThat(payloadOf(onlyOutboxRow()).get("itemCount").asInt()).isEqualTo(2);
    }

    @Test
    void approvalIsNeverBlockedWhileTheSessionIsScheduledEvenIfTheSessionIsAlreadyLoaded() throws Exception {
        approvedItem(901, 10);
        lifecycle.runOnce(START.minus(Duration.ofMinutes(1)));
        long late = fixtures.insertItem(sessionId, 902, RESTAURANT_ID, MERCHANT, 7, "PENDING");

        mvc.perform(asAdmin(post("/admin/items/" + late + "/approve"))).andExpect(status().isOk());
    }
}
