package vn.giaodoan.flashsale.release;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.context.TestPropertySource;

import vn.giaodoan.flashsale.support.OrderEventFixtures;

/**
 * Job dự phòng hoàn kho (tính năng 015, T058; US2-5, 6, 7, 12, 15; FR-206, FR-208; research.md D237). Trang 2 lượt, để
 * ca nhiều trang không cần hàng trăm dòng.
 */
@TestPropertySource(properties = "app.flashsale.sweep.batch-size=2")
class ReservationSweepTest extends SweepTestBase {

    private static final long ORDER = 412;

    private static OrderEventFixtures event(String type, UUID id) {
        return OrderEventFixtures.flashSale(type, ORDER, id);
    }

    @Test
    void aDueReservationWithoutAnOrderIsReleased() {
        UUID id = due(501, 3);

        List<String> warned = warnings(this::run);

        assertHeld(0);
        assertThat(row(id)).isEqualTo(new Row("RELEASED", null, "ORDER_NOT_CREATED", null, NOW));
        assertThat(warned).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"PENDING_PAYMENT, ORDERED", "PENDING_CONFIRMATION, ORDERED", "CONFIRMED, ORDERED",
            "PREPARING, ORDERED", "DELIVERING, ORDERED", "COMPLETED, COMPLETED"})
    void aDueReservationWithALiveOrderIsBoundToItAndKeepsItsStock(String orderStatus, String expected) {
        UUID id = due(501, 3);
        ORDERS.order(id, ORDER, orderStatus);

        List<String> warned = warnings(this::run);

        assertHeld(3, 501L);
        assertThat(status(id)).isEqualTo(expected);
        assertThat(row(id).orderId()).isEqualTo(ORDER);
        assertThat(row(id).orderedAt()).isEqualTo(NOW);
        assertThat(warned).isEmpty();

        assertThat(warnings(() -> deliver(event("OrderCreated", id)))).isEmpty();
        assertThat(status(id)).isEqualTo(expected);
        assertHeld(3, 501L);
    }

    @ParameterizedTest
    @CsvSource({"PAYMENT_TIMEOUT, PAYMENT_TIMEOUT", "CUSTOMER_CANCELLED, ORDER_CANCELLED",
            "RESTAURANT_REJECTED, ORDER_CANCELLED", "PAYMENT_FAILED, ORDER_CANCELLED",
            "CONFIRMATION_TIMEOUT, ORDER_CANCELLED"})
    void aDueReservationWhoseOrderWasCancelledIsReleasedOnce(String cancelReason, String releaseReason) {
        UUID id = due(501, 3);
        ORDERS.order(id, ORDER, "CANCELLED", cancelReason);

        run();

        assertHeld(0);
        assertThat(row(id)).isEqualTo(new Row("RELEASED", ORDER, releaseReason, null, NOW));
        assertThat(warnings(() -> deliver(event("OrderCancelled", id).with("cancelReason", cancelReason)))).isEmpty();
        assertHeld(0);
        assertThat(spy.rollbacks()).isEqualTo(1);
    }

    @Test
    void theCancellationArrivingAfterTheSweepBoundTheOrderGivesTheStockBack() {
        UUID id = due(501, 3);
        ORDERS.order(id, ORDER, "CONFIRMED");
        run();
        assertHeld(3, 501L);
        assertThat(status(id)).isEqualTo("ORDERED");

        deliver(event("OrderCancelled", id));

        assertHeld(0);
        assertThat(status(id)).isEqualTo("RELEASED");
        assertThat(spy.rollbacks()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CONFIRMED", "CANCELLED", "COMPLETED"})
    void aCancellationProcessedWhileTheSweepWasAskingWins(String staleAnswer) {
        UUID id = due(501, 3);
        ORDERS.order(id, ORDER, staleAnswer, "CANCELLED".equals(staleAnswer) ? "PAYMENT_TIMEOUT" : null);
        ORDERS.beforeReply(ids -> deliver(event("OrderCancelled", id)));

        List<String> warned = warnings(this::run);

        assertHeld(0);
        assertThat(row(id).status()).isEqualTo("RELEASED");
        assertThat(row(id).orderId()).isEqualTo(ORDER);
        assertThat(spy.rollbacks()).isEqualTo(1);
        assertThat(warned).isEmpty();
    }

    @Test
    void onlyReservedReservationsPastTheGracePeriodAreLookedAt() {
        UUID exactlyDue = reservation(501, 2, "RESERVED", null, NOW.minusSeconds(30));
        UUID oneMillisecondEarly = reservation(502, 3, "RESERVED", null, NOW.minusSeconds(30).plusMillis(1));
        UUID stillHeld = reservation(503, 4, "RESERVED", null, NOW.plusSeconds(60));
        UUID ordered = reservation(504, 5, "ORDERED", 504L, NOW.minusSeconds(60));
        UUID completed = reservation(505, 6, "COMPLETED", 505L, NOW.minusSeconds(60));
        UUID released = reservation(506, 7, "RELEASED", null, NOW.minusSeconds(60));

        run();

        assertHeld(3 + 4 + 5 + 6, 502L, 503L, 504L, 505L);
        assertThat(List.of(status(exactlyDue), status(oneMillisecondEarly), status(stillHeld), status(ordered),
                status(completed), status(released)))
                .containsExactly("RELEASED", "RESERVED", "RESERVED", "ORDERED", "COMPLETED", "RELEASED");
        assertThat(ORDERS.requests()).containsExactly(List.of(exactlyDue));
    }

    @ParameterizedTest
    @ValueSource(strings = {"CONFIRMED", "COMPLETED", "CANCELLED", "NONE"})
    void aReservationBoundToAnotherOrderIsLeftAloneWithAWarning(String answer) {
        UUID id = reservation(501, 3, "RESERVED", 999L, NOW.minusSeconds(60));
        if (!"NONE".equals(answer)) {
            ORDERS.order(id, ORDER, answer, "CANCELLED".equals(answer) ? "PAYMENT_TIMEOUT" : null);
        }

        List<String> warned = warnings(this::run);

        assertHeld(3, 501L);
        assertThat(status(id)).isEqualTo("RESERVED");
        assertThat(row(id).orderId()).isEqualTo(999);
        assertThat(spy.rollbacks()).isZero();
        assertThat(warned).singleElement().asString().contains(id.toString(), "999");
    }

    @Test
    void everyPageIsProcessed() {
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            ids.add(reservation(501 + i, 1, "RESERVED", null, NOW.minusSeconds(100 - i)));
        }

        run();

        assertHeld(0);
        assertThat(ORDERS.requests()).containsExactly(ids.subList(0, 2), ids.subList(2, 4), ids.subList(4, 5));
    }

    @Test
    void reservationsThatAlwaysFailDoNotBlockTheOnesBehindThem() {
        UUID first = reservation(501, 1, "RESERVED", null, NOW.minusSeconds(100));
        UUID second = reservation(502, 2, "RESERVED", null, NOW.minusSeconds(99));
        failWritesOn("23514", first, second);
        for (int tick = 0; tick < 3; tick++) {
            UUID behind = due(510 + tick, 3);

            run();

            assertThat(status(behind)).as("nhịp %s", tick).isEqualTo("RELEASED");
        }
        assertHeld(3, 501L, 502L);
        assertThat(List.of(status(first), status(second))).containsOnly("RESERVED");

        dropFailures();
        run();

        assertHeld(0);
    }

    @Test
    void anUnavailableDatabaseStopsTheRun() {
        UUID first = reservation(501, 1, "RESERVED", null, NOW.minusSeconds(100));
        UUID second = reservation(502, 2, "RESERVED", null, NOW.minusSeconds(99));
        UUID third = reservation(503, 3, "RESERVED", null, NOW.minusSeconds(98));
        failWritesOn("57P01", first);

        run();

        assertHeld(6, 501L, 502L, 503L);
        assertThat(List.of(status(first), status(second), status(third))).containsOnly("RESERVED");
        assertThat(ORDERS.requests()).hasSize(1);

        dropFailures();
        run();

        assertHeld(0);
    }

    @Test
    void orderServiceIsAskedOutsideAnyTransaction() {
        due(501, 3);
        AtomicLong openTransactions = new AtomicLong(-1);
        ORDERS.beforeReply(ids -> openTransactions.set(jdbc.queryForObject("""
                SELECT count(*) FROM pg_stat_activity
                WHERE datname = current_database() AND state LIKE 'idle in transaction%'""", Long.class)));

        run();

        assertThat(openTransactions.get()).isZero();
        assertHeld(0);
    }
}
