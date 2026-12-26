package vn.giaodoan.flashsale.release;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisCallback;

import vn.giaodoan.flashsale.support.OrderEventFixtures;

/**
 * Khách mua trong lúc suất đang được hoàn (tính năng 015, T064; US2-11, US2-16; SC-005; FR-210; research.md D235). Cấu hình
 * Redis giữ như thật (hết giờ 500 ms). Khách A giữ 3 suất đã quá hạn, khách khác giữ 2, tổng 5: hết suất cho tới khi hoàn.
 */
class ReleaseVersusPurchaseRaceTest extends ReleaseRaceTestBase {

    private static final int TOTAL = 5;
    private static final long A = 501;

    private UUID target;

    private void soldOutWithADueReservationOfA() {
        newItem(TOTAL, 5);
        reservation(800, 2, "ORDERED", nextOrder(), NOW.minusSeconds(600));
        target = due(A, 3);
    }

    /** Hoàn lượt của A: lần lượt bằng sự kiện, bằng job thấy đơn đã hủy, bằng job không thấy đơn. */
    private Runnable release(int iteration) {
        long order = nextOrder();
        OrderEventFixtures event = OrderEventFixtures.flashSale("OrderCancelled", order, target);
        if (iteration % 3 == 1) {
            ORDERS.order(target, order, "CANCELLED", "PAYMENT_TIMEOUT");
        }
        return () -> {
            // Như bên nhận và job thật: Redis không dùng được thì làm lại
            for (int attempt = 0; attempt < 10 && !"RELEASED".equals(status(target)); attempt++) {
                try {
                    if (iteration % 3 == 0) {
                        deliver(event);
                    } else {
                        run();
                    }
                } catch (DependencyUnavailableException ex) {
                    // lượt sau
                }
            }
        };
    }

    private List<Bought> raceReleaseWith(Runnable release, List<Callable<Bought>> buys) throws Exception {
        List<Callable<Bought>> tasks = new ArrayList<>(buys);
        tasks.add(() -> {
            release.run();
            return null;
        });
        List<Bought> answers = new ArrayList<>(race(tasks));
        answers.remove(null);
        return answers;
    }

    private List<Callable<Bought>> buyers(long first, int count) {
        List<Callable<Bought>> buys = new ArrayList<>();
        for (long customer = first; customer < first + count; customer++) {
            long id = customer;
            buys.add(() -> buy(id, 1));
        }
        return buys;
    }

    @Test
    void stockFreedWhileOthersAreBuyingIsNeverOversold() throws Exception {
        int soldOutSeen = 0;
        for (int i = 0; i < ITERATIONS; i++) {
            soldOutWithADueReservationOfA();
            List<Callable<Bought>> buys = buyers(1_000 + i * 100L, 12);
            buys.add(() -> buy(A, 1));

            List<Bought> answers = raceReleaseWith(release(i), buys);

            assertContractAnswers(answers);
            assertThat(status(target)).isEqualTo("RELEASED");
            assertInvariants(TOTAL);
            soldOutSeen += (int) answers.stream().filter(answer -> "SOLD_OUT".equals(answer.code())).count();
            // Suất vừa hoàn bán lại được, tới đúng tổng thì dừng
            for (long customer = 1_050 + i * 100L; heldQuantity() < TOTAL; customer++) {
                assertThat(buy(customer, 1).succeeded()).isTrue();
            }
            assertThat(buy(1_099 + i * 100L, 1).code()).isEqualTo("SOLD_OUT");
            assertInvariants(TOTAL);
        }
        assertThat(soldOutSeen).as("đã có người mua lúc chưa còn suất, tức có tranh chấp").isPositive();
    }

    @Test
    void theSameCustomerCanBuyAgain() throws Exception {
        for (int i = 0; i < ITERATIONS; i++) {
            soldOutWithADueReservationOfA();
            List<Callable<Bought>> buys = buyers(1_000 + i * 100L, 2);
            for (int request = 0; request < 4; request++) {
                buys.add(() -> buy(A, 1));
            }

            List<Bought> answers = raceReleaseWith(release(i), buys);

            assertContractAnswers(answers);
            assertInvariants(TOTAL);
            // Hai khách kia lấy tối đa 2 trong 3 suất vừa hoàn, nên A luôn còn chỗ
            if (holdings(A) == 0) {
                assertThat(buy(A, 1).succeeded()).isTrue();
            }
            assertThat(holdings(A)).isEqualTo(1);
            assertInvariants(TOTAL);
        }
    }

    @Test
    void aSlowRedisDoesNotDeadlockAReleaseAgainstPurchasesOfTheSameItem() throws Exception {
        for (int i = 0; i < ITERATIONS; i++) {
            soldOutWithADueReservationOfA();
            Runnable release = release(i);
            AtomicLong releaseMillis = new AtomicLong();
            List<Callable<Bought>> buys = buyers(1_000 + i * 100L, 4);
            buys.add(() -> buy(A, 1));

            redis.execute((RedisCallback<Object>) connection -> connection.execute("CLIENT",
                    "PAUSE".getBytes(StandardCharsets.UTF_8), "300".getBytes(StandardCharsets.UTF_8)));
            List<Bought> answers = raceReleaseWith(() -> {
                long start = System.nanoTime();
                release.run();
                releaseMillis.set((System.nanoTime() - start) / 1_000_000);
            }, buys);

            assertContractAnswers(answers);
            assertThat(releaseMillis.get()).as("Redis thật sự chậm lúc hoàn").isGreaterThanOrEqualTo(150);
            assertThat(status(target)).isEqualTo("RELEASED");
            assertInvariants(TOTAL);
        }
    }
}
