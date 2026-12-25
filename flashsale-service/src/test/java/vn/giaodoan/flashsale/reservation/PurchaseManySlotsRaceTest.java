package vn.giaodoan.flashsale.reservation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import vn.giaodoan.flashsale.web.ErrorCode;

/** C2 (tính năng 014, T055; US2-7): 100 khách tranh 30 suất, 20 lần mỗi biến thể. Test đỏ của đột biến L8. */
class PurchaseManySlotsRaceTest extends PurchaseConcurrencyTestBase {

    private List<Answer> oneRace(long itemId, int maxQuantity) throws Exception {
        List<Answer> answers = race(itemId, buyers(100, maxQuantity));

        assertThat(answers.stream().filter(answer -> !answer.succeeded())).extracting(Answer::refusal)
                .containsOnly(ErrorCode.SOLD_OUT);
        assertNoRollback(spy);
        assertInvariants(itemId, 30, answers);
        return answers;
    }

    @Test
    void mixedQuantitiesNeverSellMoreThanThirtySlots() throws Exception {
        for (int iteration = 0; iteration < ITERATIONS; iteration++) {
            oneRace(newItem(30, 3), 3);
        }
    }

    @Test
    void singleSlotOrdersSellExactlyThirty() throws Exception {
        for (int iteration = 0; iteration < ITERATIONS; iteration++) {
            List<Answer> answers = oneRace(newItem(30, 3), 1);

            assertThat(answers.stream().filter(Answer::succeeded)).as("lần %d", iteration).hasSize(30);
        }
    }
}
