package vn.giaodoan.flashsale.reservation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import vn.giaodoan.flashsale.web.ErrorCode;

/** C1 (tính năng 014, T054; US2-6): 100 khách tranh một suất, 20 lần. Test đỏ của đột biến L6 và L8. */
class PurchaseOneSlotRaceTest extends PurchaseConcurrencyTestBase {

    @Test
    void aHundredCustomersForOneSlotGiveExactlyOneReservation() throws Exception {
        for (int iteration = 0; iteration < ITERATIONS; iteration++) {
            long itemId = newItem(1, 1);

            List<Answer> answers = race(itemId, buyers(100, 1));

            assertThat(answers.stream().filter(Answer::succeeded)).as("lần %d", iteration).hasSize(1);
            assertThat(answers.stream().filter(answer -> answer.refusal() == ErrorCode.SOLD_OUT)).hasSize(99);
            assertNoRollback(spy);
            assertInvariants(itemId, 1, answers);
        }
    }
}
