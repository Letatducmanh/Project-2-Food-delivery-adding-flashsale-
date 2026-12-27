package vn.giaodoan.flashsale.reconcile;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import vn.giaodoan.flashsale.lifecycle.LifecycleService;
import vn.giaodoan.flashsale.redis.FlashSaleKeys;

/**
 * Vòng đời phiên không đụng khóa của phiên đã kết thúc (tính năng 015, T096; FR-304). Trạng thái "đã đối soát" được dựng
 * bằng tay nên test không phụ thuộc job đối soát.
 */
class EndedSessionKeysTest extends ReconciliationTestBase {

    @Autowired
    private LifecycleService lifecycle;

    @Test
    void theLifecycleSweepLeavesTheKeysOfEndedSessionsAsTheyAre() {
        ActiveSession kept = ended(1);
        long keptItem = item(kept, 10);
        reservation(kept, keptItem, 2, "ORDERED");
        skewStock(keptItem, -1);
        markReconciled(kept, NOW);
        ActiveSession cleaned = ended(0);
        long cleanedItem = item(cleaned, 5);
        markReconciled(cleaned, NOW);
        redis.delete(keysOf(cleaned, cleanedItem));
        Map<String, String> keys = snapshot(keysOf(kept, keptItem));
        Instant start = NOW.plus(Duration.ofMinutes(10));
        long upcoming = fixtures.insertSession("Phiên sắp tới", start, start.plus(Duration.ofHours(1)), "SCHEDULED");
        RESTAURANT.putOpenRestaurant(144, "Bún Chả Hàng Mành", 77, 15_000).putSellableDish(801, 144, "Bún chả",
                50_000);
        fixtures.insertItem(upcoming, 801, 144, 77, 10, "APPROVED");

        for (Instant at : List.of(NOW, start.minus(Duration.ofMinutes(1)), start.plusSeconds(1),
                start.plus(Duration.ofHours(2)))) {
            lifecycle.runOnce(at);

            assertThat(snapshot(keysOf(kept, keptItem))).as("tại %s", at).isEqualTo(keys);
            assertThat(keysOf(cleaned, cleanedItem)).as("tại %s", at).isEmpty();
        }
        assertThat(redis.hasKey(FlashSaleKeys.session(upcoming))).as("lượt quét có làm việc: đã nạp phiên mới")
                .isTrue();
    }
}
