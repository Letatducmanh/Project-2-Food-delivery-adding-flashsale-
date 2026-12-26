package vn.giaodoan.flashsale.release;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;

import vn.giaodoan.flashsale.config.ReservationSweepProperties;
import vn.giaodoan.flashsale.orderevent.OrderEventHandler;
import vn.giaodoan.flashsale.orderevent.ReservationTransitions;
import vn.giaodoan.flashsale.redis.FlashSaleKeys;
import vn.giaodoan.flashsale.support.LogCapture;

/**
 * Nền của test đua hoàn kho (tính năng 015, T063 đến T065). Mỗi kịch bản chạy ít nhất {@link #ITERATIONS} lần; một lần khóa
 * chết, bán vượt hoặc hoàn hai lần là test đỏ. Khóa chết được tìm ở nhật ký (job nuốt lỗi của từng lượt) và ở bộ đếm của
 * PostgreSQL.
 */
@Tag("concurrency")
@TestPropertySource(properties = {
        "app.flashsale.purchase.max-concurrent=500",
        "spring.datasource.hikari.maximum-pool-size=30",
        "spring.datasource.hikari.connection-timeout=30000"})
abstract class ReleaseRaceTestBase extends SweepTestBase {

    static final int ITERATIONS = 20;

    @Autowired
    private OrderLookup lookup;
    @Autowired
    private ReservationSweepProperties properties;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private final AtomicLong orderIds = new AtomicLong(10_000);
    private long nextDish = 2_000;
    private long deadlocksBefore;
    private LogCapture logs;

    /** Trả lời của đường mua: {@code code} là {@code null} khi giữ được suất. */
    record Bought(long customer, int status, String code) {

        boolean succeeded() {
            return status == 201;
        }
    }

    @BeforeEach
    void watchForDeadlocks() {
        deadlocksBefore = deadlocks();
        logs = new LogCapture();
    }

    @AfterEach
    void noDeadlockHappened() {
        String text = logs.text();
        logs.close();
        assertThat(text).doesNotContainIgnoringCase("deadlock").doesNotContain("40P01")
                .doesNotContain("CannotAcquireLock");
        assertThat(deadlocks()).as("số khóa chết PostgreSQL ghi nhận").isEqualTo(deadlocksBefore);
    }

    private long deadlocks() {
        return jdbc.queryForObject("SELECT deadlocks FROM pg_stat_database WHERE datname = current_database()",
                Long.class);
    }

    long nextOrder() {
        return orderIds.incrementAndGet();
    }

    /** Món mới cho mỗi lần lặp; mọi helper của lớp nền làm việc trên món này. */
    void newItem(int total, int maxPerCustomer) {
        itemId = loadedItem(session, nextDish++, total, maxPerCustomer, null);
    }

    /** Bản service thứ hai của bên nhận sự kiện: đối tượng riêng, cùng cơ sở dữ liệu và Redis. */
    OrderEventHandler secondHandler() {
        return new OrderEventHandler(new ReservationTransitions(jdbc), new ReservationReleaser(jdbc, redis), clock);
    }

    /** Bản service thứ hai của job. */
    ReservationSweepService secondSweep() {
        return new ReservationSweepService(jdbc, lookup, new ReservationTransitions(jdbc),
                new ReservationReleaser(jdbc, redis), properties, transactionManager);
    }

    static Callable<Void> task(Runnable runnable) {
        return () -> {
            runnable.run();
            return null;
        };
    }

    static Callable<Void> later(long millis, Runnable runnable) {
        return () -> {
            Thread.sleep(millis);
            runnable.run();
            return null;
        };
    }

    /** Mỗi việc một luồng, cùng xuất phát. Việc nào ném lỗi thì test đỏ, không chạy lại. */
    static <T> List<T> race(List<Callable<T>> tasks) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(tasks.size())) {
            List<Future<T>> futures = new ArrayList<>();
            for (Callable<T> task : tasks) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(90, TimeUnit.SECONDS));
            }
            return results;
        }
    }

    Bought buy(long customer, int quantity) {
        String order = body("itemId", itemId, "quantity", quantity, "recipientName", "A", "recipientPhone",
                "0901234567", "deliveryStreet", "1", "deliveryWard", "B", "deliveryProvince", "C");
        try {
            var response = mvc.perform(asCustomer(customer, json(post("/reservations"), order))).andReturn()
                    .getResponse();
            String code = response.getStatus() == 201 ? null
                    : JSON.readTree(response.getContentAsString(StandardCharsets.UTF_8)).get("code").asString();
            return new Bought(customer, response.getStatus(), code);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** Mã trả về nằm trong hợp đồng đường mua của 014. */
    static void assertContractAnswers(List<Bought> answers) {
        assertThat(answers).allSatisfy(answer -> {
            if (!answer.succeeded()) {
                assertThat(answer.status()).isIn(409, 503);
                assertThat(answer.code()).isIn("SOLD_OUT", "ALREADY_RESERVED", "RESERVATION_UNAVAILABLE");
            }
        });
    }

    int heldQuantity() {
        return jdbc.queryForObject("""
                SELECT coalesce(sum(quantity), 0) FROM flash_sale_reservations
                WHERE item_id = ? AND status <> 'RELEASED'""", Integer.class, itemId);
    }

    /** Bốn bất biến của data-model.md mục 7 (mỗi lượt giữ chỉ có một cột mã đơn, có ràng buộc duy nhất). */
    void assertInvariants(int total) {
        int held = heldQuantity();
        assertThat(held).as("không bán vượt").isLessThanOrEqualTo(total);
        assertThat(fixtures.soldQuantity(itemId)).as("sold_quantity").isEqualTo(held);
        assertThat(redis.opsForValue().get(FlashSaleKeys.stock(itemId))).as("fs:stock")
                .isEqualTo(Integer.toString(total - held));
        Set<String> holders = new HashSet<>(jdbc.queryForList("""
                SELECT customer_id::text FROM flash_sale_reservations
                WHERE item_id = ? AND status <> 'RELEASED'""", String.class, itemId));
        assertThat(redis.opsForSet().members(FlashSaleKeys.buyers(itemId))).as("fs:buyers").isEqualTo(holders);
    }

    int holdings(long customer) {
        return jdbc.queryForObject("""
                SELECT count(*) FROM flash_sale_reservations
                WHERE item_id = ? AND customer_id = ? AND status <> 'RELEASED'""", Integer.class, itemId, customer);
    }

    String reason(UUID id) {
        return row(id).releaseReason();
    }
}
