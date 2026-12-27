package vn.giaodoan.flashsale.reconcile;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/** Đối soát khi đóng phiên (tính năng 015, T090; US3 kịch bản 1, 2, 3, 5; FR-302 đến FR-304; SC-008). */
class ReconciliationTest extends ReconciliationTestBase {

    @Test
    void aMatchingSessionGetsOneLinePerItemAndLosesItsKeys() {
        ActiveSession session = ended(0);
        long a = item(session, 10);
        long b = item(session, 5);
        reservation(session, a, 2, "ORDERED");
        reservation(session, a, 2, "COMPLETED");
        reservation(session, a, 1, "RELEASED");
        ActiveSession other = session(NOW.plus(Duration.ofHours(1)), NOW.plus(Duration.ofHours(2)), "SCHEDULED");
        long c = item(other, 3);
        Map<String, String> otherKeys = snapshot(keysOf(other, c));

        List<String> events = logged(this::run);

        assertThat(rows(a)).containsExactly(line(10, 6, 4, 0));
        assertThat(rows(b)).containsExactly(line(5, 5, 0, 0));
        assertThat(snapshot()).isEqualTo(otherKeys);
        assertThat(reconciledAt(session)).isNotNull();
        assertThat(reconciledAt(other)).isNull();
        assertThat(warnings(events)).isEmpty();
    }

    @Test
    void aMismatchIsRecordedWarnedAboutAndTheKeysOfTheWholeSessionStay() {
        ActiveSession session = ended(0);
        long short_ = item(session, 10);
        long surplus = item(session, 10);
        long matching = item(session, 5);
        UUID first = reservation(session, short_, 2, "ORDERED");
        reservation(session, short_, 2, "COMPLETED");
        reservation(session, surplus, 3, "ORDERED");
        skewStock(short_, -2);
        skewStock(surplus, 2);
        Map<String, String> keys = snapshot();

        List<String> events = logged(this::run);

        assertThat(rows(short_)).containsExactly(line(10, 4, 4, 2));
        assertThat(rows(surplus)).containsExactly(line(10, 9, 3, -2));
        assertThat(rows(matching)).containsExactly(line(5, 5, 0, 0));
        assertThat(snapshot()).as("mọi khóa giữ giá trị và hạn").isEqualTo(keys);
        assertThat(reconciledAt(session)).isNotNull();
        assertThat(fixtures.soldQuantity(short_)).isEqualTo(4);
        assertThat(fixtures.soldQuantity(surplus)).isEqualTo(3);
        assertThat(fixtures.soldQuantity(matching)).isZero();
        assertThat(statusOf(first)).isEqualTo("ORDERED");
        assertThat(warnings(events)).hasSize(2).allMatch(event -> event.contains("Đối soát lệch")
                && event.contains("sessionId=" + session.id()));
        assertThat(warnings(events)).anySatisfy(event -> assertThat(event).contains("itemId=" + short_ + ",",
                "total=10,", "redisRemaining=4,", "dbActive=4,"));
        assertThat(warnings(events)).anySatisfy(event -> assertThat(event).contains("itemId=" + surplus + ",",
                "total=10,", "redisRemaining=9,", "dbActive=3,"));
    }

    @Test
    void aRemovedItemIsReconciledButPendingAndRejectedOnesAreNot() {
        ActiveSession session = ended(0);
        long removed = item(session, 10);
        reservation(session, removed, 2, "ORDERED");
        jdbc.update("UPDATE flash_sale_items SET status = 'REMOVED', review_note = 'Gỡ' WHERE id = ?", removed);
        long pending = fixtures.insertItem(session.id(), 801, 144, 77, 10, "PENDING");
        long rejected = fixtures.insertItem(session.id(), 802, 144, 77, 10, "REJECTED");

        run();

        assertThat(rows(removed)).containsExactly(line(10, 8, 2, 0));
        assertThat(rows(pending)).isEmpty();
        assertThat(rows(rejected)).isEmpty();
        assertThat(rowCount()).isEqualTo(1);
        assertThat(reconciledAt(session)).isNotNull();
        assertThat(fsKeys()).isEmpty();
    }

    @Test
    void asSecondRunAddsNothing() {
        ActiveSession matching = ended(0);
        item(matching, 5);
        ActiveSession mismatched = ended(1);
        skewStock(item(mismatched, 5), -1);
        run();
        assertThat(rowCount()).isEqualTo(2);
        Map<String, String> keys = snapshot();

        List<String> events = logged(this::run);

        assertThat(rowCount()).isEqualTo(2);
        assertThat(snapshot()).isEqualTo(keys);
        assertThat(events).isEmpty();
    }
}
