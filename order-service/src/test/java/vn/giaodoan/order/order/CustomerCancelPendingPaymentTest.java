package vn.giaodoan.order.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import tools.jackson.databind.JsonNode;
import vn.giaodoan.order.support.OrderIntegrationTest;
import vn.giaodoan.order.support.PaymentOrderFixtures;

/**
 * Khách hủy đơn VNPAY đang chờ thanh toán (tasks.md T032; research.md D156, FR-164): {@code PENDING_PAYMENT} sang
 * {@code CANCELLED} lý do {@code CUSTOMER_CANCELLED} bằng cập nhật có điều kiện, mốc lịch sử của khách, một
 * {@code OrderCancelled} (chưa trả nên không có tiền để hoàn). Đơn của khách khác và đơn đã qua xác nhận giữ nguyên như
 * 008 (xem {@link CustomerCancelTest}).
 */
class CustomerCancelPendingPaymentTest extends OrderIntegrationTest {

    private static final long CUSTOMER = 501;
    private static final long OWNER = 77;
    private static final Identity ME = asCustomer(CUSTOMER);
    private static final Instant T0 = Instant.parse("2026-12-09T03:00:00Z");
    private static final Instant NOW = T0.plusSeconds(90);

    private PaymentOrderFixtures fixtures;

    @BeforeEach
    void fixedClock() {
        clock.setInstant(NOW);
        fixtures = new PaymentOrderFixtures(jdbc);
    }

    private long insert(String status) {
        return fixtures.insert(PaymentOrderFixtures.order().customer(CUSTOMER).merchant(OWNER).status(status)
                .createdAt(T0));
    }

    private static String path(long id) {
        return "/orders/" + id + "/cancel";
    }

    private Map<String, Object> row(long id) {
        return jdbc.queryForMap("SELECT * FROM orders WHERE id = ?", id);
    }

    private int historyCount(long id) {
        return jdbc.queryForObject("SELECT count(*) FROM order_status_history WHERE order_id = ?", Integer.class, id);
    }

    private List<Map<String, Object>> outbox(long id) {
        return jdbc.queryForList("SELECT event_type, payload::text AS payload FROM outbox_events WHERE aggregate_id = ?",
                Long.toString(id));
    }

    @Test
    void thePendingPaymentOrderOfTheCustomerIsCancelledByTheCustomer() {
        long id = insert("PENDING_PAYMENT");

        Response response = call("POST", path(id), ME);

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        JsonNode body = response.json();
        assertThat(body.get("status").asString()).isEqualTo("CANCELLED");
        assertThat(body.get("cancelReason").asString()).isEqualTo("CUSTOMER_CANCELLED");
        assertThat(body.get("paymentStatus").asString()).isEqualTo("UNPAID");
        assertThat(body.get("timeline")).hasSize(2);

        Map<String, Object> order = row(id);
        assertThat(order).containsEntry("status", "CANCELLED").containsEntry("cancel_reason", "CUSTOMER_CANCELLED")
                .containsEntry("version", 1).containsEntry("payment_status", "UNPAID").containsEntry("paid_at", null);
        assertThat(((java.sql.Timestamp) order.get("cancelled_at")).toInstant()).isEqualTo(NOW);
    }

    @Test
    void theHistoryEntryIsTheCustomersFromPendingPaymentToCancelled() {
        long id = insert("PENDING_PAYMENT");

        call("POST", path(id), ME);

        Map<String, Object> history = jdbc.queryForMap("SELECT from_status, to_status, actor_type, actor_id, note"
                + " FROM order_status_history WHERE order_id = ? AND from_status IS NOT NULL", id);
        assertThat(history).containsEntry("from_status", "PENDING_PAYMENT").containsEntry("to_status", "CANCELLED")
                .containsEntry("actor_type", "CUSTOMER").containsEntry("actor_id", CUSTOMER);
        assertThat(historyCount(id)).isEqualTo(2);
    }

    @Test
    void exactlyOneOrderCancelledEventWithPaymentStatusUnpaid() {
        long id = insert("PENDING_PAYMENT");

        call("POST", path(id), ME);

        List<Map<String, Object>> events = outbox(id);
        assertThat(events).hasSize(1);
        assertThat(events.get(0).get("event_type")).isEqualTo("OrderCancelled");
        JsonNode payload = JSON.readTree((String) events.get(0).get("payload"));
        assertThat(payload.get("cancelReason").asString()).isEqualTo("CUSTOMER_CANCELLED");
        assertThat(payload.get("paymentStatus").asString()).isEqualTo("UNPAID");
        assertThat(payload.get("paymentMethod").asString()).isEqualTo("VNPAY");
        assertThat(payload.get("status").asString()).isEqualTo("CANCELLED");
        assertThat(payload.get("customerId").asLong()).isEqualTo(CUSTOMER);
    }

    @Test
    void aReasonIsStoredAsTheCancelNoteButNeverInTheEvent() {
        long id = insert("PENDING_PAYMENT");

        postJson(path(id), ME, "{\"reason\":\"  Đổi ý  \"}");

        assertThat(row(id)).containsEntry("cancel_note", "Đổi ý");
        JsonNode payload = JSON.readTree((String) outbox(id).get(0).get("payload"));
        assertThat(payload.has("cancelNote")).isFalse();
    }

    @Test
    void anotherCustomersPendingPaymentOrderIs404AndUnchanged() {
        long id = insert("PENDING_PAYMENT");

        Response response = call("POST", path(id), asCustomer(CUSTOMER + 1));

        assertThat(response.status()).isEqualTo(404);
        assertThat(row(id)).containsEntry("status", "PENDING_PAYMENT").containsEntry("version", 0);
        assertThat(outbox(id)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"CONFIRMED", "PREPARING", "DELIVERING", "COMPLETED"})
    void afterTheRestaurantConfirmedItIsStill409WithTheSameMessage(String status) {
        long id = insert(status);

        Response response = call("POST", path(id), ME);

        assertThat(response.status()).isEqualTo(409);
        assertThat(response.json().get("code").asString()).isEqualTo("INVALID_STATUS_TRANSITION");
        assertThat(response.json().get("message").asString()).isEqualTo("Không thể hủy: quán đã xác nhận đơn");
        assertThat(response.json().get("details").get("currentStatus").asString()).isEqualTo(status);
        assertThat(outbox(id)).isEmpty();
    }

    @Test
    void anAlreadyCancelledOrderIsStill409WithItsOwnMessage() {
        long id = insert("CANCELLED");

        Response response = call("POST", path(id), ME);

        assertThat(response.status()).isEqualTo(409);
        assertThat(response.json().get("message").asString()).isEqualTo("Đơn đã bị hủy");
    }

    @Test
    void cancellingTwiceTheSecondCallIs409AndThereIsOneEvent() {
        long id = insert("PENDING_PAYMENT");

        assertThat(call("POST", path(id), ME).status()).isEqualTo(200);
        Response second = call("POST", path(id), ME);

        assertThat(second.status()).isEqualTo(409);
        assertThat(second.json().get("message").asString()).isEqualTo("Đơn đã bị hủy");
        assertThat(outbox(id)).hasSize(1);
    }
}
