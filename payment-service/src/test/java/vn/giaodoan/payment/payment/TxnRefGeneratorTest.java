package vn.giaodoan.payment.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.PaymentIntegrationTest;
import vn.giaodoan.payment.support.VnpayFixtures;

/**
 * {@code txn_ref} gửi VNPay (research.md D149, FR-125): mã đơn + {@code T} + 8 ký tự hex chữ hoa ngẫu nhiên = 21 ký tự chỉ
 * gồm chữ và số, vừa cột {@code VARCHAR(50)}; trùng {@code uq_payment_transactions_txn_ref} thì sinh lại, tối đa 3 lần rồi
 * lỗi.
 */
class TxnRefGeneratorTest extends PaymentIntegrationTest {

    private static final String ORDER_CODE = "DH2612090001";
    private static final Pattern FORMAT = Pattern.compile("DH2612090001T[0-9A-F]{8}");
    private static final Instant NOW = Instant.parse("2026-12-09T08:00:00Z");

    private long paymentId;

    @BeforeEach
    void payment() {
        paymentId = new VnpayFixtures(jdbc).payment(OrderEvents.newOrderId(), "PENDING", NOW.plusSeconds(600));
    }

    @Test
    void aTxnRefIsTheOrderCodePlusTPlusEightUpperCaseHexCharacters() {
        String txnRef = new TxnRefGenerator().generate(ORDER_CODE);

        assertThat(txnRef).hasSize(21).matches(FORMAT).startsWith(ORDER_CODE + "T").matches("[0-9A-Za-z]+");
        assertThat(txnRef.length()).isLessThanOrEqualTo(50);
    }

    @Test
    void theSuffixComesFromTheFirstEightHexDigitsOfAUuidInUpperCase() {
        TxnRefGenerator generator = new TxnRefGenerator(() -> UUID.fromString("abcdef01-2345-6789-abcd-ef0123456789"));

        assertThat(generator.generate(ORDER_CODE)).isEqualTo("DH2612090001TABCDEF01");
    }

    @Test
    void successiveValuesDiffer() {
        TxnRefGenerator generator = new TxnRefGenerator();
        Set<String> values = new HashSet<>();
        for (int i = 0; i < 1000; i++) {
            values.add(generator.generate(ORDER_CODE));
        }

        assertThat(values.size()).isGreaterThan(990);
    }

    @Test
    void theStoreInsertsAPendingTransactionAndReturnsItsTxnRef() {
        PaymentTransactionStore store = new PaymentTransactionStore(jdbc, new TxnRefGenerator());

        String txnRef = store.insertPending(paymentId, ORDER_CODE, VnpayFixtures.AMOUNT, "203.0.113.7", NOW,
                NOW.plusSeconds(600));

        assertThat(txnRef).matches(FORMAT);
        var row = jdbc.queryForMap("SELECT * FROM payment_transactions WHERE txn_ref = ?", txnRef);
        assertThat(row.get("status")).isEqualTo("PENDING");
        assertThat(((Number) row.get("payment_id")).longValue()).isEqualTo(paymentId);
        assertThat(((Number) row.get("amount")).longValue()).isEqualTo(VnpayFixtures.AMOUNT);
        assertThat(row.get("client_ip")).isEqualTo("203.0.113.7");
        assertThat(((java.sql.Timestamp) row.get("created_at")).toInstant()).isEqualTo(NOW);
        assertThat(((java.sql.Timestamp) row.get("expires_at")).toInstant()).isEqualTo(NOW.plusSeconds(600));
        assertThat(row.get("completed_at")).isNull();
    }

    @Test
    void aCollisionWithAnExistingTxnRefGeneratesAgainUpToThreeTimes() {
        UUID taken = UUID.fromString("abcdef01-0000-0000-0000-000000000000");
        UUID free = UUID.fromString("12345678-0000-0000-0000-000000000000");
        new VnpayFixtures(jdbc).transactionWithRef(paymentId, "DH2612090001TABCDEF01");
        Iterator<UUID> source = List.of(taken, taken, free).iterator();
        PaymentTransactionStore store = new PaymentTransactionStore(jdbc, new TxnRefGenerator(source::next));

        String txnRef = store.insertPending(paymentId, ORDER_CODE, VnpayFixtures.AMOUNT, "127.0.0.1", NOW,
                NOW.plusSeconds(600));

        assertThat(txnRef).isEqualTo("DH2612090001T12345678");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM payment_transactions", Integer.class)).isEqualTo(2);
    }

    @Test
    void threeCollisionsInARowFailAndInsertNothing() {
        UUID taken = UUID.fromString("abcdef01-0000-0000-0000-000000000000");
        new VnpayFixtures(jdbc).transactionWithRef(paymentId, "DH2612090001TABCDEF01");
        int[] calls = {0};
        PaymentTransactionStore store = new PaymentTransactionStore(jdbc, new TxnRefGenerator(() -> {
            calls[0]++;
            return taken;
        }));

        assertThatThrownBy(() -> store.insertPending(paymentId, ORDER_CODE, VnpayFixtures.AMOUNT, "127.0.0.1", NOW,
                NOW.plusSeconds(600))).isInstanceOf(IllegalStateException.class);

        assertThat(calls[0]).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM payment_transactions", Integer.class)).isEqualTo(1);
    }
}
