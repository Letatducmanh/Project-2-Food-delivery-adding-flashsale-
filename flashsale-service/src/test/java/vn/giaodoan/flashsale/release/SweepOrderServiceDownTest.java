package vn.giaodoan.flashsale.release;

import static org.assertj.core.api.Assertions.assertThat;
import static vn.giaodoan.flashsale.support.FakeOrderServer.fields;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;

/**
 * order-service không trả lời được thì job không đổi gì (tính năng 015, T059; US2-14; SC-014, FR-206, FR-209). Trang 2 lượt
 * và có 3 lượt quá hạn, để thấy lượt chạy dừng sau trang đầu khi không hỏi tới được.
 */
@TestPropertySource(properties = {
        "app.flashsale.sweep.batch-size=2",
        "resilience4j.circuitbreaker.configs.default.waitDurationInOpenState=1s"})
@Timeout(120)
class SweepOrderServiceDownTest extends SweepTestBase {

    @Autowired
    private CircuitBreakerRegistry circuits;
    @Autowired
    private OrderLookup lookup;

    private List<UUID> threeDue() {
        return List.of(reservation(501, 1, "RESERVED", null, NOW.minusSeconds(100)),
                reservation(502, 2, "RESERVED", null, NOW.minusSeconds(99)),
                reservation(503, 3, "RESERVED", null, NOW.minusSeconds(98)));
    }

    @BeforeEach
    @AfterEach
    void closeCircuits() {
        circuits.getAllCircuitBreakers().forEach(CircuitBreaker::reset);
    }

    /**
     * Một lần gọi lỗi để circuit được tạo, rồi ép mở. order-service lành lại ngay: từ đây chỉ circuit mở mới làm job không
     * có câu trả lời. Không lặp chờ circuit mở, để test không treo khi job không gọi order-service.
     */
    private void openTheCircuit(List<UUID> ids) {
        ORDERS.respondWithStatus(500);
        lookup.lookup(ids);
        assertThat(circuits.getAllCircuitBreakers()).isNotEmpty();
        circuits.getAllCircuitBreakers().forEach(CircuitBreaker::transitionToForcedOpenState);
        ORDERS.reset();
    }

    private void break_(String mode, List<UUID> ids) {
        switch (mode) {
            case "404" -> ORDERS.respondWithStatus(404);
            case "500" -> ORDERS.respondWithStatus(500);
            case "hang" -> ORDERS.delayMillis(5_000);
            case "broken-json" -> ORDERS.respondWithBody("{\"orders\":[{");
            case "down" -> ORDERS.stop();
            case "open-circuit" -> openTheCircuit(ids);
            case "absent" -> ids.forEach(ORDERS::omit);
            case "unknown-status" -> ids.forEach(id -> ORDERS.order(id, 7, "REFUNDED"));
            case "cancelled-without-reason" -> ids.forEach(id -> ORDERS.order(id, 7, "CANCELLED"));
            case "found-without-order-id" ->
                ids.forEach(id -> ORDERS.entry(id, fields(id, true, null, "CONFIRMED", null)));
            default -> throw new IllegalArgumentException(mode);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"404", "500", "hang", "broken-json", "down", "open-circuit", "absent", "unknown-status",
            "cancelled-without-reason", "found-without-order-id"})
    void nothingChangesOverSeveralTicks(String mode) {
        List<UUID> ids = threeDue();
        break_(mode, ids);
        SaleState before = saleState(itemId);

        for (int tick = 0; tick < 3; tick++) {
            run();

            assertHeld(6, 501L, 502L, 503L);
            assertThat(saleState(itemId)).isEqualTo(before);
            assertThat(ids).extracting(this::status).containsOnly("RESERVED");
        }
        assertThat(spy.rollbacks()).isZero();
    }

    @Test
    void aRunThatCannotReachOrderServiceStopsAfterItsFirstPage() {
        List<UUID> ids = threeDue();
        ORDERS.respondWithStatus(500);

        run();

        assertHeld(6, 501L, 502L, 503L);
        assertThat(ORDERS.requests()).containsExactly(ids.subList(0, 2));
    }

    @Test
    void theBacklogIsClearedOnceOrderServiceIsBack() throws InterruptedException {
        List<UUID> ids = threeDue();
        ORDERS.stop();
        for (int tick = 0; tick < 6; tick++) {
            run();
        }
        assertHeld(6, 501L, 502L, 503L);

        ORDERS.restart();
        long limit = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while (ids.stream().anyMatch(id -> !"RELEASED".equals(status(id))) && System.nanoTime() < limit) {
            Thread.sleep(200);
            run();
        }

        assertHeld(0);
        assertThat(ids).extracting(this::status).containsOnly("RELEASED");
    }

    @Test
    void anUnreachableRedisStopsTheRunAndTheNextTickFinishes() {
        List<UUID> ids = threeDue();
        pauseRedis();

        run();

        assertThat(spy.rollbacks()).as("dừng ở lượt đầu").isEqualTo(1);
        assertThat(fixtures.soldQuantity(itemId)).isEqualTo(FILLER + 6);
        assertThat(ids).extracting(this::status).containsOnly("RESERVED");
        unpauseRedis();

        run();

        assertHeld(0);
        assertThat(ids).extracting(this::status).containsOnly("RELEASED");
    }
}
