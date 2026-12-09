package vn.giaodoan.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import vn.giaodoan.payment.support.PaymentIntegrationTest;

/**
 * {@code V2__vnpay_late_refund_reason_and_payment_deadline.sql} (tính năng 011, research.md D152, data-model.md mục 2):
 * thêm lý do hoàn {@code LATE_PAYMENT} và cột {@code payments.payment_deadline}. Lớp mới: không sửa test của 010.
 */
class SchemaMigrationV2Test extends PaymentIntegrationTest {

    private static final List<String> REASONS = List.of("CUSTOMER_CANCELLED", "RESTAURANT_REJECTED",
            "CONFIRMATION_TIMEOUT", "LATE_PAYMENT");

    @Test
    void v2MigrationFileIsOnTheClasspath() {
        assertThat(new ClassPathResource("db/migration/V2__vnpay_late_refund_reason_and_payment_deadline.sql").exists())
                .isTrue();
    }

    @Test
    void refundsReasonAcceptsExactlyTheFourValues() {
        for (String reason : REASONS) {
            long paymentId = insertPayment("DH26120900" + (10 + REASONS.indexOf(reason)), 5000 + REASONS.indexOf(reason));
            insertRefund(paymentId, reason, "REQ" + reason.length() + paymentId);
        }
        Integer stored = jdbc.queryForObject("SELECT count(DISTINCT reason) FROM refunds", Integer.class);
        assertThat(stored).isEqualTo(4);
    }

    @Test
    void refundsReasonRejectsAnUnknownValue() {
        long paymentId = insertPayment("DH2612090020", 9020);

        assertThatThrownBy(() -> insertRefund(paymentId, "SOMETHING_ELSE", "REQUNKNOWN0001"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_refunds_reason");
    }

    @Test
    void theConstraintKeepsItsNameAndListsOnlyTheFourReasons() {
        String definition = jdbc.queryForObject("SELECT pg_get_constraintdef(oid) FROM pg_constraint "
                + "WHERE conname = 'ck_refunds_reason' AND conrelid = 'refunds'::regclass", String.class);

        assertThat(definition).isNotNull();
        for (String reason : REASONS) {
            assertThat(definition).contains("'" + reason + "'");
        }
        // đúng bốn chuỗi trong ngoặc đơn: không giá trị thứ năm nào lọt vào
        assertThat(definition.chars().filter(c -> c == '\'').count()).isEqualTo(8);
    }

    @Test
    void paymentDeadlineIsANullableTimestamptzWithoutACheckConstraint() {
        List<java.util.Map<String, Object>> columns = jdbc.queryForList("SELECT data_type, is_nullable "
                + "FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'payments' "
                + "AND column_name = 'payment_deadline'");

        assertThat(columns).hasSize(1);
        assertThat(columns.get(0)).containsEntry("data_type", "timestamp with time zone")
                .containsEntry("is_nullable", "YES");

        Integer checks = jdbc.queryForObject("SELECT count(*) FROM pg_constraint WHERE conrelid = 'payments'::regclass "
                + "AND contype = 'c' AND pg_get_constraintdef(oid) LIKE '%payment_deadline%'", Integer.class);
        assertThat(checks).isZero();
    }

    @Test
    void aPaymentWithoutADeadlineIsStillAccepted() {
        long paymentId = insertPayment("DH2612090030", 9030);

        Object deadline = jdbc.queryForObject("SELECT payment_deadline FROM payments WHERE id = ?", Object.class,
                paymentId);
        assertThat(deadline).isNull();
    }

    @Test
    void theRefundReasonCommentMentionsLatePayment() {
        String comment = jdbc.queryForObject("SELECT col_description('refunds'::regclass, "
                + "(SELECT attnum FROM pg_attribute WHERE attrelid = 'refunds'::regclass AND attname = 'reason'))",
                String.class);

        assertThat(comment).contains("LATE_PAYMENT");
    }

    private long insertPayment(String orderCode, long orderId) {
        return jdbc.queryForObject("INSERT INTO payments (order_id, order_code, customer_id, method, amount) "
                + "VALUES (?, ?, 1, 'VNPAY', 105000) RETURNING id", Long.class, orderId, orderCode);
    }

    private void insertRefund(long paymentId, String reason, String requestId) {
        jdbc.update("INSERT INTO refunds (payment_id, amount, reason, vnp_request_id) VALUES (?, 105000, ?, ?)",
                paymentId, reason, requestId);
    }
}
