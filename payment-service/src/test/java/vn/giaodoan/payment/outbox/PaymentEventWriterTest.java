package vn.giaodoan.payment.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.payment.support.PaymentIntegrationTest;

/**
 * {@link PaymentEventWriter} ghi sự kiện {@code payment-events} vào {@code outbox_events} (research.md D154, FR-140, FR-142;
 * contracts/payment-events.md mục 2): chạy BẮT BUỘC trong giao dịch của thay đổi thanh toán ({@code MANDATORY}), nên sự
 * kiện và thay đổi cùng thành công hoặc cùng rollback; phong bì {@code eventId} (= mã dòng), {@code eventType},
 * {@code occurredAt}; trường chung và trường thêm theo từng loại.
 */
class PaymentEventWriterTest extends PaymentIntegrationTest {

    private static final Instant OCCURRED = Instant.parse("2026-12-09T08:03:12.481Z");
    private static final Instant PAID_AT = Instant.parse("2026-12-09T08:03:11Z");
    private static final PaymentEventWriter.Subject SUBJECT = new PaymentEventWriter.Subject(61, "DH2612090001", 324,
            105_000);

    @Autowired
    PaymentEventWriter writer;

    @Autowired
    PlatformTransactionManager transactionManager;

    private TransactionTemplate inTransaction() {
        return new TransactionTemplate(transactionManager);
    }

    private Map<String, Object> onlyRow() {
        return jdbc.queryForMap("SELECT id, aggregate_type, aggregate_id, event_type, topic, status, retry_count, "
                + "last_error, sent_at, created_at, payload::text AS payload FROM outbox_events");
    }

    private JsonNode payloadOf(Map<String, Object> row) {
        return JSON.readTree((String) row.get("payload"));
    }

    private int count() {
        return jdbc.queryForObject("SELECT count(*) FROM outbox_events", Integer.class);
    }

    @Test
    void paymentCompletedCarriesTheCommonFieldsAndPaidAt() {
        UUID id = inTransaction().execute(status -> writer.writeCompleted(SUBJECT, PAID_AT, OCCURRED));

        Map<String, Object> row = onlyRow();
        assertThat(row.get("id")).isEqualTo(id);
        assertThat(row).containsEntry("aggregate_type", "Payment").containsEntry("aggregate_id", "61")
                .containsEntry("event_type", "PaymentCompleted").containsEntry("topic", "payment-events")
                .containsEntry("status", "PENDING");
        assertThat(((Number) row.get("retry_count")).intValue()).isZero();
        assertThat(row.get("last_error")).isNull();
        assertThat(row.get("sent_at")).isNull();
        JsonNode payload = payloadOf(row);
        assertThat(payload.get("eventId").asString()).isEqualTo(id.toString());
        assertThat(payload.get("eventType").asString()).isEqualTo("PaymentCompleted");
        assertThat(Instant.parse(payload.get("occurredAt").asString())).isEqualTo(OCCURRED);
        assertThat(payload.get("orderId").asLong()).isEqualTo(61);
        assertThat(payload.get("orderCode").asString()).isEqualTo("DH2612090001");
        assertThat(payload.get("customerId").asLong()).isEqualTo(324);
        assertThat(payload.get("amount").asLong()).isEqualTo(105_000);
        assertThat(payload.get("paymentMethod").asString()).isEqualTo("VNPAY");
        assertThat(Instant.parse(payload.get("paidAt").asString())).isEqualTo(PAID_AT);
        assertThat(payload.propertyNames()).containsExactlyInAnyOrder("eventId", "eventType", "occurredAt", "orderId",
                "orderCode", "customerId", "amount", "paymentMethod", "paidAt");
    }

    @Test
    void paymentFailedCarriesTheVnpayResponseCode() {
        UUID id = inTransaction().execute(status -> writer.writeFailed(SUBJECT, "24", OCCURRED));

        Map<String, Object> row = onlyRow();
        assertThat(row.get("id")).isEqualTo(id);
        assertThat(row).containsEntry("event_type", "PaymentFailed").containsEntry("aggregate_id", "61");
        JsonNode payload = payloadOf(row);
        assertThat(payload.get("vnpResponseCode").asString()).isEqualTo("24");
        assertThat(payload.propertyNames()).containsExactlyInAnyOrder("eventId", "eventType", "occurredAt", "orderId",
                "orderCode", "customerId", "amount", "paymentMethod", "vnpResponseCode");
    }

    @Test
    void paymentRefundedCarriesTheRefundIdReasonAndTime() {
        Instant refundedAt = Instant.parse("2026-12-09T09:30:00Z");
        UUID id = inTransaction()
                .execute(status -> writer.writeRefunded(SUBJECT, 17, "RESTAURANT_REJECTED", refundedAt, OCCURRED));

        Map<String, Object> row = onlyRow();
        assertThat(row.get("id")).isEqualTo(id);
        assertThat(row).containsEntry("event_type", "PaymentRefunded");
        JsonNode payload = payloadOf(row);
        assertThat(payload.get("refundId").asLong()).isEqualTo(17);
        assertThat(payload.get("refundReason").asString()).isEqualTo("RESTAURANT_REJECTED");
        assertThat(Instant.parse(payload.get("refundedAt").asString())).isEqualTo(refundedAt);
        assertThat(payload.propertyNames()).containsExactlyInAnyOrder("eventId", "eventType", "occurredAt", "orderId",
                "orderCode", "customerId", "amount", "paymentMethod", "refundId", "refundReason", "refundedAt");
    }

    @Test
    void everyEventHasItsOwnIdAndTheCreationTimeIsTheOccurrenceTime() {
        List<UUID> ids = inTransaction().execute(status -> List.of(writer.writeCompleted(SUBJECT, PAID_AT, OCCURRED),
                writer.writeRefunded(SUBJECT, 1, "LATE_PAYMENT", OCCURRED.plusSeconds(60), OCCURRED.plusSeconds(60))));

        assertThat(ids).doesNotHaveDuplicates();
        List<Instant> createdAt = jdbc.query("SELECT created_at FROM outbox_events ORDER BY created_at",
                (rs, i) -> rs.getTimestamp(1).toInstant());
        assertThat(createdAt).containsExactly(OCCURRED, OCCURRED.plusSeconds(60));
    }

    @Test
    void callingOutsideATransactionIsRefusedAndWritesNothing() {
        assertThatThrownBy(() -> writer.writeCompleted(SUBJECT, PAID_AT, OCCURRED))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> writer.writeFailed(SUBJECT, "24", OCCURRED))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> writer.writeRefunded(SUBJECT, 1, "LATE_PAYMENT", OCCURRED, OCCURRED))
                .isInstanceOf(IllegalTransactionStateException.class);

        assertThat(count()).isZero();
    }

    @Test
    void theEventRollsBackTogetherWithTheTransaction() {
        assertThatThrownBy(() -> inTransaction().executeWithoutResult(status -> {
            writer.writeCompleted(SUBJECT, PAID_AT, OCCURRED);
            throw new IllegalStateException("thay đổi thanh toán lỗi");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(count()).isZero();
    }
}
