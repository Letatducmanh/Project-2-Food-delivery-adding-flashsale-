package vn.giaodoan.flashsale.redis;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;

/**
 * Script Lua {@code ROLLBACK} trên Redis 8 THẬT (tính năng 014, T010; US1-18, FR-116; contracts/redis-scripts.md mục 3).
 * Mã trả: 1 RESTORED, 0 NOT_BUYER, 2 STOCK_GONE. Đây là test đỏ của đột biến R1 và R2.
 */
class RollbackScriptTest extends FlashSaleIntegrationTest {

    private static final long NOT_BUYER = 0;
    private static final long RESTORED = 1;
    private static final long STOCK_GONE = 2;

    private static final String STOCK = "fs:stock:31";
    private static final String BUYERS = "fs:buyers:31";

    @BeforeEach
    void oneCustomerHoldsTwoOfTen() {
        redis.opsForValue().set(STOCK, "8");
        redis.opsForSet().add(BUYERS, "501", "900");
    }

    private Long rollback(long quantity, String customer) {
        return redis.execute(FlashSaleScripts.ROLLBACK, List.of(STOCK, BUYERS), Long.toString(quantity), customer);
    }

    @Test
    void aBuyerIsRemovedAndExactlyTheQuantityIsGivenBack() {
        assertThat(rollback(2, "501")).isEqualTo(RESTORED);

        assertThat(redis.opsForValue().get(STOCK)).isEqualTo("10");
        assertThat(redis.opsForSet().members(BUYERS)).containsExactly("900");
    }

    @Test
    void aCustomerWhoIsNotABuyerGetsNothingBack() {
        assertThat(rollback(2, "777")).isEqualTo(NOT_BUYER);

        assertThat(redis.opsForValue().get(STOCK)).isEqualTo("8");
        assertThat(redis.opsForSet().members(BUYERS)).containsExactlyInAnyOrder("501", "900");
    }

    @Test
    void runningItTwiceGivesTheQuantityBackOnlyOnce() {
        assertThat(rollback(2, "501")).isEqualTo(RESTORED);
        assertThat(rollback(2, "501")).isEqualTo(NOT_BUYER);

        assertThat(redis.opsForValue().get(STOCK)).isEqualTo("10");
    }

    @Test
    void aLostStockKeyIsNotRecreatedButTheCustomerIsRemoved() {
        redis.delete(STOCK);

        assertThat(rollback(2, "501")).isEqualTo(STOCK_GONE);

        assertThat(redis.hasKey(STOCK)).isFalse();
        assertThat(redis.opsForSet().members(BUYERS)).containsExactly("900");
    }
}
