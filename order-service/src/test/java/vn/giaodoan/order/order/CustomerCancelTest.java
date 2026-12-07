package vn.giaodoan.order.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.order.support.OrderFixtures;
import vn.giaodoan.order.support.OrderIntegrationTest;

/**
 * Khách hủy đơn khi quán chưa xác nhận (FR-050, FR-051, contracts/order-api.md mục 4, US3 kịch bản 1–4).
 */
class CustomerCancelTest extends OrderIntegrationTest {

    private static final long CUSTOMER = 501;
    private static final long OWNER = 77;
    private static final Identity ME = asCustomer(CUSTOMER);
    private static final Instant T0 = Instant.parse("2026-12-07T03:00:00Z");
    private static final Instant NOW = T0.plusSeconds(90);

    private OrderFixtures fixtures;

    @BeforeEach
    void fixedClock() {
        clock.setInstant(NOW);
        fixtures = new OrderFixtures(jdbc);
    }

    private long insert(String status) {
        return fixtures.insert(OrderFixtures.order().customer(CUSTOMER).merchant(OWNER).status(status).createdAt(T0));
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

    @Nested
    class Success {

        @Test
        void withoutABodyTheOrderIsCancelledByTheCustomer() {
            long id = insert("PENDING_CONFIRMATION");

            Response response = call("POST", path(id), ME);

            assertThat(response.status()).as(response.text()).isEqualTo(200);
            JsonNode body = response.json();
            assertThat(body.get("status").asString()).isEqualTo("CANCELLED");
            assertThat(body.get("cancelReason").asString()).isEqualTo("CUSTOMER_CANCELLED");
            assertThat(body.get("cancelNote").isNull()).isTrue();
            assertThat(body.get("timeline")).hasSize(2);

            Map<String, Object> order = row(id);
            assertThat(order).containsEntry("status", "CANCELLED").containsEntry("cancel_reason", "CUSTOMER_CANCELLED")
                    .containsEntry("cancel_note", null).containsEntry("version", 1)
                    .containsEntry("payment_status", "UNPAID");
            assertThat(((java.sql.Timestamp) order.get("cancelled_at")).toInstant()).isEqualTo(NOW);
            assertThat(((java.sql.Timestamp) order.get("updated_at")).toInstant()).isEqualTo(NOW);

            Map<String, Object> history = jdbc.queryForMap("SELECT from_status, to_status, actor_type, actor_id, note"
                    + " FROM order_status_history WHERE order_id = ? AND from_status IS NOT NULL", id);
            assertThat(history).containsEntry("from_status", "PENDING_CONFIRMATION")
                    .containsEntry("to_status", "CANCELLED").containsEntry("actor_type", "CUSTOMER")
                    .containsEntry("actor_id", CUSTOMER).containsEntry("note", null);

            List<Map<String, Object>> events = outbox(id);
            assertThat(events).hasSize(1);
            assertThat(events.get(0).get("event_type")).isEqualTo("OrderCancelled");
            JsonNode payload = JSON.readTree((String) events.get(0).get("payload"));
            assertThat(payload.get("cancelReason").asString()).isEqualTo("CUSTOMER_CANCELLED");
            assertThat(payload.get("paymentStatus").asString()).isEqualTo("UNPAID");
            assertThat(payload.get("customerId").asLong()).isEqualTo(CUSTOMER);
            assertThat(payload.has("cancelNote")).isFalse();
        }

        @Test
        void anEmptyObjectIsAccepted() {
            long id = insert("PENDING_CONFIRMATION");

            assertThat(postJson(path(id), ME, "{}").status()).isEqualTo(200);
            assertThat(row(id)).containsEntry("status", "CANCELLED").containsEntry("cancel_note", null);
        }

        @Test
        void theReasonIsTrimmedAndStoredAsCancelNote() {
            long id = insert("PENDING_CONFIRMATION");

            JsonNode body = postJson(path(id), ME, "{\"reason\":\"  Đặt nhầm món  \"}").json();

            assertThat(body.get("cancelNote").asString()).isEqualTo("Đặt nhầm món");
            assertThat(row(id)).containsEntry("cancel_note", "Đặt nhầm món");
            assertThat(jdbc.queryForObject("SELECT note FROM order_status_history WHERE order_id = ?"
                    + " AND to_status = 'CANCELLED'", String.class, id)).isEqualTo("Đặt nhầm món");
            JsonNode payload = JSON.readTree((String) outbox(id).get(0).get("payload"));
            assertThat(payload.has("cancelNote")).isFalse();
        }

        @ParameterizedTest
        @ValueSource(strings = {"{\"reason\":\"   \"}", "{\"reason\":\"\"}", "{\"reason\":null}"})
        void aBlankReasonBecomesNull(String json) {
            long id = insert("PENDING_CONFIRMATION");

            assertThat(postJson(path(id), ME, json).status()).isEqualTo(200);
            assertThat(row(id)).containsEntry("cancel_note", null);
        }

        @Test
        void aReasonOf255CharactersIsAccepted() {
            long id = insert("PENDING_CONFIRMATION");

            assertThat(postJson(path(id), ME, "{\"reason\":\"" + "x".repeat(255) + "\"}").status()).isEqualTo(200);
        }
    }

    @Nested
    class InvalidBody {

        @ParameterizedTest
        @ValueSource(strings = {"{\"reason\":1}", "[1]", "khong-phai-json"})
        void aReasonOf256CharactersOrNotAStringIs400AtReasonAndNothingChanges(String json) {
            long id = insert("PENDING_CONFIRMATION");

            for (String body : List.of(json, "{\"reason\":\"" + "x".repeat(256) + "\"}")) {
                Response response = postJson(path(id), ME, body);

                assertThat(response.status()).as(body).isEqualTo(400);
                assertThat(response.json().get("code").asString()).isEqualTo("VALIDATION_ERROR");
                assertThat(response.json().get("errors").get(0).get("field").asString()).isEqualTo("reason");
            }
            assertThat(row(id)).containsEntry("status", "PENDING_CONFIRMATION").containsEntry("version", 0);
        }
    }

    @Nested
    class InvalidStatus {

        @ParameterizedTest
        @ValueSource(strings = {"CONFIRMED", "PREPARING", "DELIVERING", "COMPLETED"})
        void afterTheRestaurantConfirmedItIs409(String status) {
            long id = insert(status);

            Response response = call("POST", path(id), ME);

            assertThat(response.status()).isEqualTo(409);
            assertThat(response.json().get("code").asString()).isEqualTo("INVALID_STATUS_TRANSITION");
            assertThat(response.json().get("message").asString()).isEqualTo("Không thể hủy: quán đã xác nhận đơn");
            assertThat(response.json().get("details").get("currentStatus").asString()).isEqualTo(status);
            assertThat(row(id)).containsEntry("status", status).containsEntry("version", 0);
            assertThat(historyCount(id)).isEqualTo(1);
            assertThat(outbox(id)).isEmpty();
        }

        @Test
        void anAlreadyCancelledOrderIs409WithItsOwnMessage() {
            long id = insert("CANCELLED");

            Response response = call("POST", path(id), ME);

            assertThat(response.status()).isEqualTo(409);
            assertThat(response.json().get("message").asString()).isEqualTo("Đơn đã bị hủy");
            assertThat(response.json().get("details").get("currentStatus").asString()).isEqualTo("CANCELLED");
            assertThat(outbox(id)).isEmpty();
        }
    }

    @Nested
    class Ownership {

        @Test
        void anotherCustomersOrderIs404AndUnchanged() {
            long id = insert("PENDING_CONFIRMATION");

            Response response = call("POST", path(id), asCustomer(CUSTOMER + 1));

            assertThat(response.status()).isEqualTo(404);
            assertThat(response.json().get("code").asString()).isEqualTo("ORDER_NOT_FOUND");
            assertThat(row(id)).containsEntry("status", "PENDING_CONFIRMATION").containsEntry("version", 0);
            assertThat(historyCount(id)).isEqualTo(1);
            assertThat(outbox(id)).isEmpty();
        }

        @Test
        void aMissingOrNonNumericOrderIs404() {
            assertThat(call("POST", path(999_999), ME).json().get("code").asString()).isEqualTo("ORDER_NOT_FOUND");
            assertThat(call("POST", "/orders/abc/cancel", ME).status()).isEqualTo(404);
        }

        @Test
        void aMerchantCannotUseTheCustomerRoute() {
            long id = insert("PENDING_CONFIRMATION");

            assertThat(call("POST", path(id), asMerchant(OWNER)).status()).isEqualTo(403);
            assertThat(row(id)).containsEntry("status", "PENDING_CONFIRMATION");
        }
    }

    @Nested
    class Race {

        private static final int ROUNDS = 20;

        private ExecutorService pool;

        @BeforeEach
        void startPool() {
            pool = Executors.newFixedThreadPool(2);
        }

        @AfterEach
        void stopPool() {
            pool.shutdownNow();
        }

        @Test
        void cancelAndConfirmAtOnceHaveExactlyOneWinner() throws Exception {
            for (int round = 0; round < ROUNDS; round++) {
                long id = insert("PENDING_CONFIRMATION");
                CountDownLatch start = new CountDownLatch(1);
                Future<Response> cancel = pool.submit(() -> {
                    start.await();
                    return call("POST", path(id), ME);
                });
                Future<Response> confirm = pool.submit(() -> {
                    start.await();
                    return call("POST", "/merchant/orders/" + id + "/confirm", asMerchant(OWNER));
                });
                start.countDown();
                Response cancelled = cancel.get(30, TimeUnit.SECONDS);
                Response confirmed = confirm.get(30, TimeUnit.SECONDS);

                assertThat(List.of(cancelled.status(), confirmed.status())).containsExactlyInAnyOrder(200, 409);
                String status = jdbc.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, id);
                assertThat(status).isEqualTo(cancelled.status() == 200 ? "CANCELLED" : "CONFIRMED");
                if (cancelled.status() == 409) {
                    assertThat(cancelled.json().get("message").asString())
                            .isEqualTo("Không thể hủy: quán đã xác nhận đơn");
                }
                assertThat(jdbc.queryForObject("SELECT version FROM orders WHERE id = ?", Integer.class, id))
                        .isEqualTo(1);
                assertThat(historyCount(id)).isEqualTo(2);
                assertThat(outbox(id)).hasSize(1);
            }
        }
    }
}
