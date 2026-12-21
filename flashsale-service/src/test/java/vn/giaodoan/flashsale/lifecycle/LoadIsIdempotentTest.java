package vn.giaodoan.flashsale.lifecycle;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;

/**
 * Nạp lặp không đặt lại tồn kho (tasks.md T050; FR-303, SC-004; research.md D194, D195): phiên có hai món {@code APPROVED};
 * nạp 20 lần liên tiếp và "khởi động lại" bằng bộ nạp MỚI giữa chừng; giữa các lượt giảm {@code fs:stock} bằng
 * {@code DECRBY}. Tồn kho sau cùng bằng tồn kho đã giảm (không bị đặt lại), hạn tuyệt đối và hash không đổi.
 *
 * <p>Test này KHÔNG phải test đỏ của ĐỘT BIẾN M1: {@code SessionLoader} bước 3 của D194 không gọi script cho món đã nạp đủ
 * hai khóa, nên test này vẫn xanh khi script bị đột biến; M1 đỏ ở {@code LuaScriptsTest} và {@code LoadPartialTest}.
 */
class LoadIsIdempotentTest extends LoadTestBase {

    @Test
    void twentyLoadsAndARestartNeverResetTheStockThatWasAlreadyDecremented() {
        long item1 = approvedItem(901, 10);
        long item2 = approvedItem(902, 25);

        LoadResult first = load();
        assertThat(first.loadedItemIds()).containsExactlyInAnyOrder(item1, item2);
        long ttl1 = expireTimeOf("fs:stock:" + item1);
        Map<Object, Object> hash1 = redis.opsForHash().entries("fs:item:" + item1);

        long expectedStock1 = 10;
        long expectedStock2 = 25;
        for (int round = 1; round <= 20; round++) {
            redis.opsForValue().decrement("fs:stock:" + item1, 1);
            redis.opsForValue().decrement("fs:stock:" + item2, 2);
            expectedStock1 -= 1;
            expectedStock2 -= 2;

            // lượt 10 mô phỏng service khởi động lại: bộ nạp mới, không nhớ gì
            LoadResult result = round == 10 ? freshLoader().load(session(), NOW) : load();

            assertThat(result.loadedItemIds()).containsExactlyInAnyOrder(item1, item2);
            assertThat(result.skippedItemIds()).isEmpty();
        }

        assertThat(redis.opsForValue().get("fs:stock:" + item1)).isEqualTo(Long.toString(expectedStock1));
        assertThat(redis.opsForValue().get("fs:stock:" + item2)).isEqualTo(Long.toString(expectedStock2));
        assertThat(redis.opsForHash().entries("fs:item:" + item1)).isEqualTo(hash1);
        assertThat(expireTimeOf("fs:stock:" + item1)).as("hạn tuyệt đối không bị đẩy đi").isLessThanOrEqualTo(ttl1);
    }

    @Test
    void theFirstLoadCreatesTheInitialStockFromTotalMinusSold() {
        long item = approvedItem(901, 40);
        jdbc.update("UPDATE flash_sale_items SET sold_quantity = 7 WHERE id = ?", item);

        load();

        assertThat(redis.opsForValue().get("fs:stock:" + item)).as("số suất ban đầu = tổng − đã giữ").isEqualTo("33");
    }
}
