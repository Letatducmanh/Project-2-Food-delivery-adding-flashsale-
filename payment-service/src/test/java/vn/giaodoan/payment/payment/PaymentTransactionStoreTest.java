package vn.giaodoan.payment.payment;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.PaymentIntegrationTest;
import vn.giaodoan.payment.support.VnpayFixtures;

/**
 * Lớp chặn của {@link PaymentTransactionStore#complete} (FR-152): kết quả chỉ ghi vào giao dịch còn {@code PENDING}. Test
 * gọi thẳng vào store vì {@code PaymentResultService.apply} đã trả {@code DUPLICATE} dưới khóa dòng trước khi tới đây, nên
 * điều kiện của câu {@code UPDATE} không lộ ra qua đường đó (bổ sung do đột biến M6 lần hai sống sót).
 */
class PaymentTransactionStoreTest extends PaymentIntegrationTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-09T08:00:00Z");
    private static final Instant PAY_DATE = Instant.parse("2026-12-09T08:03:11Z");
    private static final Instant COMPLETED_AT = Instant.parse("2026-12-09T08:03:12Z");
    private static final Instant LATER = Instant.parse("2026-12-09T09:30:00Z");

    @Autowired
    PaymentTransactionStore store;

    @Test
    void completeLeavesEveryColumnOfASuccessfulTransactionUntouched() {
        long id = transaction("SUCCESS", "NCB", "14000001", "00", "00", PAY_DATE, COMPLETED_AT);
        Map<String, Object> before = row(id);

        boolean changed = store.complete(id, false, "BIDV", "99999999", "24", "02", LATER, LATER);

        assertThat(changed).isFalse();
        assertThat(row(id)).isEqualTo(before);
    }

    @Test
    void completeLeavesEveryColumnOfAFailedTransactionUntouched() {
        long id = transaction("FAILED", "NCB", "14000002", "24", "02", PAY_DATE, COMPLETED_AT);
        Map<String, Object> before = row(id);

        boolean changed = store.complete(id, true, "BIDV", "99999999", "00", "00", LATER, LATER);

        assertThat(changed).isFalse();
        assertThat(row(id)).isEqualTo(before);
    }

    /** Ca đối chứng: cùng lời gọi trên giao dịch {@code PENDING} thì ghi đủ các cột. */
    @Test
    void completeWritesEveryResultColumnOfAPendingTransaction() {
        long id = transaction("PENDING", null, null, null, null, null, null);

        boolean changed = store.complete(id, true, "BIDV", "99999999", "00", "00", LATER, LATER);

        assertThat(changed).isTrue();
        assertThat(row(id)).containsEntry("status", "SUCCESS").containsEntry("bank_code", "BIDV")
                .containsEntry("vnp_transaction_no", "99999999").containsEntry("vnp_response_code", "00")
                .containsEntry("vnp_transaction_status", "00").containsEntry("vnp_pay_date", Timestamp.from(LATER))
                .containsEntry("completed_at", Timestamp.from(LATER));
    }

    // ---- findLatestPending (tính năng 012, T011/T012, research.md D179) ----

    @Test
    void findLatestPendingReturnsTheNewestPendingTransactionWithItsFields() {
        VnpayFixtures fixtures = new VnpayFixtures(jdbc);
        long paymentId = fixtures.payment(OrderEvents.newOrderId(), "PENDING", CREATED_AT.plusSeconds(600));
        fixtures.transaction(paymentId, "PENDING", CREATED_AT);
        String newest = fixtures.transaction(paymentId, "PENDING", CREATED_AT.plusSeconds(120));

        PaymentTransactionStore.Pending pending = store.findLatestPending(paymentId).orElseThrow();

        assertThat(pending.txnRef()).isEqualTo(newest);
        assertThat(pending.id()).isEqualTo(store.findByTxnRef(newest).orElseThrow().id());
        assertThat(pending.amount()).isEqualTo(VnpayFixtures.AMOUNT);
        assertThat(pending.expiresAt()).isEqualTo(CREATED_AT.plusSeconds(120).plusSeconds(600));
    }

    @Test
    void findLatestPendingSkipsSuccessAndFailedTransactionsCreatedLater() {
        VnpayFixtures fixtures = new VnpayFixtures(jdbc);
        long paymentId = fixtures.payment(OrderEvents.newOrderId(), "PENDING", CREATED_AT.plusSeconds(600));
        String pendingRef = fixtures.transaction(paymentId, "PENDING", CREATED_AT);
        fixtures.transaction(paymentId, "FAILED", CREATED_AT.plusSeconds(60));
        fixtures.transaction(paymentId, "SUCCESS", CREATED_AT.plusSeconds(90));

        assertThat(store.findLatestPending(paymentId)).map(PaymentTransactionStore.Pending::txnRef)
                .contains(pendingRef);
    }

    @Test
    void findLatestPendingIsEmptyWhenNothingIsPending() {
        VnpayFixtures fixtures = new VnpayFixtures(jdbc);
        long paymentId = fixtures.payment(OrderEvents.newOrderId(), "PENDING", CREATED_AT.plusSeconds(600));
        assertThat(store.findLatestPending(paymentId)).isEmpty();

        fixtures.transaction(paymentId, "FAILED", CREATED_AT);
        fixtures.transaction(paymentId, "SUCCESS", CREATED_AT.plusSeconds(30));
        assertThat(store.findLatestPending(paymentId)).isEmpty();
    }

    @Test
    void findLatestPendingNeverMixesInAnotherPayment() {
        VnpayFixtures fixtures = new VnpayFixtures(jdbc);
        long mine = fixtures.payment(OrderEvents.newOrderId(), "PENDING", CREATED_AT.plusSeconds(600));
        long other = fixtures.payment(OrderEvents.newOrderId(), "PENDING", CREATED_AT.plusSeconds(600));
        String mineRef = fixtures.transaction(mine, "PENDING", CREATED_AT);
        fixtures.transaction(other, "PENDING", CREATED_AT.plusSeconds(300));

        assertThat(store.findLatestPending(mine)).map(PaymentTransactionStore.Pending::txnRef).contains(mineRef);
    }

    private long transaction(String status, String bankCode, String transactionNo, String responseCode,
            String transactionStatus, Instant payDate, Instant completedAt) {
        long paymentId = new VnpayFixtures(jdbc).payment(OrderEvents.newOrderId(), "PENDING",
                CREATED_AT.plusSeconds(600));
        return jdbc.queryForObject("""
                INSERT INTO payment_transactions (payment_id, txn_ref, amount, status, client_ip, bank_code,
                    vnp_transaction_no, vnp_response_code, vnp_transaction_status, vnp_pay_date, expires_at, created_at,
                    completed_at)
                VALUES (?, ?, ?, ?, '127.0.0.1', ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""", Long.class, paymentId,
                UUID.randomUUID().toString(), VnpayFixtures.AMOUNT, status, bankCode, transactionNo, responseCode,
                transactionStatus, timestamp(payDate), timestamp(CREATED_AT.plusSeconds(600)), timestamp(CREATED_AT),
                timestamp(completedAt));
    }

    private Map<String, Object> row(long id) {
        return jdbc.queryForMap("SELECT * FROM payment_transactions WHERE id = ?", id);
    }

    private static Timestamp timestamp(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }
}
