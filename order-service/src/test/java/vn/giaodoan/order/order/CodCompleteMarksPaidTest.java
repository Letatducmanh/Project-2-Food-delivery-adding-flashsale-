package vn.giaodoan.order.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;
import vn.giaodoan.order.support.OrderIntegrationTest;
import vn.giaodoan.order.support.PaymentOrderFixtures;

/**
 * Hoàn tất đơn là đã thu tiền (tasks.md T034; research.md D156, FR-102, FR-103): {@code complete} đơn COD đặt
 * {@code payment_status = PAID} và {@code paid_at = now} trong cùng câu {@code UPDATE}; {@code OrderCompleted} mang
 * {@code paymentStatus} sau bước ({@code PAID}); đơn VNPAY đã {@code PAID} giữ {@code paid_at} cũ.
 */
class CodCompleteMarksPaidTest extends OrderIntegrationTest {

    private static final long OWNER = 77;
    private static final Identity ME = asMerchant(OWNER);
    private static final Instant T0 = Instant.parse("2026-12-09T03:00:00Z");
    private static final Instant NOW = T0.plusSeconds(1800);

    private PaymentOrderFixtures fixtures;

    @BeforeEach
    void fixedClock() {
        clock.setInstant(NOW);
        fixtures = new PaymentOrderFixtures(jdbc);
    }

    private Map<String, Object> row(long id) {
        return jdbc.queryForMap("SELECT * FROM orders WHERE id = ?", id);
    }

    private JsonNode completedEvent(long id) {
        String payload = jdbc.queryForObject("SELECT payload::text FROM outbox_events WHERE aggregate_id = ?"
                + " AND event_type = 'OrderCompleted'", String.class, Long.toString(id));
        return JSON.readTree(payload);
    }

    @Test
    void completeSetsPaidAndPaidAtToNowForACodOrder() {
        long id = fixtures.insert(PaymentOrderFixtures.order().cod().merchant(OWNER).status("DELIVERING")
                .createdAt(T0));

        Response response = call("POST", "/merchant/orders/" + id + "/complete", ME);

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.json().get("status").asString()).isEqualTo("COMPLETED");
        assertThat(response.json().get("paymentStatus").asString()).isEqualTo("PAID");
        Map<String, Object> order = row(id);
        assertThat(order).containsEntry("status", "COMPLETED").containsEntry("payment_status", "PAID")
                .containsEntry("version", 1);
        assertThat(((Timestamp) order.get("paid_at")).toInstant()).isEqualTo(NOW);
        assertThat(((Timestamp) order.get("completed_at")).toInstant()).isEqualTo(NOW);
    }

    @Test
    void orderCompletedCarriesPaymentStatusPaidForACodOrder() {
        long id = fixtures.insert(PaymentOrderFixtures.order().cod().merchant(OWNER).status("DELIVERING")
                .createdAt(T0));

        call("POST", "/merchant/orders/" + id + "/complete", ME);

        JsonNode event = completedEvent(id);
        assertThat(event.get("paymentStatus").asString()).isEqualTo("PAID");
        assertThat(event.get("paymentMethod").asString()).isEqualTo("COD");
        assertThat(event.get("status").asString()).isEqualTo("COMPLETED");
    }

    @Test
    void aPaidVnpayOrderKeepsItsOldPaidAt() {
        Instant paidAt = T0.plusSeconds(120);
        long id = fixtures.insert(PaymentOrderFixtures.order().merchant(OWNER).status("DELIVERING")
                .paymentStatus("PAID").paidAt(paidAt).createdAt(T0));

        Response response = call("POST", "/merchant/orders/" + id + "/complete", ME);

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        Map<String, Object> order = row(id);
        assertThat(order).containsEntry("payment_status", "PAID");
        assertThat(((Timestamp) order.get("paid_at")).toInstant()).isEqualTo(paidAt);
        assertThat(completedEvent(id).get("paymentStatus").asString()).isEqualTo("PAID");
    }

    @Test
    void otherStepsDoNotTouchThePaymentColumnsOfACodOrder() {
        long id = fixtures.insert(PaymentOrderFixtures.order().cod().merchant(OWNER).status("PENDING_CONFIRMATION")
                .createdAt(T0).confirmDeadline(T0.plusSeconds(420)));

        for (String action : new String[] {"confirm", "start-preparing", "start-delivering"}) {
            assertThat(call("POST", "/merchant/orders/" + id + "/" + action, ME).status()).as(action).isEqualTo(200);
            assertThat(row(id)).as(action).containsEntry("payment_status", "UNPAID").containsEntry("paid_at", null);
        }
    }
}
