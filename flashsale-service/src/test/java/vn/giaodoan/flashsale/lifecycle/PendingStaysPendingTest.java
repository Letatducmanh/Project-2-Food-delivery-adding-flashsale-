package vn.giaodoan.flashsale.lifecycle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;

import org.junit.jupiter.api.Test;

/**
 * Đăng ký {@code PENDING} giữ nguyên khi phiên mở, kết thúc hoặc bị hủy (tasks.md T065; FR-214, SC-013): 100% vẫn
 * {@code PENDING}, vẫn hiện trong danh sách của Admin và Merchant kèm trạng thái phiên đúng, và KHÔNG được nạp.
 */
class PendingStaysPendingTest extends LifecycleTestBase {

    private long pendingIn(long session, long dishId) {
        RESTAURANT.putSellableDish(dishId, RESTAURANT_ID, "Món " + dishId, 50_000);
        return fixtures.insertItem(session, dishId, RESTAURANT_ID, MERCHANT, 10, "PENDING");
    }

    private void assertPendingAndListed(long session, long item, String sessionStatus) throws Exception {
        assertThat(jdbc.queryForObject("SELECT status FROM flash_sale_items WHERE id = ?", String.class, item))
                .isEqualTo("PENDING");
        assertThat(jdbc.queryForObject("SELECT version FROM flash_sale_items WHERE id = ?", Integer.class, item))
                .as("không bị ghi lần nào").isZero();
        mvc.perform(asAdmin(get("/admin/sessions/" + session + "/items?status=PENDING")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(item))
                .andExpect(jsonPath("$.content[0].sessionStatus").value(sessionStatus));
        mvc.perform(asMerchant(MERCHANT, get("/merchant/items?sessionId=" + session)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(item))
                .andExpect(jsonPath("$.content[0].status").value("PENDING"))
                .andExpect(jsonPath("$.content[0].sessionStatus").value(sessionStatus));
        assertThat(redis.hasKey("fs:item:" + item)).as("đăng ký PENDING không được nạp").isFalse();
        assertThat(redis.hasKey("fs:stock:" + item)).isFalse();
    }

    @Test
    void aPendingRegistrationStaysPendingWhenTheSessionOpensAndWhenItEnds() throws Exception {
        approvedItem(901, 10);
        long pending = pendingIn(sessionId, 902);

        lifecycle.runOnce(START);
        assertPendingAndListed(sessionId, pending, "ACTIVE");

        lifecycle.runOnce(END);
        assertPendingAndListed(sessionId, pending, "ENDED");
    }

    @Test
    void aPendingRegistrationStaysPendingWhenTheSessionIsCancelled() throws Exception {
        long pending = pendingIn(sessionId, 902);

        mvc.perform(asAdmin(json(post("/admin/sessions/" + sessionId + "/cancel"),
                        body("reason", "Hủy phiên", "version", 0))))
                .andExpect(status().isOk());

        assertPendingAndListed(sessionId, pending, "CANCELLED");
    }

    @Test
    void aPendingRegistrationInASessionThatNeverOpenedStaysPendingWhenItEndsDirectly() throws Exception {
        long pending = pendingIn(sessionId, 902);

        lifecycle.runOnce(END.plus(Duration.ofMinutes(1)));

        assertThat(statusOf(sessionId)).isEqualTo("ENDED");
        assertPendingAndListed(sessionId, pending, "ENDED");
    }

    @Test
    void anAdminCannotReviewItAnymoreAfterTheSessionLeavesScheduled() throws Exception {
        long pending = pendingIn(sessionId, 902);
        lifecycle.runOnce(START);

        mvc.perform(asAdmin(post("/admin/items/" + pending + "/approve")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SESSION_NOT_SCHEDULED"));
        assertPendingAndListed(sessionId, pending, "ACTIVE");
    }
}
