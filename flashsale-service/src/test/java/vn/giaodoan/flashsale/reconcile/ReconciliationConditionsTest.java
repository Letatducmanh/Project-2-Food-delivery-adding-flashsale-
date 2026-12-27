package vn.giaodoan.flashsale.reconcile;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/** Phiên nào được đối soát và khi nào (tính năng 015, T091; US3 kịch bản 4, 11, 12; FR-301, FR-308). */
class ReconciliationConditionsTest extends ReconciliationTestBase {

    @Test
    void onlyEndedSessionsAreReconciled() {
        ActiveSession control = ended(0);
        long controlItem = item(control, 5);
        List<ActiveSession> others = new ArrayList<>();
        List<Long> otherItems = new ArrayList<>();
        int slot = 1;
        for (String status : List.of("ACTIVE", "SCHEDULED", "CANCELLED")) {
            ActiveSession template = ended(slot++);
            jdbc.update("UPDATE flash_sale_sessions SET status = ?, cancel_reason = ? WHERE id = ?", status,
                    "CANCELLED".equals(status) ? "Hủy trong test" : null, template.id());
            others.add(template);
            otherItems.add(item(template, 5));
        }
        List<String> kept = new ArrayList<>();
        for (int i = 0; i < others.size(); i++) {
            kept.addAll(keysOf(others.get(i), otherItems.get(i)));
        }
        Map<String, String> keys = snapshot(kept);

        run();

        assertThat(rows(controlItem)).containsExactly(line(5, 5, 0, 0));
        assertThat(rowCount()).isEqualTo(1);
        assertThat(snapshot()).isEqualTo(keys);
        assertThat(others).allSatisfy(session -> assertThat(reconciledAt(session)).isNull());
    }

    @Test
    void theCutoffIsInclusive() {
        ActiveSession onTime = session(CUTOFF.minus(Duration.ofMinutes(30)), CUTOFF, "ENDED");
        long onTimeItem = item(onTime, 5);
        ActiveSession tooRecent = session(CUTOFF, CUTOFF.plusMillis(1), "ENDED");
        long tooRecentItem = item(tooRecent, 5);

        run();

        assertThat(rows(onTimeItem)).containsExactly(line(5, 5, 0, 0));
        assertThat(rows(tooRecentItem)).isEmpty();
        assertThat(reconciledAt(tooRecent)).isNull();
        assertThat(keysOf(tooRecent, tooRecentItem)).hasSize(3);

        reconciliation.runOnce(NOW.plusMillis(1));

        assertThat(rows(tooRecentItem)).containsExactly(line(5, 5, 0, 0));
    }

    @Test
    void aSessionWithAReservationStillPendingOrUnexpiredWaits() {
        ActiveSession reserved = ended(0);
        long reservedItem = item(reserved, 5);
        UUID pending = reservation(reserved, reservedItem, 1, "RESERVED");
        ActiveSession unexpired = ended(1);
        long unexpiredItem = item(unexpired, 5);
        reservation(unexpired, unexpiredItem, 1, "ORDERED", NOW.plusSeconds(1));
        ActiveSession clean = ended(2);
        long cleanItem = item(clean, 5);
        List<String> kept = new ArrayList<>(keysOf(reserved, reservedItem));
        kept.addAll(keysOf(unexpired, unexpiredItem));
        Map<String, String> keys = snapshot(kept);

        run();

        assertThat(rows(cleanItem)).containsExactly(line(5, 5, 0, 0));
        assertThat(rows(reservedItem)).isEmpty();
        assertThat(rows(unexpiredItem)).isEmpty();
        assertThat(snapshot()).isEqualTo(keys);
        assertThat(reconciledAt(reserved)).isNull();
        assertThat(reconciledAt(unexpired)).isNull();

        jdbc.update("UPDATE flash_sale_reservations SET status = 'ORDERED', order_id = 9999 WHERE id = ?", pending);
        reconciliation.runOnce(NOW.plusSeconds(2));

        assertThat(rows(reservedItem)).containsExactly(line(5, 4, 1, 0));
        assertThat(rows(unexpiredItem)).containsExactly(line(5, 4, 1, 0));
    }

    @Test
    void manyBlockedSessionsDoNotStarveTheOneBehindThem() {
        // Ô 1 đến 11 cũ hơn ô 0 nên đứng trước trong thứ tự xét; 11 phiên là hơn một trang (10)
        for (int slot = 1; slot <= 11; slot++) {
            ActiveSession blocked = ended(slot);
            reservation(blocked, item(blocked, 5), 1, "RESERVED");
        }
        ActiveSession clean = ended(0);
        long cleanItem = item(clean, 5);

        run();

        assertThat(rows(cleanItem)).containsExactly(line(5, 5, 0, 0));
        assertThat(rowCount()).isEqualTo(1);
        assertThat(reconciledAt(clean)).isNotNull();
    }

    @Test
    void aReservationCancelledBeforeTheMarkIsNotCountedAsHeld() {
        ActiveSession session = ended(0);
        long itemId = item(session, 10);
        UUID late = reservation(session, itemId, 2, "ORDERED", session.endAt().plus(Duration.ofMinutes(4)));
        cancelOrderOf(late);

        run();

        assertThat(rows(itemId)).containsExactly(line(10, 10, 0, 0));
        assertThat(fsKeys()).isEmpty();
    }

    @Test
    void aCancellationAfterTheReconciliationChangesNeitherTheLineNorTheKeys() {
        ActiveSession session = ended(0);
        long itemId = item(session, 10);
        UUID held = reservation(session, itemId, 2, "ORDERED");
        run();
        assertThat(rows(itemId)).containsExactly(line(10, 8, 2, 0));

        cancelOrderOf(held);
        run();

        assertThat(statusOf(held)).isEqualTo("RELEASED");
        assertThat(fixtures.soldQuantity(itemId)).isZero();
        assertThat(rows(itemId)).containsExactly(line(10, 8, 2, 0));
        assertThat(fsKeys()).isEmpty();
    }
}
