package vn.giaodoan.order.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;
import vn.giaodoan.order.support.OrderIntegrationTest;

/**
 * Đặt đơn VNPAY (tasks.md T030; research.md D156, FR-101): đơn vào {@code PENDING_PAYMENT}, chưa trả, có hạn thanh toán
 * X và KHÔNG có hạn quán xác nhận; mọi kiểm tra khác như COD; đơn COD không đổi. Xem thêm {@link PlaceOrderFlowTest} cho
 * luồng COD đầy đủ.
 */
class PlaceOrderVnpayTest extends OrderIntegrationTest {

    private static final long CUSTOMER = 501;
    private static final long OWNER = 77;
    private static final long REST_A = 144;
    private static final Identity ME = asCustomer(CUSTOMER);
    private static final Instant NOW = Instant.parse("2026-12-09T03:00:00Z");
    /** 2 × 45 000 + 1 × 30 000 + phí 15 000. */
    private static final long CART_TOTAL = 135_000;

    @BeforeEach
    void seed() {
        clock.setInstant(NOW);
        RESTAURANT.putOpenRestaurant(REST_A, "Bún Chả Hàng Mành", OWNER, 15_000)
                .putSellableDish(901, REST_A, "Bún chả", 45_000)
                .putDish(902, REST_A, "Nem rán", 30_000, "APPROVED", false, true, false);
        addToCart(901, 2, "ít hành");
        addToCart(902, 1, null);
    }

    private void addToCart(long dishId, int quantity, String note) {
        String noteJson = note == null ? "null" : JSON.writeValueAsString(note);
        Response response = postJson("/cart/items", ME,
                "{\"dishId\":" + dishId + ",\"quantity\":" + quantity + ",\"note\":" + noteJson + "}");
        assertThat(response.status()).as(response.text()).isEqualTo(200);
    }

    private Response place(String method, long expectedTotal, String key) {
        Map<String, Object> body = PlaceOrderRequestValidationTest.validBody();
        body.put("paymentMethod", method);
        body.put("expectedTotal", expectedTotal);
        return postJson("/orders", ME, JSON.writeValueAsString(body), "Idempotency-Key", key);
    }

    private Response placeVnpay(long expectedTotal) {
        return place("VNPAY", expectedTotal, UUID.randomUUID().toString());
    }

    private Map<String, Object> row(long id) {
        return jdbc.queryForMap("SELECT * FROM orders WHERE id = ?", id);
    }

    private List<Integer> rowCounts() {
        return List.of(
                jdbc.queryForObject("SELECT count(*) FROM orders", Integer.class),
                jdbc.queryForObject("SELECT count(*) FROM order_items", Integer.class),
                jdbc.queryForObject("SELECT count(*) FROM order_status_history", Integer.class),
                jdbc.queryForObject("SELECT count(*) FROM outbox_events", Integer.class));
    }

    private Instant instant(long id, String column) {
        return jdbc.queryForObject("SELECT " + column + " FROM orders WHERE id = ?", Instant.class, id);
    }

    @Test
    void aVnpayOrderStartsPendingPaymentUnpaidWithAPaymentDeadlineAndNoConfirmDeadline() {
        Response response = placeVnpay(CART_TOTAL);

        assertThat(response.status()).as(response.text()).isEqualTo(201);
        JsonNode body = response.json();
        long id = body.get("id").asLong();
        assertThat(body.get("status").asString()).isEqualTo("PENDING_PAYMENT");
        assertThat(body.get("paymentMethod").asString()).isEqualTo("VNPAY");
        assertThat(body.get("paymentStatus").asString()).isEqualTo("UNPAID");
        assertThat(body.get("confirmDeadline").isNull()).isTrue();
        assertThat(body.get("confirmRemainingSeconds").isNull()).isTrue();
        assertThat(body.get("timeline")).hasSize(1);

        assertThat(row(id)).containsEntry("payment_method", "VNPAY")
                .containsEntry("status", "PENDING_PAYMENT")
                .containsEntry("payment_status", "UNPAID")
                .containsEntry("confirm_deadline", null)
                .containsEntry("paid_at", null)
                .containsEntry("version", 0)
                .containsEntry("total_amount", CART_TOTAL);
        assertThat(instant(id, "payment_deadline")).isEqualTo(NOW.plus(Duration.ofMinutes(10)));
        assertThat(instant(id, "created_at")).isEqualTo(NOW);
    }

    @Test
    void theFirstHistoryEntryGoesFromNothingToPendingPayment() {
        long id = placeVnpay(CART_TOTAL).json().get("id").asLong();

        List<Map<String, Object>> history = jdbc.queryForList(
                "SELECT from_status, to_status, actor_type, actor_id, note FROM order_status_history"
                        + " WHERE order_id = ?", id);
        assertThat(history).hasSize(1);
        assertThat(history.get(0)).containsEntry("from_status", null).containsEntry("to_status", "PENDING_PAYMENT")
                .containsEntry("actor_type", "CUSTOMER").containsEntry("actor_id", CUSTOMER)
                .containsEntry("note", null);
    }

    @Test
    void orderCreatedCarriesThePaymentDeadlineAndNoConfirmDeadline() {
        long id = placeVnpay(CART_TOTAL).json().get("id").asLong();

        Map<String, Object> outbox = jdbc.queryForMap(
                "SELECT event_type, aggregate_id, payload::text AS payload FROM outbox_events");
        assertThat(outbox).containsEntry("event_type", "OrderCreated").containsEntry("aggregate_id", Long.toString(id));
        JsonNode payload = JSON.readTree((String) outbox.get("payload"));
        assertThat(payload.get("paymentMethod").asString()).isEqualTo("VNPAY");
        assertThat(payload.get("status").asString()).isEqualTo("PENDING_PAYMENT");
        assertThat(payload.get("totalAmount").asLong()).isEqualTo(CART_TOTAL);
        assertThat(Instant.parse(payload.get("paymentDeadline").asString()))
                .isEqualTo(NOW.plus(Duration.ofMinutes(10)));
        assertThat(payload.has("confirmDeadline")).isTrue();
        assertThat(payload.get("confirmDeadline").isNull()).isTrue();
    }

    @Test
    void theCartIsClearedAfterAVnpayOrderIsCreated() {
        placeVnpay(CART_TOTAL);

        assertThat(redis("EXISTS", "cart:" + CUSTOMER)).isEqualTo("0");
        assertThat(rowCounts()).containsExactly(1, 2, 1, 1);
    }

    @Test
    void thePriceCheckIsTheSameAsForCod() {
        Response response = placeVnpay(CART_TOTAL - 1);

        assertThat(response.status()).as(response.text()).isEqualTo(409);
        assertThat(response.json().get("code").asString()).isEqualTo("PRICE_CHANGED");
        assertThat(rowCounts()).containsExactly(0, 0, 0, 0);
    }

    @Test
    void anUnavailableDishIsTheSameAsForCod() {
        RESTAURANT.putDish(902, REST_A, "Nem rán", 30_000, "APPROVED", false, false, false);

        Response response = placeVnpay(CART_TOTAL);

        assertThat(response.status()).as(response.text()).isEqualTo(409);
        assertThat(response.json().get("code").asString()).isEqualTo("DISH_UNAVAILABLE");
        assertThat(rowCounts()).containsExactly(0, 0, 0, 0);
    }

    @Test
    void aPausedRestaurantIsTheSameAsForCod() {
        RESTAURANT.putRestaurant(REST_A, "Bún Chả Hàng Mành", OWNER, "APPROVED", "PAUSED", 15_000);

        Response response = placeVnpay(CART_TOTAL);

        assertThat(response.status()).as(response.text()).isEqualTo(409);
        assertThat(response.json().get("code").asString()).isEqualTo("RESTAURANT_NOT_ACCEPTING_ORDERS");
        assertThat(rowCounts()).containsExactly(0, 0, 0, 0);
    }

    @Test
    void anEmptyCartIsTheSameAsForCod() {
        redis("DEL", "cart:" + CUSTOMER);

        Response response = placeVnpay(CART_TOTAL);

        assertThat(response.status()).as(response.text()).isEqualTo(409);
        assertThat(response.json().get("code").asString()).isEqualTo("CART_EMPTY");
    }

    @Test
    void theSameIdempotencyKeyReturnsTheSameVnpayOrder() {
        String key = UUID.randomUUID().toString();

        Response first = place("VNPAY", CART_TOTAL, key);
        Response second = place("VNPAY", CART_TOTAL, key);

        assertThat(first.status()).isEqualTo(201);
        assertThat(second.status()).isEqualTo(200);
        assertThat(second.json().get("id").asLong()).isEqualTo(first.json().get("id").asLong());
        assertThat(second.json().get("status").asString()).isEqualTo("PENDING_PAYMENT");
        assertThat(rowCounts()).containsExactly(1, 2, 1, 1);
    }

    @Test
    void aCodOrderIsUnchanged() {
        Response response = place("COD", CART_TOTAL, UUID.randomUUID().toString());

        assertThat(response.status()).as(response.text()).isEqualTo(201);
        long id = response.json().get("id").asLong();
        assertThat(response.json().get("status").asString()).isEqualTo("PENDING_CONFIRMATION");
        assertThat(row(id)).containsEntry("payment_method", "COD")
                .containsEntry("status", "PENDING_CONFIRMATION")
                .containsEntry("payment_status", "UNPAID")
                .containsEntry("payment_deadline", null);
        assertThat(instant(id, "confirm_deadline")).isEqualTo(NOW.plus(Duration.ofMinutes(7)));
        assertThat(jdbc.queryForObject("SELECT to_status FROM order_status_history WHERE order_id = ?", String.class,
                id)).isEqualTo("PENDING_CONFIRMATION");
        JsonNode payload = JSON.readTree(jdbc.queryForObject("SELECT payload::text FROM outbox_events", String.class));
        assertThat(payload.get("paymentDeadline").isNull()).isTrue();
        assertThat(Instant.parse(payload.get("confirmDeadline").asString())).isEqualTo(NOW.plus(Duration.ofMinutes(7)));
    }
}
