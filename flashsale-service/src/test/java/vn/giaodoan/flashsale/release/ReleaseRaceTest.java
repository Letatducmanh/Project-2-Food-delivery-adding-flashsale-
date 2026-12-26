package vn.giaodoan.flashsale.release;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

import vn.giaodoan.flashsale.orderevent.OrderEventHandler;
import vn.giaodoan.flashsale.support.OrderEventFixtures;

/**
 * Sự kiện hủy và job dự phòng, hoặc hai bản service, cùng hoàn một lượt giữ (tính năng 015, T063; US2-8; SC-003; FR-205,
 * FR-207). Lượt giữ 3 suất, khách khác giữ 4: hoàn hai lần không chạm ràng buộc mà lệch số liệu.
 */
@TestPropertySource(properties = {"spring.data.redis.timeout=5s", "spring.data.redis.connect-timeout=5s"})
class ReleaseRaceTest extends ReleaseRaceTestBase {

    private static final int TOTAL = 10;

    private UUID target;
    private long order;

    private void aDueReservation() {
        newItem(TOTAL, 5);
        reservation(800, 4, "ORDERED", nextOrder(), NOW.minusSeconds(600));
        target = due(501, 3);
        order = nextOrder();
        ORDERS.delayMillis(0);
        spy.resetCounts();
    }

    private OrderEventFixtures cancelled() {
        return OrderEventFixtures.flashSale("OrderCancelled", order, target);
    }

    private void assertReleasedOnce() {
        assertThat(status(target)).isEqualTo("RELEASED");
        assertInvariants(TOTAL);
        assertThat(fixtures.soldQuantity(itemId)).isEqualTo(4);
        assertThat(spy.rollbacks()).as("số lần hoàn ở Redis").isEqualTo(1);
    }

    /**
     * Ba nhịp xen kẽ để cả hai bên đều có lúc thắng: cùng xuất phát, sự kiện đi sau 150 ms, order-service trả lời sau 150 ms.
     */
    private void raceEventsAgainstSweeps(int iteration, List<Runnable> events, List<Runnable> sweeps)
            throws Exception {
        if (iteration % 3 == 2) {
            ORDERS.delayMillis(150);
        }
        List<java.util.concurrent.Callable<Void>> tasks = new ArrayList<>();
        events.forEach(event -> tasks.add(iteration % 3 == 1 ? later(150, event) : task(event)));
        sweeps.forEach(sweepRun -> tasks.add(task(sweepRun)));
        race(tasks);
    }

    private List<String> eventAgainstSweep(BiFunction<UUID, Long, Void> orderAnswer) throws Exception {
        List<String> winners = new ArrayList<>();
        for (int i = 0; i < ITERATIONS; i++) {
            aDueReservation();
            orderAnswer.apply(target, order);
            OrderEventFixtures event = cancelled().with("cancelReason", "CUSTOMER_CANCELLED");

            raceEventsAgainstSweeps(i, List.of(() -> deliver(event)), List.of(this::run));

            assertReleasedOnce();
            winners.add(reason(target));
        }
        return winners;
    }

    @Test
    void aCancellationAgainstASweepThatSeesTheOrderCancelled() throws Exception {
        List<String> reasons = eventAgainstSweep((id, orderId) -> {
            ORDERS.order(id, orderId, "CANCELLED", "CUSTOMER_CANCELLED");
            return null;
        });

        assertThat(reasons).containsOnly("ORDER_CANCELLED");
    }

    @Test
    void aCancellationAgainstASweepThatSeesNoOrder() throws Exception {
        List<String> reasons = eventAgainstSweep((id, orderId) -> null);

        // Lý do cho biết bên nào thắng: cả hai đều phải có lần thắng, nếu không thì chưa đua
        assertThat(reasons).contains("ORDER_CANCELLED", "ORDER_NOT_CREATED");
    }

    @Test
    void twoCancellationsWithDifferentEventIdsOnTwoInstances() throws Exception {
        OrderEventHandler other = secondHandler();
        for (int i = 0; i < ITERATIONS; i++) {
            aDueReservation();
            OrderEventFixtures first = cancelled();
            OrderEventFixtures second = cancelled();
            assertThat(first.eventId()).isNotEqualTo(second.eventId());

            race(List.of(task(() -> deliver(first)), task(() -> deliver(second, other))));

            assertReleasedOnce();
        }
    }

    @Test
    void twoSweepsOnTwoInstances() throws Exception {
        ReservationSweepService other = secondSweep();
        for (int i = 0; i < ITERATIONS; i++) {
            aDueReservation();

            race(List.of(task(this::run), task(() -> other.runOnce(NOW))));

            assertReleasedOnce();
        }
    }

    @Test
    void twoCancellationsAndTwoSweeps() throws Exception {
        OrderEventHandler otherHandler = secondHandler();
        ReservationSweepService otherSweep = secondSweep();
        for (int i = 0; i < ITERATIONS; i++) {
            aDueReservation();
            if (i % 2 == 0) {
                ORDERS.order(target, order, "CANCELLED", "PAYMENT_TIMEOUT");
            }
            OrderEventFixtures first = cancelled();
            OrderEventFixtures second = cancelled();

            raceEventsAgainstSweeps(i, List.of(() -> deliver(first), () -> deliver(second, otherHandler)),
                    List.of(this::run, () -> otherSweep.runOnce(NOW)));

            assertReleasedOnce();
        }
    }
}
