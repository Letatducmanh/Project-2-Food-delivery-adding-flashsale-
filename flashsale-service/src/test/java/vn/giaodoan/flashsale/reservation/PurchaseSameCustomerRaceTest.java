package vn.giaodoan.flashsale.reservation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import vn.giaodoan.flashsale.web.ErrorCode;

/** C3 (tính năng 014, T056; US2-8): hai khách, mỗi khách 50 yêu cầu song song, 20 lần. Test đỏ của đột biến L5. */
class PurchaseSameCustomerRaceTest extends PurchaseConcurrencyTestBase {

    @Test
    void fiftyParallelRequestsOfOneCustomerGiveOneReservation() throws Exception {
        for (int iteration = 0; iteration < ITERATIONS; iteration++) {
            long itemId = newItem(10, 1);

            List<Answer> answers = race(itemId, twoCustomersRepeating(50));

            for (long customer : new long[] {1000, 1001}) {
                List<Answer> own = answers.stream().filter(answer -> answer.customer() == customer).toList();
                assertThat(own.stream().filter(Answer::succeeded)).as("lần %d, khách %d", iteration, customer)
                        .hasSize(1);
                assertThat(own.stream().filter(answer -> answer.refusal() == ErrorCode.ALREADY_RESERVED)).hasSize(49);
            }
            assertNoRollback(spy);
            assertInvariants(itemId, 10, answers);
        }
    }
}
