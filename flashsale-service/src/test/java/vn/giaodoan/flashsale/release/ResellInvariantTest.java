package vn.giaodoan.flashsale.release;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.Callable;

import org.junit.jupiter.api.Test;

import vn.giaodoan.flashsale.support.OrderEventFixtures;

/**
 * Bán hết, hoàn, bán lại nhiều vòng, trộn sự kiện muộn và lặp, một đợt Redis ngừng (tính năng 015, T065; SC-004, SC-005;
 * data-model.md mục 7). Trong đợt Redis ngừng chỉ có hoàn kho: mua lúc đó là trường hợp A10 của đường mua (014 FR-117),
 * nằm ngoài các bất biến này.
 */
class ResellInvariantTest extends ReleaseRaceTestBase {

    private static final int TOTAL = 6;
    private static final int OUTAGE_ROUND = 10;

    private final Random random = new Random(15);
    private final Map<UUID, Long> orderOf = new HashMap<>();
    private final List<OrderEventFixtures> history = new ArrayList<>();
    private int refusedByOutage;

    private record Held(UUID id, String status) {
    }

    private void runSweep() {
        sweep.runOnce(NOW.plus(Duration.ofMinutes(6)));
    }

    private List<Held> held() {
        return jdbc.query("""
                SELECT id, status FROM flash_sale_reservations WHERE item_id = ? AND status <> 'RELEASED'
                ORDER BY created_at, customer_id""",
                (rs, n) -> new Held(rs.getObject("id", UUID.class), rs.getString("status")), itemId);
    }

    private List<Callable<Bought>> randomBuyers(int count) {
        List<Callable<Bought>> buys = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            long customer = 1_000 + random.nextInt(12);
            int quantity = 1 + random.nextInt(2);
            buys.add(() -> buy(customer, quantity));
        }
        return buys;
    }

    /** Chọn số phận cho từng lượt đang giữ: nạp trả lời của order-service và trả về sự kiện cần phát. */
    private List<OrderEventFixtures> decide() {
        List<OrderEventFixtures> events = new ArrayList<>();
        for (Held reservation : held()) {
            UUID id = reservation.id();
            boolean reserved = "RESERVED".equals(reservation.status());
            int fate = random.nextInt(5);
            if (fate == 3 && !orderOf.containsKey(id)) {
                continue; // không có đơn: job hoàn
            }
            long order = orderOf.computeIfAbsent(id, key -> nextOrder());
            if (fate == 0) {
                ORDERS.order(id, order, "CONFIRMED"); // giữ lại
                events.add(OrderEventFixtures.flashSale("OrderCreated", order, id));
            } else if (fate == 2 && reserved) {
                ORDERS.order(id, order, "CANCELLED", "PAYMENT_TIMEOUT"); // job hoàn, sự kiện không tới
            } else {
                ORDERS.order(id, order, "CANCELLED", "CUSTOMER_CANCELLED");
                if (fate == 4) {
                    events.add(OrderEventFixtures.flashSale("OrderCreated", order, id));
                }
                events.add(OrderEventFixtures.flashSale("OrderCancelled", order, id));
            }
        }
        return events;
    }

    /**
     * Một {@code OrderCancelled} mới cho lượt đang giữ cũ nhất, chỉ dùng ở vòng Redis ngừng. Số phận bốc ngẫu nhiên đổi
     * theo kết quả các lượt mua đua nhau, nên có lần không sự kiện hủy nào của vòng đó trúng lượt đang giữ: không lần hoàn
     * kho nào bị Redis từ chối và {@code refusedByOutage} bằng 0 dù service chạy đúng. Lượt được chọn không bốc ngẫu nhiên
     * và sự kiện không vào {@code history}, nên các vòng khác giữ nguyên.
     */
    private OrderEventFixtures cancellationOfTheOldestHeldReservation() {
        UUID id = held().getFirst().id();
        long order = orderOf.computeIfAbsent(id, key -> nextOrder());
        ORDERS.order(id, order, "CANCELLED", "CUSTOMER_CANCELLED");
        return OrderEventFixtures.flashSale("OrderCancelled", order, id);
    }

    /** Sự kiện cũ tới lại: cùng eventId, hoặc eventId mới; phần lớn trỏ tới lượt đã hoàn (sự kiện muộn). */
    private List<OrderEventFixtures> replays() {
        List<OrderEventFixtures> events = new ArrayList<>();
        for (int i = 0; i < 4 && !history.isEmpty(); i++) {
            OrderEventFixtures old = history.get(random.nextInt(history.size()));
            events.add(i % 2 == 0 ? old : old.with("eventId", UUID.randomUUID().toString()));
        }
        return events;
    }

    private void deliverOrKeep(OrderEventFixtures event, List<OrderEventFixtures> failed) {
        try {
            deliver(event);
        } catch (DependencyUnavailableException ex) {
            synchronized (failed) {
                failed.add(event);
            }
        }
    }

    @Test
    void theInvariantsHoldOverManyRoundsOfSellingAndReleasing() throws Exception {
        newItem(TOTAL, 2);
        for (int round = 0; round < ITERATIONS; round++) {
            ORDERS.reset();
            assertContractAnswers(race(randomBuyers(10)));
            assertInvariants(TOTAL);

            List<OrderEventFixtures> events = new ArrayList<>(decide());
            events.addAll(replays());
            history.addAll(events);
            List<OrderEventFixtures> failed = new ArrayList<>();
            if (round == OUTAGE_ROUND) {
                events.add(cancellationOfTheOldestHeldReservation());
                pauseRedis();
                events.forEach(event -> deliverOrKeep(event, failed));
                int before = heldQuantity();
                runSweep();
                assertThat(heldQuantity()).as("Redis ngừng thì job không hoàn được gì").isEqualTo(before);
                refusedByOutage = failed.size();
                unpauseRedis();
                List<OrderEventFixtures> again = List.copyOf(failed);
                failed.clear();
                again.forEach(event -> deliverOrKeep(event, failed));
                runSweep();
            } else {
                List<Callable<Bought>> tasks = new ArrayList<>(randomBuyers(4));
                events.forEach(event -> tasks.add(() -> {
                    deliverOrKeep(event, failed);
                    return null;
                }));
                tasks.add(() -> {
                    runSweep();
                    return null;
                });
                List<Bought> answers = new ArrayList<>(race(tasks));
                answers.removeIf(java.util.Objects::isNull);
                assertContractAnswers(answers);
            }
            assertThat(failed).isEmpty();
            assertInvariants(TOTAL);
            orderOf.forEach((id, order) -> {
                Long bound = row(id).orderId();
                assertThat(bound == null || bound.equals(order)).as("lượt %s chỉ gắn một đơn", id).isTrue();
            });
        }

        assertThat(refusedByOutage).as("đợt Redis ngừng có hoàn kho bị từ chối").isPositive();
        assertThat(fixtures.reservationCount(itemId)).as("đã bán lại nhiều lần").isGreaterThan(TOTAL * 3);
    }
}
