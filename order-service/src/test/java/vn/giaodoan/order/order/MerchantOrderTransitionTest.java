package vn.giaodoan.order.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.order.support.OrderFixtures;
import vn.giaodoan.order.support.OrderIntegrationTest;

/**
 * Quán đổi trạng thái đơn (FR-041–FR-047, contracts/merchant-order-api.md mục 4, US2 kịch bản 3–9): thời điểm,
 * {@code version}, mốc lịch sử, outbox của từng bước; bước sai → {@code 409}; quán khác → {@code 403}.
 */
class MerchantOrderTransitionTest extends OrderIntegrationTest {

    private static final long OWNER = 77;
    private static final Identity ME = asMerchant(OWNER);
    private static final Instant T0 = Instant.parse("2026-12-07T03:00:00Z");
    private static final Instant NOW = T0.plusSeconds(120);

    private OrderFixtures fixtures;

    @BeforeEach
    void fixedClock() {
        clock.setInstant(NOW);
    }

    private long insert(String status) {
        if (fixtures == null) {
            fixtures = new OrderFixtures(jdbc);
        }
        return fixtures.insert(OrderFixtures.order().merchant(OWNER).status(status).createdAt(T0));
    }

    private Response act(long id, String action, Identity who) {
        if ("reject".equals(action)) {
            return postJson("/merchant/orders/" + id + "/reject", who, "{\"reason\":\"  Hết nguyên liệu  \"}");
        }
        return call("POST", "/merchant/orders/" + id + "/" + action, who);
    }

    private Map<String, Object> row(long id) {
        return jdbc.queryForMap("SELECT * FROM orders WHERE id = ?", id);
    }

    private int historyCount(long id) {
        return jdbc.queryForObject("SELECT count(*) FROM order_status_history WHERE order_id = ?", Integer.class, id);
    }

    private List<Map<String, Object>> outbox(long id) {
        return jdbc.queryForList("SELECT event_type, aggregate_id, payload::text AS payload FROM outbox_events"
                + " WHERE aggregate_id = ?", Long.toString(id));
    }

    @Nested
    class ValidSteps {

        @ParameterizedTest(name = "{1} từ {0}")
        @CsvSource({
            "PENDING_CONFIRMATION, confirm,          CONFIRMED,  confirmed_at,  OrderConfirmed",
            "PENDING_CONFIRMATION, reject,           CANCELLED,  cancelled_at,  OrderCancelled",
            "CONFIRMED,            start-preparing,  PREPARING,  preparing_at,  ",
            "PREPARING,            start-delivering, DELIVERING, delivering_at, OrderDelivering",
            "DELIVERING,           complete,         COMPLETED,  completed_at,  OrderCompleted"})
        void eachStepWritesItsTimeVersionHistoryAndEvent(String from, String action, String to, String column,
                String event) {
            long id = insert(from);

            Response response = act(id, action, ME);

            assertThat(response.status()).as(response.text()).isEqualTo(200);
            assertThat(response.json().get("status").asString()).isEqualTo(to);
            assertThat(response.json().get("timeline")).hasSize(2);
            Map<String, Object> order = row(id);
            assertThat(order.get("status")).isEqualTo(to);
            assertThat(((java.sql.Timestamp) order.get(column)).toInstant()).isEqualTo(NOW);
            assertThat(((java.sql.Timestamp) order.get("updated_at")).toInstant()).isEqualTo(NOW);
            assertThat(order.get("version")).isEqualTo(1);

            Map<String, Object> history = jdbc.queryForMap("SELECT from_status, to_status, actor_type, actor_id,"
                    + " created_at FROM order_status_history WHERE order_id = ? AND from_status IS NOT NULL", id);
            assertThat(history).containsEntry("from_status", from).containsEntry("to_status", to)
                    .containsEntry("actor_type", "MERCHANT").containsEntry("actor_id", OWNER);

            List<Map<String, Object>> events = outbox(id);
            if (event == null) {
                assertThat(events).isEmpty();
            } else {
                assertThat(events).hasSize(1);
                assertThat(events.get(0).get("event_type")).isEqualTo(event);
                JsonNode payload = JSON.readTree((String) events.get(0).get("payload"));
                assertThat(payload.get("eventType").asString()).isEqualTo(event);
                assertThat(payload.get("status").asString()).isEqualTo(to);
                assertThat(payload.get("orderId").asLong()).isEqualTo(id);
                assertThat(payload.get("merchantId").asLong()).isEqualTo(OWNER);
                assertThat(Instant.parse(payload.get("occurredAt").asString())).isEqualTo(NOW);
                assertThat(payload.has("cancelNote")).isFalse();
            }
        }

        @Test
        void rejectWritesTheReasonAsCancelNote() {
            long id = insert("PENDING_CONFIRMATION");

            JsonNode body = act(id, "reject", ME).json();

            assertThat(body.get("cancelReason").asString()).isEqualTo("RESTAURANT_REJECTED");
            assertThat(body.get("cancelNote").asString()).isEqualTo("Hết nguyên liệu");
            assertThat(row(id)).containsEntry("cancel_reason", "RESTAURANT_REJECTED")
                    .containsEntry("cancel_note", "Hết nguyên liệu");
            assertThat(jdbc.queryForObject("SELECT note FROM order_status_history WHERE order_id = ?"
                    + " AND to_status = 'CANCELLED'", String.class, id)).isEqualTo("Hết nguyên liệu");
            JsonNode payload = JSON.readTree((String) outbox(id).get(0).get("payload"));
            assertThat(payload.get("cancelReason").asString()).isEqualTo("RESTAURANT_REJECTED");
            assertThat(payload.get("paymentStatus").asString()).isEqualTo("UNPAID");
        }

        @Test
        void confirmAfterTheDeadlineStillSucceeds() {
            long id = insert("PENDING_CONFIRMATION");
            clock.setInstant(T0.plusSeconds(3600));

            assertThat(act(id, "confirm", ME).status()).isEqualTo(200);
        }

        @Test
        void completeMarksACodOrderPaid() {
            long id = insert("DELIVERING");

            act(id, "complete", ME);

            // FR-102: đơn COD hoàn tất là đã thu tiền; paid_at đặt cùng lúc hoàn tất
            assertThat(row(id)).containsEntry("payment_status", "PAID");
            assertThat(row(id).get("paid_at")).isNotNull();
            assertThat(row(id).get("paid_at")).isEqualTo(row(id).get("completed_at"));
            JsonNode payload = JSON.readTree((String) outbox(id).get(0).get("payload"));
            assertThat(payload.get("paymentStatus").asString()).isEqualTo("PAID");
        }

        @Test
        void aFullJourneyFromPendingToCompleted() {
            long id = insert("PENDING_CONFIRMATION");
            for (String action : List.of("confirm", "start-preparing", "start-delivering", "complete")) {
                assertThat(act(id, action, ME).status()).as(action).isEqualTo(200);
            }

            assertThat(row(id)).containsEntry("status", "COMPLETED").containsEntry("version", 4);
            assertThat(historyCount(id)).isEqualTo(5);
            assertThat(outbox(id)).extracting(e -> e.get("event_type"))
                    .containsExactlyInAnyOrder("OrderConfirmed", "OrderDelivering", "OrderCompleted");
        }
    }

    @Nested
    class RejectReason {

        @ParameterizedTest
        @ValueSource(strings = {"{}", "{\"reason\":null}", "{\"reason\":\"   \"}", "{\"reason\":1}"})
        void aMissingOrBlankReasonIs400AtReason(String body) {
            long id = insert("PENDING_CONFIRMATION");

            Response response = postJson("/merchant/orders/" + id + "/reject", ME, body);

            assertThat(response.status()).isEqualTo(400);
            assertThat(response.json().get("errors").get(0).get("field").asString()).isEqualTo("reason");
            assertThat(row(id)).containsEntry("status", "PENDING_CONFIRMATION");
        }

        @Test
        void aReasonOf256CharactersIs400And255IsAccepted() {
            long id = insert("PENDING_CONFIRMATION");

            assertThat(postJson("/merchant/orders/" + id + "/reject", ME,
                    "{\"reason\":\"" + "x".repeat(256) + "\"}").status()).isEqualTo(400);
            assertThat(postJson("/merchant/orders/" + id + "/reject", ME,
                    "{\"reason\":\"" + "x".repeat(255) + "\"}").status()).isEqualTo(200);
        }

        @Test
        void theReasonIsCheckedBeforeTheStatus() {
            long id = insert("COMPLETED");

            Response response = postJson("/merchant/orders/" + id + "/reject", ME, "{}");

            assertThat(response.status()).isEqualTo(400);
        }

        @Test
        void aMissingBodyIs400() {
            long id = insert("PENDING_CONFIRMATION");

            assertThat(call("POST", "/merchant/orders/" + id + "/reject", ME, "Content-Type", "application/json")
                    .status()).isEqualTo(400);
        }
    }

    @Nested
    class InvalidSteps {

        @ParameterizedTest(name = "{1} từ {0}")
        @CsvSource({
            "CONFIRMED, confirm", "PREPARING, confirm", "COMPLETED, confirm", "CANCELLED, confirm",
            "CONFIRMED, reject", "DELIVERING, reject", "CANCELLED, reject",
            "PENDING_CONFIRMATION, start-preparing", "PREPARING, start-preparing",
            "PENDING_CONFIRMATION, start-delivering", "CONFIRMED, start-delivering", "DELIVERING, start-delivering",
            "PENDING_CONFIRMATION, complete", "CONFIRMED, complete", "PREPARING, complete", "COMPLETED, complete"})
        void anInvalidStepIs409WithTheCurrentStatusAndWritesNothing(String from, String action) {
            long id = insert(from);

            Response response = act(id, action, ME);

            assertThat(response.status()).as(response.text()).isEqualTo(409);
            assertThat(response.json().get("code").asString()).isEqualTo("INVALID_STATUS_TRANSITION");
            assertThat(response.json().get("details").get("currentStatus").asString()).isEqualTo(from);
            assertThat(row(id)).containsEntry("status", from).containsEntry("version", 0);
            assertThat(historyCount(id)).isEqualTo(1);
            assertThat(outbox(id)).isEmpty();
        }

        @Test
        void aMissingOrderIs404() {
            assertThat(act(999_999, "confirm", ME).json().get("code").asString()).isEqualTo("ORDER_NOT_FOUND");
            assertThat(call("POST", "/merchant/orders/abc/confirm", ME).status()).isEqualTo(404);
        }
    }

    @Nested
    class AnotherMerchant {

        @ParameterizedTest
        @CsvSource({"PENDING_CONFIRMATION, confirm", "PENDING_CONFIRMATION, reject", "CONFIRMED, start-preparing",
            "PREPARING, start-delivering", "DELIVERING, complete"})
        void isForbiddenOnEveryRouteAndTheOrderIsUnchanged(String from, String action) {
            long id = insert(from);

            Response response = act(id, action, asMerchant(OWNER + 1));

            assertThat(response.status()).isEqualTo(403);
            assertThat(response.json().get("code").asString()).isEqualTo("FORBIDDEN");
            assertThat(row(id)).containsEntry("status", from).containsEntry("version", 0);
            assertThat(historyCount(id)).isEqualTo(1);
            assertThat(outbox(id)).isEmpty();
        }

        @Test
        void aCustomerCannotUseTheMerchantRoutes() {
            long id = insert("PENDING_CONFIRMATION");

            assertThat(act(id, "confirm", asCustomer(501)).status()).isEqualTo(403);
        }
    }
}
