package vn.giaodoan.flashsale.reservation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;
import vn.giaodoan.flashsale.support.ScriptSpyConfig;
import vn.giaodoan.flashsale.support.ScriptSpyRedisTemplate;
import vn.giaodoan.flashsale.web.ApiException;
import vn.giaodoan.flashsale.web.ErrorCode;

/**
 * Nền của test đồng thời đường mua (tính năng 014, T053; FR-204, SC-001, SC-002; research.md D221): gọi thẳng
 * {@link ReserveService} từ nhiều luồng cùng xuất phát, Bulkhead đủ lớn, các thời gian chờ đủ dài để không chập chờn.
 *
 * <p>Ràng buộc của cơ sở dữ liệu che lỗi của Redis nếu chỉ xem kết quả cuối, nên C1 đến C4 còn đòi {@code ROLLBACK} không
 * chạy lần nào (đếm bằng {@link ScriptSpyRedisTemplate}, mã chính không có bộ đếm).
 */
@Tag("concurrency")
@Import(ScriptSpyConfig.class)
@TestPropertySource(properties = {
        "app.flashsale.purchase.max-concurrent=500",
        "app.flashsale.purchase.readback.lock-timeout=30s",
        "spring.datasource.hikari.maximum-pool-size=30",
        "spring.datasource.hikari.connection-timeout=30000",
        "spring.data.redis.timeout=5s",
        "spring.data.redis.connect-timeout=5s"})
abstract class PurchaseConcurrencyTestBase extends FlashSaleIntegrationTest {

    protected static final int ITERATIONS = 20;

    @Autowired
    protected ReserveService service;

    @Autowired
    protected ScriptSpyRedisTemplate spy;

    private ActiveSession session;
    private long nextDish;

    /** Một yêu cầu mua. */
    protected record Buy(long customer, int quantity) {
    }

    /** Kết quả của một yêu cầu: đúng một trong ba trường sau khác {@code null}. */
    protected record Answer(long customer, ReservationWriter.Reservation reservation, ErrorCode refusal,
            Throwable unexpected) {

        boolean succeeded() {
            return reservation != null;
        }
    }

    @BeforeEach
    void oneSession() {
        session = activeSession();
        nextDish = 1000;
    }

    /** Món mới cho mỗi lần lặp; đặt lại bộ đếm script. */
    protected long newItem(int totalQuantity, int maxPerCustomer) {
        spy.resetCounts();
        return loadedItem(session, nextDish++, totalQuantity, maxPerCustomer, null);
    }

    protected Answer buy(ReserveService target, long itemId, Buy buy) {
        String order = body("itemId", itemId, "quantity", buy.quantity(), "recipientName", "A", "recipientPhone",
                "0901234567", "deliveryStreet", "1", "deliveryWard", "B", "deliveryProvince", "C");
        try {
            return new Answer(buy.customer(), target.purchase(buy.customer(), order), null, null);
        } catch (ApiException refusal) {
            return new Answer(buy.customer(), null, refusal.code(), null);
        } catch (RuntimeException ex) {
            return new Answer(buy.customer(), null, null, ex);
        }
    }

    /** Mỗi yêu cầu một luồng, cùng xuất phát; yêu cầu thứ i đi vào {@code targets[i % n]}. */
    protected List<Answer> race(long itemId, List<Buy> buys, List<ReserveService> targets) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Answer>> futures = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(buys.size())) {
            for (int i = 0; i < buys.size(); i++) {
                Buy buy = buys.get(i);
                ReserveService target = targets.get(i % targets.size());
                futures.add(pool.submit(() -> {
                    start.await();
                    return buy(target, itemId, buy);
                }));
            }
            start.countDown();
            List<Answer> answers = new ArrayList<>();
            for (Future<Answer> future : futures) {
                answers.add(future.get(120, TimeUnit.SECONDS));
            }
            assertThat(answers).extracting(Answer::unexpected).containsOnlyNulls();
            return answers;
        }
    }

    protected List<Answer> race(long itemId, List<Buy> buys) throws Exception {
        return race(itemId, buys, List.of(service));
    }

    protected int reservedQuantity(long itemId) {
        return jdbc.queryForObject("""
                SELECT coalesce(sum(quantity), 0) FROM flash_sale_reservations
                WHERE item_id = ? AND status <> 'RELEASED'""", Integer.class, itemId);
    }

    protected int stock(long itemId) {
        return Integer.parseInt(redis.opsForValue().get("fs:stock:" + itemId));
    }

    /** Năm trong sáu bất biến của FR-204 đúng với mọi kịch bản; bất biến tổng suất ở {@link #assertInvariants}. */
    protected void assertDatabaseInvariants(long itemId, int total, List<Answer> answers) {
        int reserved = reservedQuantity(itemId);
        assertThat(reserved).as("không bán vượt").isLessThanOrEqualTo(total);
        assertThat(jdbc.queryForList("""
                SELECT customer_id FROM flash_sale_reservations WHERE item_id = ? AND status <> 'RELEASED'
                GROUP BY customer_id HAVING count(*) > 1""", Long.class, itemId))
                .as("mỗi khách tối đa một lượt giữ").isEmpty();
        assertThat(stock(itemId)).as("kho không âm").isNotNegative();
        assertThat(fixtures.soldQuantity(itemId)).as("sold_quantity = tổng số lượng lượt giữ").isEqualTo(reserved);
        int rows = fixtures.reservationCount(itemId);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM outbox_events WHERE event_type = 'FlashSaleReserved'
                    AND (payload ->> 'itemId')::bigint = ?""", Integer.class, itemId))
                .as("mỗi lượt giữ một sự kiện").isEqualTo(rows);
        assertThat(answers.stream().filter(Answer::succeeded).count()).as("số yêu cầu thành công = số lượt giữ")
                .isEqualTo(rows);
        assertThat(redis.opsForSet().members("fs:buyers:" + itemId))
                .as("khách của mỗi lượt giữ có trong fs:buyers")
                .containsAll(jdbc.queryForList("""
                        SELECT customer_id::text FROM flash_sale_reservations WHERE item_id = ?""", String.class,
                        itemId));
    }

    protected void assertInvariants(long itemId, int total, List<Answer> answers) {
        assertDatabaseInvariants(itemId, total, answers);
        assertThat(stock(itemId) + reservedQuantity(itemId)).as("fs:stock + số đã giữ = tổng suất").isEqualTo(total);
    }

    /** Lua đúng thì không có gì phải hoàn tác (không lỗi nào được chèn vào). */
    protected static void assertNoRollback(ScriptSpyRedisTemplate... spies) {
        int rollbacks = 0;
        for (ScriptSpyRedisTemplate each : spies) {
            rollbacks += each.rollbacks();
        }
        assertThat(rollbacks).as("số lần ROLLBACK chạy").isZero();
    }

    /** {@code customers} khách khác nhau, mỗi khách một yêu cầu; số lượng quay vòng 1 đến {@code maxQuantity}. */
    protected static List<Buy> buyers(int customers, int maxQuantity) {
        List<Buy> buys = new ArrayList<>();
        for (int i = 0; i < customers; i++) {
            buys.add(new Buy(1000 + i, i % maxQuantity + 1));
        }
        return buys;
    }

    /** Hai khách, mỗi khách {@code each} yêu cầu một suất, xen kẽ nhau. */
    protected static List<Buy> twoCustomersRepeating(int each) {
        List<Buy> buys = new ArrayList<>();
        for (int i = 0; i < each; i++) {
            buys.add(new Buy(1000, 1));
            buys.add(new Buy(1001, 1));
        }
        return buys;
    }
}
