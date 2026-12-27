package vn.giaodoan.flashsale.reconcile;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import vn.giaodoan.flashsale.redis.FlashSaleKeys;

/**
 * Bảy trường hợp của research.md D239 (tính năng 015, T092; US3 kịch bản 10; FR-304, FR-307). Mỗi ca chạy thêm một lượt để
 * thấy phiên không bị xử lý lần nữa.
 */
class ReconciliationSpecialCasesTest extends ReconciliationTestBase {

    @Test
    void aSoldItemThatLostItsKeysGetsNoLineAndTheRestOfTheKeysStay() {
        ActiveSession session = ended(0);
        long lost = item(session, 10);
        long other = item(session, 5);
        reservation(session, lost, 1, "RELEASED");
        redis.delete(FlashSaleKeys.stock(lost));
        redis.delete(FlashSaleKeys.item(lost));

        assertUnreadable(session, lost, other);
    }

    @Test
    void anItemThatStillHasItsHashButNoStockIsTreatedAsLost() {
        ActiveSession session = ended(0);
        long lost = item(session, 10);
        long other = item(session, 5);
        redis.delete(FlashSaleKeys.stock(lost));

        assertUnreadable(session, lost, other);
    }

    @Test
    void aStockThatIsNotAWholeNumberIsTreatedAsLost() {
        ActiveSession session = ended(0);
        long lost = item(session, 10);
        long other = item(session, 5);
        redis.opsForValue().set(FlashSaleKeys.stock(lost), "khong-phai-so");

        assertUnreadable(session, lost, other);
    }

    private void assertUnreadable(ActiveSession session, long lost, long other) {
        Map<String, String> keys = snapshot();

        List<String> events = logged(this::run);

        assertThat(rows(lost)).isEmpty();
        assertThat(rows(other)).containsExactly(line(5, 5, 0, 0));
        assertThat(snapshot()).isEqualTo(keys);
        assertThat(reconciledAt(session)).isNotNull();
        assertThat(warnings(events)).singleElement().asString().contains("Không đối soát được",
                "sessionId=" + session.id(), "itemId=" + lost);
        assertNothingMoreHappens();
    }

    @Test
    void anItemThatWasNeverLoadedDoesNotStopTheCleanUp() {
        ActiveSession session = ended(0);
        long loaded = item(session, 5);
        long neverLoaded = fixtures.insertApprovedItem(session.id(), 802, 10, 1, null);

        List<String> events = logged(this::run);

        assertThat(rows(neverLoaded)).isEmpty();
        assertThat(rows(loaded)).containsExactly(line(5, 5, 0, 0));
        assertThat(fsKeys()).isEmpty();
        assertThat(reconciledAt(session)).isNotNull();
        assertThat(events).filteredOn(event -> event.contains("Món chưa từng nạp")).singleElement().asString()
                .startsWith("INFO ").contains("itemId=" + neverLoaded);
        assertThat(warnings(events)).isEmpty();
        assertNothingMoreHappens();
    }

    @Test
    void aSessionWithoutItemsLosesItsKeyAndIsMarked() {
        ActiveSession session = ended(0);

        run();

        assertThat(fsKeys()).isEmpty();
        assertThat(reconciledAt(session)).isNotNull();
        assertThat(rowCount()).isZero();
        assertNothingMoreHappens();
    }

    @Test
    void aSessionThatHasItsLinesButWasNotCleanedIsCleanedWithoutReadingAgain() {
        ActiveSession session = ended(0);
        long itemId = item(session, 10);
        reservation(session, itemId, 2, "ORDERED");
        jdbc.update("""
                INSERT INTO flash_sale_reconciliations (item_id, total_quantity, redis_remaining, db_active_count)
                VALUES (?, 10, 8, 2)""", itemId);
        redis.opsForValue().set(FlashSaleKeys.stock(itemId), "3");

        List<String> events = logged(this::run);

        assertThat(rows(itemId)).containsExactly(line(10, 8, 2, 0));
        assertThat(fsKeys()).isEmpty();
        assertThat(reconciledAt(session)).isNotNull();
        assertThat(warnings(events)).isEmpty();
        assertNothingMoreHappens();
    }

    @Test
    void aSessionAlreadyMarkedIsLeftAlone() {
        ActiveSession marked = ended(1);
        long markedItem = item(marked, 5);
        markReconciled(marked, NOW.minus(Duration.ofDays(1)));
        ActiveSession control = ended(0);
        long controlItem = item(control, 5);
        Map<String, String> keys = snapshot(keysOf(marked, markedItem));

        run();

        assertThat(rows(controlItem)).containsExactly(line(5, 5, 0, 0));
        assertThat(rows(markedItem)).isEmpty();
        assertThat(snapshot()).isEqualTo(keys);
        assertThat(reconciledAt(marked)).isEqualTo(NOW.minus(Duration.ofDays(1)));
        assertNothingMoreHappens();
    }

    private void assertNothingMoreHappens() {
        int rows = rowCount();
        Map<String, String> keys = snapshot();

        List<String> events = logged(this::run);

        assertThat(rowCount()).isEqualTo(rows);
        assertThat(snapshot()).isEqualTo(keys);
        assertThat(events).isEmpty();
    }
}
