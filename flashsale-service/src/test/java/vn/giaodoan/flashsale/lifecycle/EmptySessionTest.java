package vn.giaodoan.flashsale.lifecycle;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * Phiên không có món vẫn mở và đóng bình thường (tasks.md T058; FR-314; research.md D199): không có điều kiện "tối thiểu một
 * món"; sự kiện mở vẫn được ghi với {@code itemCount: 0}.
 */
class EmptySessionTest extends LifecycleTestBase {

    @Test
    void aSessionWithNoRegistrationsOpensAndEndsAndTheEventSaysZeroItems() {
        lifecycle.runOnce(START);

        assertThat(statusOf(sessionId)).isEqualTo("ACTIVE");
        assertThat(payloadOf(onlyOutboxRow()).get("itemCount").asInt()).isZero();
        assertThat(fsKeys()).containsExactly("fs:session:" + sessionId);

        lifecycle.runOnce(END);

        assertThat(statusOf(sessionId)).isEqualTo("ENDED");
        assertThat(fixtures.outboxCount()).as("đóng phiên không thêm sự kiện").isEqualTo(1);
    }

    @Test
    void aSessionWithOnlyPendingOrRejectedRegistrationsOpensWithZeroItems() {
        RESTAURANT.putSellableDish(902, RESTAURANT_ID, "Món 902", 50_000).putSellableDish(903, RESTAURANT_ID,
                "Món 903", 50_000);
        fixtures.insertItem(sessionId, 902, RESTAURANT_ID, MERCHANT, 10, "PENDING");
        fixtures.insertItem(sessionId, 903, RESTAURANT_ID, MERCHANT, 10, "REJECTED");

        lifecycle.runOnce(START);

        assertThat(statusOf(sessionId)).isEqualTo("ACTIVE");
        assertThat(payloadOf(onlyOutboxRow()).get("itemCount").asInt()).isZero();
        assertThat(redis.keys("fs:item:*")).isEmpty();
        assertThat(RESTAURANT.requestCount()).as("không có đăng ký APPROVED thì không hỏi order-lookup").isZero();
    }

    @Test
    void aSessionWhoseEveryRegistrationIsSkippedStillOpensWithZeroItems() {
        long item = approvedItem(901, 10);
        RESTAURANT.removeDish(901);

        LifecycleSummary summary = lifecycle.runOnce(START);

        assertThat(statusOf(sessionId)).isEqualTo("ACTIVE");
        assertThat(summary.opened()).isEqualTo(1);
        assertThat(payloadOf(onlyOutboxRow()).get("itemCount").asInt()).isZero();
        assertThat(jdbc.queryForObject("SELECT status FROM flash_sale_items WHERE id = ?", String.class, item))
                .as("đăng ký bị bỏ qua vẫn APPROVED").isEqualTo("APPROVED");
    }
}
