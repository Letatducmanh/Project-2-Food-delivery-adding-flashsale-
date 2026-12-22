package vn.giaodoan.flashsale.lifecycle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Nạp khi restaurant-service hoặc Redis lỗi (tasks.md T053, dải 4a: chỉ dùng {@code SessionLoader}; FR-304, SC-006;
 * research.md D194). Lookup xong mới ghi nên lỗi ở bất kỳ lô nào là {@code LoadFailedException} và CHƯA ghi gì vào Redis
 * (kể cả {@code fs:session}). Redis chết dùng {@code pauseRedis()} (không stop/start). Các ca cần
 * {@code LifecycleService.runOnce} (phiên giữ {@code SCHEDULED}, mở muộn sau khi Redis hồi phục) là các phương thức dải 4b ở
 * cuối lớp này.
 */
class LoadFailureTest extends LifecycleTestBase {

    @Test
    void aServerErrorFromRestaurantServiceFailsTheLoadAndWritesNothing() {
        approvedItem(901, 10);
        approvedItem(902, 10);
        RESTAURANT.respondWithStatus(500);

        assertThatThrownBy(this::load).isInstanceOf(LoadFailedException.class);

        assertThat(fsKeys()).isEmpty();
    }

    @Test
    void aSlowRestaurantServiceFailsTheLoadWithinThreeAndAHalfSecondsAndWritesNothing() {
        approvedItem(901, 10);
        RESTAURANT.delayMillis(2_500);

        long start = System.nanoTime();
        assertThatThrownBy(this::load).isInstanceOf(LoadFailedException.class);
        long elapsedMillis = (System.nanoTime() - start) / 1_000_000;

        assertThat(elapsedMillis).isLessThan(3_500);
        assertThat(fsKeys()).isEmpty();
    }

    @Test
    void anOpenCircuitFailsTheLoadWithoutReachingTheServer() {
        approvedItem(901, 10);
        RESTAURANT.respondWithStatus(500);
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(this::load).isInstanceOf(LoadFailedException.class);
        }
        assertThat(RESTAURANT.requestCount()).isEqualTo(5);

        assertThatThrownBy(this::load).isInstanceOf(LoadFailedException.class);

        assertThat(RESTAURANT.requestCount()).as("mạch mở: lượt thứ 6 không tới máy chủ giả").isEqualTo(5);
        assertThat(fsKeys()).isEmpty();
    }

    @Test
    void aContractErrorFrom4xxAlsoFailsTheLoad() {
        approvedItem(901, 10);
        RESTAURANT.respondWithStatus(400);

        assertThatThrownBy(this::load).isInstanceOf(LoadFailedException.class);

        assertThat(fsKeys()).isEmpty();
    }

    @Test
    void restaurantServiceBeingDownFailsTheLoadAndTheNextLoadWorksAfterItComesBack() {
        approvedItem(901, 10);
        RESTAURANT.stop();
        try {
            assertThatThrownBy(this::load).isInstanceOf(LoadFailedException.class);
        } finally {
            RESTAURANT.restart();
        }
        assertThat(fsKeys()).isEmpty();
        // restaurant-service hồi phục: lượt sau nạp được
        RESTAURANT.putOpenRestaurant(RESTAURANT_ID, "Bún Chả Hàng Mành", MERCHANT, 15_000)
                .putSellableDish(901, RESTAURANT_ID, "Món 901", 50_000);
        circuitReset();

        assertThat(load().loadedItemIds()).hasSize(1);
    }

    @Autowired
    private CircuitBreakerRegistry circuitBreakers;

    /** Mạch dùng chung có thể đang mở sau lỗi kết nối; đặt lại giữa chừng để lượt nạp sau không phải chờ 10 giây. */
    private void circuitReset() {
        circuitBreakers.getAllCircuitBreakers().forEach(CircuitBreaker::reset);
    }

    // ----- Redis chết (pause) -----

    @Test
    void whenRedisIsPausedTheLoadFailsAndAfterUnpauseItLoadsEverything() {
        long item1 = approvedItem(901, 10);
        long item2 = approvedItem(902, 10);
        pauseRedis();

        assertThatThrownBy(this::load).isInstanceOf(LoadFailedException.class);

        unpauseRedis();
        LoadResult result = load();
        assertThat(result.loadedItemIds()).containsExactlyInAnyOrder(item1, item2);
        assertThat(fsKeys()).contains("fs:session:" + sessionId, "fs:item:" + item1, "fs:stock:" + item1,
                "fs:item:" + item2, "fs:stock:" + item2);
    }

    // ================================================================ dải 4b: dùng LifecycleService.runOnce

    @Test
    void aFailedLoadKeepsTheSessionScheduledAndRunOnceDoesNotThrow() {
        approvedItem(901, 10);
        RESTAURANT.respondWithStatus(500);

        LifecycleSummary summary = lifecycle.runOnce(START);

        assertThat(fixtures.sessionStatus(sessionId)).isEqualTo("SCHEDULED");
        assertThat(summary.opened()).isZero();
        assertThat(summary.failedSessionIds()).containsExactly(sessionId);
        assertThat(fixtures.outboxCount()).isZero();
        assertThat(fsKeys()).isEmpty();
    }

    @Test
    void whenRestaurantServiceRecoversTheNextRunOpensTheSessionLate() {
        approvedItem(901, 10);
        RESTAURANT.respondWithStatus(500);
        lifecycle.runOnce(START);
        RESTAURANT.reset();
        RESTAURANT.putOpenRestaurant(RESTAURANT_ID, "Bún Chả Hàng Mành", MERCHANT, 15_000)
                .putSellableDish(901, RESTAURANT_ID, "Món 901", 50_000);
        circuitReset();
        Instant later = START.plusSeconds(45);

        LifecycleSummary summary = lifecycle.runOnce(later);

        assertThat(fixtures.sessionStatus(sessionId)).isEqualTo("ACTIVE");
        assertThat(summary.opened()).isEqualTo(1);
        assertThat(Instant.parse(payloadOf(onlyOutboxRow()).get("occurredAt").asString())).isEqualTo(later);
    }

    @Test
    void whenRedisIsPausedAtTheStartTheSessionStaysScheduledAndIsOpenedLateAfterRecovery() {
        approvedItem(901, 10);
        approvedItem(902, 10);
        pauseRedis();

        LifecycleSummary failed = lifecycle.runOnce(START);

        assertThat(fixtures.sessionStatus(sessionId)).isEqualTo("SCHEDULED");
        assertThat(failed.failedSessionIds()).containsExactly(sessionId);
        assertThat(fixtures.outboxCount()).isZero();

        unpauseRedis();
        Instant later = START.plusSeconds(90);
        LifecycleSummary recovered = lifecycle.runOnce(later);

        assertThat(fixtures.sessionStatus(sessionId)).isEqualTo("ACTIVE");
        assertThat(recovered.opened()).isEqualTo(1);
        assertThat(recovered.failedSessionIds()).isEmpty();
        assertThat(Instant.parse(payloadOf(onlyOutboxRow()).get("occurredAt").asString())).isEqualTo(later);
        assertThat(payloadOf(onlyOutboxRow()).get("itemCount").asInt()).isEqualTo(2);
    }
}
