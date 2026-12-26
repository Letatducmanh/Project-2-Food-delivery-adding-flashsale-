package vn.giaodoan.flashsale.release;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import vn.giaodoan.event.consumer.IdempotentEventProcessor;
import vn.giaodoan.flashsale.orderevent.OrderEventHandler;
import vn.giaodoan.flashsale.redis.FlashSaleKeys;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;
import vn.giaodoan.flashsale.support.OrderEventFixtures;

/**
 * Script đã cộng suất nhưng giao dịch không commit được (tính năng 015, T055; US2-17; FR-207, FR-209; spec.md A10). Lỗi
 * commit được dựng bằng constraint trigger hoãn tới lúc commit, chỉ lỗi đúng một lần. Số liệu chung của mỗi ca: tổng 10
 * suất, khách 502 giữ 2, khách 501 giữ 3 đã có đơn.
 */
class ReleaseCommitFailureTest extends FlashSaleIntegrationTest {

    private static final long ORDER = 412;

    @Autowired
    private IdempotentEventProcessor processor;
    @Autowired
    private OrderEventHandler handler;
    @Autowired
    private DataSource dataSource;

    private long itemId;
    private UUID reservationId;
    private OrderEventFixtures cancellation;

    @BeforeEach
    void aSoldItemAndACommitThatFailsOnce() {
        dropTrigger();
        jdbc.execute("CREATE SEQUENCE test_commit_failures");
        jdbc.execute("""
                CREATE FUNCTION test_fail_first_commit() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN
                    IF nextval('test_commit_failures') = 1 THEN
                        RAISE EXCEPTION 'test: commit lỗi';
                    END IF;
                    RETURN NULL;
                END $$""");
        jdbc.execute("""
                CREATE CONSTRAINT TRIGGER test_fail_first_commit AFTER UPDATE ON flash_sale_reservations
                DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION test_fail_first_commit()""");

        itemId = loadedItem(activeSession(), 901, 10, 5, null);
        insert(502, 2, "RESERVED", null);
        reservationId = insert(501, 3, "ORDERED", ORDER);
        jdbc.update("UPDATE flash_sale_items SET sold_quantity = 5 WHERE id = ?", itemId);
        redis.opsForValue().set(FlashSaleKeys.stock(itemId), "5");
        redis.opsForSet().add(FlashSaleKeys.buyers(itemId), "501", "502");
        cancellation = OrderEventFixtures.flashSale("OrderCancelled", ORDER, reservationId);
    }

    @AfterEach
    void dropTrigger() {
        jdbc.execute("DROP TRIGGER IF EXISTS test_fail_first_commit ON flash_sale_reservations");
        jdbc.execute("DROP FUNCTION IF EXISTS test_fail_first_commit()");
        jdbc.execute("DROP SEQUENCE IF EXISTS test_commit_failures");
    }

    private UUID insert(long customerId, int quantity, String status, Long orderId) {
        UUID id = UUID.randomUUID();
        Instant now = clock.instant();
        jdbc.update("""
                INSERT INTO flash_sale_reservations (id, item_id, customer_id, unit_price, quantity, status, order_id,
                    expires_at, created_at, ordered_at)
                VALUES (?, ?, ?, 30000, ?, ?, ?, ?, ?, ?)""", id, itemId, customerId, quantity, status, orderId,
                now.plusSeconds(300).atOffset(ZoneOffset.UTC), now.atOffset(ZoneOffset.UTC),
                orderId == null ? null : now.atOffset(ZoneOffset.UTC));
        return id;
    }

    private void deliver() {
        processor.process(OrderEventFixtures.TOPIC, cancellation.json(), handler);
    }

    private String status() {
        return jdbc.queryForObject("SELECT status FROM flash_sale_reservations WHERE id = ?", String.class,
                reservationId);
    }

    /** Tổng số lượng của các lượt chưa hoàn kho. */
    private int held() {
        return jdbc.queryForObject("""
                SELECT COALESCE(sum(quantity), 0) FROM flash_sale_reservations
                WHERE item_id = ? AND status <> 'RELEASED'""", Integer.class, itemId);
    }

    private long marks() {
        return jdbc.queryForObject("SELECT count(*) FROM processed_events WHERE event_id = ?", Long.class,
                cancellation.eventId());
    }

    /** Lần giao đầu: script chạy xong rồi commit lỗi, cơ sở dữ liệu không đổi còn Redis đã thừa 3 suất. */
    private void firstDeliveryFailsAtCommit() {
        Throwable failure = catchThrowable(this::deliver);

        assertThat(failure).isNotNull();
        assertThat(DependencyFailureClassifier.isDatabaseUnavailable(failure)).isFalse();
        assertThat(status()).isEqualTo("ORDERED");
        assertThat(fixtures.soldQuantity(itemId)).isEqualTo(5);
        assertThat(marks()).isZero();
        assertThat(stock()).as("script đã cộng trước khi commit").isEqualTo("8");
        assertThat(buyers()).containsExactly("502");
    }

    private String stock() {
        return redis.opsForValue().get(FlashSaleKeys.stock(itemId));
    }

    private java.util.Set<String> buyers() {
        return redis.opsForSet().members(FlashSaleKeys.buyers(itemId));
    }

    private int buyAgain() {
        String order = body("itemId", itemId, "quantity", 3, "recipientName", "A", "recipientPhone", "0901234567",
                "deliveryStreet", "1", "deliveryWard", "B", "deliveryProvince", "C");
        try {
            return mvc.perform(asCustomer(501, json(post("/reservations"), order))).andReturn().getResponse()
                    .getStatus();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    @Test
    void theRetryDoesNotGiveTheStockBackASecondTime() {
        firstDeliveryFailsAtCommit();

        deliver();

        assertThat(status()).isEqualTo("RELEASED");
        assertThat(fixtures.soldQuantity(itemId)).isEqualTo(2).isEqualTo(held());
        assertThat(stock()).isEqualTo("8");
        assertThat(buyers()).containsExactly("502");
        assertThat(marks()).isEqualTo(1);
    }

    /**
     * A10, mua lại TRỌN VẸN trước lần thử lại: lượt cũ chưa hoàn nên cơ sở dữ liệu từ chối và đường mua trả lại Redis.
     * Không có gì lệch.
     */
    @Test
    void aCompletePurchaseBeforeTheRetryIsRefusedAndNothingDrifts() {
        firstDeliveryFailsAtCommit();

        assertThat(buyAgain()).isEqualTo(409);
        assertThat(stock()).isEqualTo("8");

        deliver();

        assertThat(fixtures.soldQuantity(itemId)).isEqualTo(2).isEqualTo(held());
        assertThat(stock()).isEqualTo("8");
        assertThat(buyers()).containsExactly("502");
    }

    /**
     * A10, lần mua đã trừ Redis nhưng chưa ghi cơ sở dữ liệu khi lần thử lại chạy: chỉ Redis lệch (thừa đúng 3), cơ sở dữ
     * liệu đúng và không vượt tổng số suất. Thứ tự được dựng bằng khóa dòng món: hoàn kho xếp hàng trước, đường mua sau.
     */
    @Test
    void aPurchaseCaughtBetweenRedisAndTheDatabaseLeavesOnlyRedisDrifted() throws Exception {
        firstDeliveryFailsAtCommit();

        CompletableFuture<Void> retry;
        CompletableFuture<Integer> purchase;
        try (Connection other = dataSource.getConnection()) {
            other.setAutoCommit(false);
            try {
                try (PreparedStatement lock = other
                        .prepareStatement("SELECT id FROM flash_sale_items WHERE id = ? FOR NO KEY UPDATE")) {
                    lock.setLong(1, itemId);
                    lock.executeQuery().close();
                }
                retry = CompletableFuture.runAsync(this::deliver);
                awaitLockWaiters(1);
                purchase = CompletableFuture.supplyAsync(this::buyAgain);
                awaitLockWaiters(2);
                assertThat(stock()).as("lần mua đã trừ Redis").isEqualTo("5");
                other.commit();
            } finally {
                other.rollback();
                other.setAutoCommit(true);
            }
        }
        retry.get(10, TimeUnit.SECONDS);
        assertThat(purchase.get(10, TimeUnit.SECONDS)).isEqualTo(201);

        assertThat(status()).isEqualTo("RELEASED");
        assertThat(fixtures.soldQuantity(itemId)).isEqualTo(5).isEqualTo(held()).isLessThanOrEqualTo(10);
        assertThat(stock()).as("đúng ra là 10 - 5 = 5").isEqualTo("8");
        assertThat(buyers()).containsExactly("502");
    }

    private void awaitLockWaiters(int expected) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (jdbc.queryForObject("""
                SELECT count(*) FROM pg_stat_activity
                WHERE datname = current_database() AND wait_event_type = 'Lock' AND query LIKE '%flash_sale_%'""",
                Integer.class) < expected) {
            assertThat(System.nanoTime()).as("%s giao dịch đang chờ khóa", expected).isLessThan(deadline);
            Thread.sleep(20);
        }
    }
}
