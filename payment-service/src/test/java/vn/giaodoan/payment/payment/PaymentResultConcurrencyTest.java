package vn.giaodoan.payment.payment;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.PaymentIntegrationTest;
import vn.giaodoan.payment.support.VnpayFixtures;

/**
 * Kết quả thanh toán đến đồng thời (research.md D151; kịch bản 18; SC-003): khóa dòng {@code payments} xếp hàng các lần
 * {@code apply}; một lần {@code APPLIED}, các lần còn lại {@code DUPLICATE} hoặc {@code SECOND_SUCCESS}, KHÔNG có lỗi trùng
 * khóa {@code uq_payment_transactions_success}, và đúng một {@code PaymentCompleted}. Mỗi kịch bản lặp {@value #ROUNDS}
 * vòng, mỗi vòng dữ liệu mới.
 */
class PaymentResultConcurrencyTest extends PaymentIntegrationTest {

    static final int ROUNDS = 30;
    private static final Instant DEADLINE = Instant.parse("2026-12-09T08:10:00Z");
    private static final Instant RECEIVED_AT = Instant.parse("2026-12-09T08:03:12Z");

    @Autowired
    PaymentResultService service;

    private VnpayFixtures fixtures;
    private ExecutorService pool;

    @BeforeEach
    void setUp() {
        fixtures = new VnpayFixtures(jdbc);
        pool = Executors.newFixedThreadPool(10);
    }

    @AfterEach
    void tearDown() {
        pool.shutdownNow();
    }

    private static PaymentResult success(String txnRef) {
        return new PaymentResult(txnRef, true, "14012345", "NCB", "00", "00", VnpayFixtures.PAID_AT, RECEIVED_AT);
    }

    /** Chạy đồng thời một {@code apply} cho mỗi phần tử của {@code txnRefs} (cùng xuất phát), trả các kết quả. */
    private List<ApplyOutcome> applyAtTheSameTime(List<String> txnRefs) throws Exception {
        CountDownLatch ready = new CountDownLatch(txnRefs.size());
        CountDownLatch go = new CountDownLatch(1);
        List<Future<ApplyOutcome>> futures = new ArrayList<>();
        for (String txnRef : txnRefs) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                go.await();
                return service.apply(success(txnRef));
            }));
        }
        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
        go.countDown();
        List<ApplyOutcome> outcomes = new ArrayList<>();
        for (Future<ApplyOutcome> future : futures) {
            outcomes.add(future.get(30, TimeUnit.SECONDS));
        }
        return outcomes;
    }

    private void assertExactlyOnePayment(long paymentId) {
        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo("PAID");
        assertThat(fixtures.paymentVersion(paymentId)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM payment_transactions WHERE payment_id = ? AND status = 'SUCCESS'", Integer.class,
                paymentId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE event_type = 'PaymentCompleted'",
                Integer.class)).isEqualTo(1);
    }

    @Test
    void twoConcurrentAppliesOfTheSameTransactionGiveOneAppliedAndOneDuplicate() throws Exception {
        for (int round = 1; round <= ROUNDS; round++) {
            jdbc.update("DELETE FROM outbox_events");
            long paymentId = fixtures.payment(OrderEvents.newOrderId(), "PENDING", DEADLINE);
            String txnRef = fixtures.transaction(paymentId, "PENDING");

            List<ApplyOutcome> outcomes = applyAtTheSameTime(List.of(txnRef, txnRef));

            assertThat(outcomes).as("vòng " + round).containsExactlyInAnyOrder(ApplyOutcome.APPLIED,
                    ApplyOutcome.DUPLICATE);
            assertExactlyOnePayment(paymentId);
        }
    }

    @Test
    void twoLinksSucceedingAtTheSameTimeGiveOneAppliedAndOneSecondSuccessWithoutAUniqueKeyError() throws Exception {
        for (int round = 1; round <= ROUNDS; round++) {
            jdbc.update("DELETE FROM outbox_events");
            long paymentId = fixtures.payment(OrderEvents.newOrderId(), "PENDING", DEADLINE);
            String first = fixtures.transaction(paymentId, "PENDING");
            String second = fixtures.transaction(paymentId, "PENDING");

            List<ApplyOutcome> outcomes = applyAtTheSameTime(List.of(first, second));

            assertThat(outcomes).as("vòng " + round).containsExactlyInAnyOrder(ApplyOutcome.APPLIED,
                    ApplyOutcome.SECOND_SUCCESS);
            assertExactlyOnePayment(paymentId);
            // giao dịch thua vẫn PENDING (không có kết quả nào được ghi cho nó)
            assertThat(jdbc.queryForObject(
                    "SELECT count(*) FROM payment_transactions WHERE payment_id = ? AND status = 'PENDING'",
                    Integer.class, paymentId)).isEqualTo(1);
        }
    }

    @Test
    void tenIdenticalSuccessfulResultsProduceExactlyOnePaymentCompleted() throws Exception {
        for (int round = 1; round <= ROUNDS; round++) {
            jdbc.update("DELETE FROM outbox_events");
            long paymentId = fixtures.payment(OrderEvents.newOrderId(), "PENDING", DEADLINE);
            String txnRef = fixtures.transaction(paymentId, "PENDING");

            List<ApplyOutcome> outcomes = applyAtTheSameTime(Collections.nCopies(10, txnRef));

            assertThat(outcomes.stream().filter(o -> o == ApplyOutcome.APPLIED).count()).as("vòng " + round)
                    .isEqualTo(1);
            assertThat(outcomes.stream().filter(o -> o == ApplyOutcome.DUPLICATE).count()).isEqualTo(9);
            assertExactlyOnePayment(paymentId);
        }
    }

    @Test
    void tenSuccessfulResultsSpreadOverTwoTransactionsStillProduceExactlyOnePaymentCompleted() throws Exception {
        for (int round = 1; round <= ROUNDS; round++) {
            jdbc.update("DELETE FROM outbox_events");
            long paymentId = fixtures.payment(OrderEvents.newOrderId(), "PENDING", DEADLINE);
            String first = fixtures.transaction(paymentId, "PENDING");
            String second = fixtures.transaction(paymentId, "PENDING");
            List<String> refs = new ArrayList<>();
            for (int i = 0; i < 5; i++) {
                refs.add(first);
                refs.add(second);
            }

            List<ApplyOutcome> outcomes = applyAtTheSameTime(refs);

            assertThat(outcomes.stream().filter(o -> o == ApplyOutcome.APPLIED).count()).as("vòng " + round)
                    .isEqualTo(1);
            assertThat(outcomes.stream().filter(o -> o == ApplyOutcome.DUPLICATE || o == ApplyOutcome.SECOND_SUCCESS)
                    .count()).isEqualTo(9);
            assertExactlyOnePayment(paymentId);
        }
    }
}
