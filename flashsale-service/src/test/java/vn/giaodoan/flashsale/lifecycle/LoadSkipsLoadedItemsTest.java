package vn.giaodoan.flashsale.lifecycle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import vn.giaodoan.flashsale.redis.FlashSaleKeys;

/**
 * Nạp bỏ qua món đã nạp và chia lô gọi order-lookup (tasks.md T051; FR-304, FR-312; research.md D194): phiên đã nạp đủ tốn
 * 0 lời gọi Feign ở lượt sau; thiếu một món thì chỉ món đó được hỏi; 70 món cần nạp chia thành ba lô (31, 31, 8), gọi tuần
 * tự, mỗi lô tối đa 31 mã; lô sau lỗi thì CHƯA ghi gì vào Redis. Đây là test đỏ của ĐỘT BIẾN M2.
 */
class LoadSkipsLoadedItemsTest extends LoadTestBase {

    @Test
    void aFullyLoadedSessionCostsZeroLookupCallsOnTheNextLoad() {
        approvedItem(901, 10);
        approvedItem(902, 10);

        load();
        assertThat(RESTAURANT.requestCount()).isEqualTo(1);
        RESTAURANT.reset();
        RESTAURANT.putOpenRestaurant(RESTAURANT_ID, "Bún Chả Hàng Mành", MERCHANT, 15_000);

        load();
        load();
        freshLoader().load(session(), NOW);

        assertThat(RESTAURANT.requestCount()).as("lượt sau không gọi order-lookup").isZero();
    }

    @Test
    void onlyTheDishOfTheMissingItemIsAskedFor() {
        approvedItem(901, 10);
        long item2 = approvedItem(902, 10);
        approvedItem(903, 10);
        load();
        redis.delete(List.of("fs:item:" + item2, "fs:stock:" + item2));
        int before = RESTAURANT.requestCount();

        LoadResult result = load();

        assertThat(RESTAURANT.requestCount()).isEqualTo(before + 1);
        assertThat(RESTAURANT.receivedDishIds().get(RESTAURANT.receivedDishIds().size() - 1)).containsExactly(902L);
        assertThat(result.loadedItemIds()).hasSize(3);
        assertThat(redis.hasKey("fs:item:" + item2)).isTrue();
        assertThat(redis.hasKey("fs:stock:" + item2)).isTrue();
    }

    @Test
    void seventyItemsToLoadAreSplitIntoThreeBatchesOfThirtyOneThirtyOneAndEightInOrder() {
        List<Long> itemIds = new ArrayList<>();
        for (int i = 0; i < 70; i++) {
            itemIds.add(approvedItem(1000 + i, 5));
        }

        LoadResult result = load();

        List<List<Long>> batches = RESTAURANT.receivedDishIds();
        assertThat(batches).hasSize(3);
        assertThat(batches).extracting(List::size).containsExactly(31, 31, 8);
        assertThat(batches).allSatisfy(batch -> assertThat(batch.size()).isLessThanOrEqualTo(31));
        List<Long> askedInOrder = batches.stream().flatMap(List::stream).toList();
        assertThat(askedInOrder).hasSize(70).doesNotHaveDuplicates();
        assertThat(result.loadedItemIds()).hasSize(70).containsAll(itemIds);
        assertThat(redis.keys("fs:item:*")).hasSize(70);
        assertThat(redis.keys("fs:stock:*")).hasSize(70);
    }

    @Test
    void ifTheSecondBatchFailsNothingIsWrittenToRedisNotEvenTheFirstBatch() {
        for (int i = 0; i < 70; i++) {
            approvedItem(1000 + i, 5);
        }
        RESTAURANT.respondWithStatusFromRequest(2, 500);

        assertThatThrownBy(this::load).isInstanceOf(LoadFailedException.class);

        assertThat(RESTAURANT.requestCount()).as("lô thứ nhất xong, lô thứ hai lỗi, lô thứ ba không gọi").isEqualTo(2);
        assertThat(fsKeys()).as("lookup xong mới ghi: chưa ghi gì").isEmpty();
    }

    @Test
    void theNextLoadAfterAFailedOneStartsFromScratchAndSucceeds() {
        for (int i = 0; i < 40; i++) {
            approvedItem(1000 + i, 5);
        }
        RESTAURANT.respondWithStatusFromRequest(2, 500);
        assertThatThrownBy(this::load).isInstanceOf(LoadFailedException.class);
        RESTAURANT.reset();
        RESTAURANT.putOpenRestaurant(RESTAURANT_ID, "Bún Chả Hàng Mành", MERCHANT, 15_000);
        for (int i = 0; i < 40; i++) {
            RESTAURANT.putSellableDish(1000 + i, RESTAURANT_ID, "Món " + (1000 + i), 50_000);
        }

        LoadResult result = load();

        assertThat(result.loadedItemIds()).hasSize(40);
        assertThat(redis.hasKey(FlashSaleKeys.session(sessionId))).isTrue();
    }
}
