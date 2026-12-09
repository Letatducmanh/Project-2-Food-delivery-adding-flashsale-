package vn.giaodoan.order.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.order.cart.CartStore;
import vn.giaodoan.order.cart.CartStoreUnavailableException;
import vn.giaodoan.order.cart.LineId;
import vn.giaodoan.order.outbox.OutboxEventRepository;
import vn.giaodoan.order.support.OrderIntegrationTest;

/**
 * Luồng đặt hàng COD qua HTTP thật (research.md D88, spec US1 kịch bản 11–21): kết quả trong bốn bảng khi thành công,
 * thứ tự kiểm quán → món → tổng tiền, không ghi gì khi lỗi, rollback khi ghi outbox lỗi, thử lại khi trùng mã đơn.
 */
class PlaceOrderFlowTest extends OrderIntegrationTest {

    private static final long CUSTOMER = 501;
    private static final long OWNER = 77;
    private static final long REST_A = 144;
    private static final long REST_B = 145;
    private static final Identity ME = asCustomer(CUSTOMER);
    private static final Instant NOW = Instant.parse("2026-12-07T03:00:00Z");
    /** 2 × 45 000 + 1 × 30 000 + phí 15 000. */
    private static final long CART_TOTAL = 135_000;

    @MockitoSpyBean
    OutboxEventRepository outboxRepository;

    @MockitoSpyBean
    CartStore cartStore;

    @BeforeEach
    void seed() {
        clock.setInstant(NOW);
        RESTAURANT.putOpenRestaurant(REST_A, "Bún Chả Hàng Mành", OWNER, 15_000)
                .putSellableDish(901, REST_A, "Bún chả", 45_000)
                .putDish(902, REST_A, "Nem rán", 30_000, "APPROVED", false, true, false)
                .putOpenRestaurant(REST_B, "Phở Thìn", 78, 10_000)
                .putSellableDish(950, REST_B, "Phở bò", 50_000);
    }

    private void addToCart(long dishId, int quantity, String note) {
        String noteJson = note == null ? "null" : JSON.writeValueAsString(note);
        Response response = postJson("/cart/items", ME,
                "{\"dishId\":" + dishId + ",\"quantity\":" + quantity + ",\"note\":" + noteJson + "}");
        assertThat(response.status()).as(response.text()).isEqualTo(200);
    }

    private void seedCart() {
        addToCart(901, 2, "ít hành");
        addToCart(902, 1, null);
    }

    private Response place(long expectedTotal, String key) {
        Map<String, Object> body = PlaceOrderRequestValidationTest.validBody();
        body.put("expectedTotal", expectedTotal);
        return postJson("/orders", ME, JSON.writeValueAsString(body), "Idempotency-Key", key);
    }

    private Response place(long expectedTotal) {
        return place(expectedTotal, UUID.randomUUID().toString());
    }

    private List<Integer> rowCounts() {
        return List.of(
                jdbc.queryForObject("SELECT count(*) FROM orders", Integer.class),
                jdbc.queryForObject("SELECT count(*) FROM order_items", Integer.class),
                jdbc.queryForObject("SELECT count(*) FROM order_status_history", Integer.class),
                jdbc.queryForObject("SELECT count(*) FROM outbox_events", Integer.class));
    }

    private void assertNothingWritten() {
        assertThat(rowCounts()).containsExactly(0, 0, 0, 0);
    }

    private String cartHash() {
        return redis("HGETALL", "cart:" + CUSTOMER);
    }

    private static void assertError(Response response, int status, String code) {
        assertThat(response.status()).as(response.text()).isEqualTo(status);
        assertThat(response.json().get("code").asString()).isEqualTo(code);
    }

    @Nested
    class Success {

        @Test
        void createsTheOrderItsLinesOneHistoryEntryOneOutboxEventAndClearsTheCart() {
            seedCart();
            RESTAURANT.putDish(902, REST_A, "Nem rán", 30_000, "APPROVED", false, true, false);

            Response response = place(CART_TOTAL);

            assertThat(response.status()).as(response.text()).isEqualTo(201);
            long id = response.json().get("id").asLong();
            assertThat(response.header("Location")).isEqualTo("/api/order-service/orders/" + id);

            Map<String, Object> order = jdbc.queryForMap("SELECT * FROM orders WHERE id = ?", id);
            assertThat(order).containsEntry("order_code", "DH2612070001")
                    .containsEntry("customer_id", CUSTOMER)
                    .containsEntry("restaurant_id", REST_A)
                    .containsEntry("restaurant_name", "Bún Chả Hàng Mành")
                    .containsEntry("merchant_id", OWNER)
                    .containsEntry("order_type", "NORMAL")
                    .containsEntry("payment_method", "COD")
                    .containsEntry("status", "PENDING_CONFIRMATION")
                    .containsEntry("payment_status", "UNPAID")
                    .containsEntry("recipient_name", "Nguyễn Văn A")
                    .containsEntry("recipient_phone", "0901234567")
                    .containsEntry("delivery_street", "12 Lý Thường Kiệt")
                    .containsEntry("delivery_ward", "Phường Hàng Bài")
                    .containsEntry("delivery_province", "Hà Nội")
                    .containsEntry("delivery_note", "Gọi trước khi tới")
                    .containsEntry("subtotal", 120_000L)
                    .containsEntry("shipping_fee", 15_000L)
                    .containsEntry("discount_amount", 0L)
                    .containsEntry("total_amount", CART_TOTAL)
                    .containsEntry("version", 0)
                    .containsEntry("address_id", null)
                    .containsEntry("payment_deadline", null)
                    .containsEntry("flash_sale_reservation_id", null);
            assertThat(jdbc.queryForObject("SELECT created_at FROM orders WHERE id = ?", Instant.class, id))
                    .isEqualTo(NOW);
            assertThat(jdbc.queryForObject("SELECT confirm_deadline FROM orders WHERE id = ?", Instant.class, id))
                    .isEqualTo(NOW.plus(Duration.ofMinutes(7)));

            List<Map<String, Object>> items = jdbc.queryForList(
                    "SELECT dish_id, dish_name, dish_image_url, unit_price, quantity, note, line_total, original_price"
                            + " FROM order_items WHERE order_id = ? ORDER BY dish_id", id);
            assertThat(items).hasSize(2);
            assertThat(items.get(0)).containsEntry("dish_id", 901L).containsEntry("dish_name", "Bún chả")
                    .containsEntry("dish_image_url", "/api/restaurant-service/dishes/901/image")
                    .containsEntry("unit_price", 45_000L).containsEntry("quantity", 2)
                    .containsEntry("note", "ít hành").containsEntry("line_total", 90_000L)
                    .containsEntry("original_price", null);
            assertThat(items.get(1)).containsEntry("dish_id", 902L).containsEntry("dish_image_url", null)
                    .containsEntry("note", null).containsEntry("line_total", 30_000L);

            List<Map<String, Object>> history = jdbc.queryForList(
                    "SELECT from_status, to_status, actor_type, actor_id, note FROM order_status_history"
                            + " WHERE order_id = ?", id);
            assertThat(history).hasSize(1);
            assertThat(history.get(0)).containsEntry("from_status", null)
                    .containsEntry("to_status", "PENDING_CONFIRMATION").containsEntry("actor_type", "CUSTOMER")
                    .containsEntry("actor_id", CUSTOMER).containsEntry("note", null);

            assertThat(rowCounts()).containsExactly(1, 2, 1, 1);
            assertThat(redis("EXISTS", "cart:" + CUSTOMER)).isEqualTo("0");
        }

        @Test
        void writesAnOrderCreatedEventWithTheFullPayload() {
            seedCart();

            long id = place(CART_TOTAL).json().get("id").asLong();

            Map<String, Object> row = jdbc.queryForMap(
                    "SELECT id::text AS id, aggregate_type, aggregate_id, event_type, topic, status, retry_count,"
                            + " sent_at, payload::text AS payload FROM outbox_events");
            assertThat(row).containsEntry("aggregate_type", "Order").containsEntry("aggregate_id", Long.toString(id))
                    .containsEntry("event_type", "OrderCreated").containsEntry("topic", "order-events")
                    .containsEntry("status", "PENDING").containsEntry("retry_count", 0)
                    .containsEntry("sent_at", null);
            JsonNode payload = JSON.readTree((String) row.get("payload"));
            assertThat(payload.get("eventId").asString()).isEqualTo(row.get("id"));
            assertThat(payload.get("eventType").asString()).isEqualTo("OrderCreated");
            assertThat(Instant.parse(payload.get("occurredAt").asString())).isEqualTo(NOW);
            assertThat(payload.get("orderId").asLong()).isEqualTo(id);
            assertThat(payload.get("orderCode").asString()).isEqualTo("DH2612070001");
            assertThat(payload.get("orderType").asString()).isEqualTo("NORMAL");
            assertThat(payload.get("customerId").asLong()).isEqualTo(CUSTOMER);
            assertThat(payload.get("restaurantId").asLong()).isEqualTo(REST_A);
            assertThat(payload.get("merchantId").asLong()).isEqualTo(OWNER);
            assertThat(payload.get("paymentMethod").asString()).isEqualTo("COD");
            assertThat(payload.get("totalAmount").asLong()).isEqualTo(CART_TOTAL);
            assertThat(payload.get("status").asString()).isEqualTo("PENDING_CONFIRMATION");
            assertThat(Instant.parse(payload.get("confirmDeadline").asString())).isEqualTo(NOW.plusSeconds(420));
            assertThat(payload.has("paymentDeadline")).isTrue();
            assertThat(payload.get("paymentDeadline").isNull()).isTrue();
            assertThat(payload.has("cancelNote")).isFalse();
        }

        @Test
        void respondsWithTheOrderDetail() {
            seedCart();

            JsonNode body = place(CART_TOTAL).json();

            assertThat(body.get("orderCode").asString()).isEqualTo("DH2612070001");
            assertThat(body.get("status").asString()).isEqualTo("PENDING_CONFIRMATION");
            assertThat(body.get("paymentStatus").asString()).isEqualTo("UNPAID");
            assertThat(body.get("restaurant").get("name").asString()).isEqualTo("Bún Chả Hàng Mành");
            assertThat(body.get("recipient").get("phone").asString()).isEqualTo("0901234567");
            assertThat(body.get("items")).hasSize(2);
            assertThat(body.get("totalAmount").asLong()).isEqualTo(CART_TOTAL);
            assertThat(body.get("confirmRemainingSeconds").asLong()).isEqualTo(420);
            assertThat(body.get("timeline")).hasSize(1);
            assertThat(body.get("timeline").get(0).has("actorId")).isFalse();
        }
    }

    @Nested
    class CheckOrder {

        @Test
        void vnpayReadsTheCartLikeCodAndCreatesAPendingPaymentOrder() {
            seedCart();
            clearInvocations(cartStore);
            Map<String, Object> body = PlaceOrderRequestValidationTest.validBody();
            body.put("paymentMethod", "VNPAY");
            body.put("expectedTotal", CART_TOTAL);

            Response response = postJson("/orders", ME, JSON.writeValueAsString(body), "Idempotency-Key",
                    UUID.randomUUID().toString());

            // FR-101: VNPAY không còn bị từ chối; đọc giỏ như COD rồi đi tiếp tới tạo đơn
            assertThat(response.status()).as(response.text()).isEqualTo(201);
            assertThat(response.json().get("status").asString()).isEqualTo("PENDING_PAYMENT");
            verify(cartStore).read(CUSTOMER);
            assertThat(rowCounts()).containsExactly(1, 2, 1, 1);
        }

        @Test
        void anEmptyCartIsCartEmptyWithoutCallingTheRestaurantService() {
            assertError(place(0), 409, "CART_EMPTY");
            assertThat(RESTAURANT.requestCount()).isZero();
            assertNothingWritten();
        }

        @Test
        void anExpiredCartIsCartEmpty() throws InterruptedException {
            seedCart();
            redis("PEXPIRE", "cart:" + CUSTOMER, "1");
            Thread.sleep(20);

            assertError(place(CART_TOTAL), 409, "CART_EMPTY");
        }

        @Test
        void aPausedRestaurantIsReportedBeforeSoldOutDishesAndTheCartIsKept() {
            seedCart();
            String before = cartHash();
            RESTAURANT.putRestaurant(REST_A, "Bún Chả Hàng Mành", OWNER, "APPROVED", "PAUSED", 15_000)
                    .putDish(902, REST_A, "Nem rán", 30_000, "APPROVED", false, false, false);

            assertError(place(CART_TOTAL), 409, "RESTAURANT_NOT_ACCEPTING_ORDERS");
            assertThat(cartHash()).isEqualTo(before);
            assertNothingWritten();
        }

        @Test
        void anUnapprovedOrMissingRestaurantIsNotAcceptingOrders() {
            seedCart();
            RESTAURANT.putRestaurant(REST_A, "Bún Chả Hàng Mành", OWNER, "PENDING", "OPEN", 15_000);
            assertError(place(CART_TOTAL), 409, "RESTAURANT_NOT_ACCEPTING_ORDERS");

            RESTAURANT.reset();
            RESTAURANT.putSellableDish(901, REST_A, "Bún chả", 45_000);
            assertError(place(CART_TOTAL), 409, "RESTAURANT_NOT_ACCEPTING_ORDERS");
            assertNothingWritten();
        }

        @Test
        void soldOutDishesAreReportedBeforeAPriceChangeAndOnlyThoseLinesAreRemoved() {
            seedCart();
            RESTAURANT.putDish(902, REST_A, "Nem rán", 30_000, "APPROVED", false, false, false)
                    .putSellableDish(901, REST_A, "Bún chả", 50_000);

            Response response = place(CART_TOTAL);

            assertError(response, 409, "DISH_UNAVAILABLE");
            JsonNode details = response.json().get("details");
            assertThat(details.get("removedLines")).hasSize(1);
            JsonNode removed = details.get("removedLines").get(0);
            assertThat(removed.get("lineId").asString()).isEqualTo(LineId.encode(902, null));
            assertThat(removed.get("dishId").asLong()).isEqualTo(902);
            assertThat(removed.get("name").asString()).isEqualTo("Nem rán");
            assertThat(removed.get("note").isNull()).isTrue();
            assertThat(details.get("cart").get("lineCount").asInt()).isEqualTo(1);
            assertThat(details.get("cart").get("total").asLong()).isEqualTo(115_000);
            assertThat(cartHash()).contains("901|ít hành").doesNotContain("902|");
            assertNothingWritten();
        }

        @Test
        void missingDeletedUnapprovedAndOtherRestaurantDishesAreAllRemoved() {
            addToCart(901, 1, null);
            addToCart(902, 1, null);
            addToCart(901, 1, "a");
            RESTAURANT.putDish(902, REST_B, "Nem rán", 30_000, "APPROVED", false, true, false);
            RESTAURANT.putDish(901, REST_A, "Bún chả", 45_000, "REMOVED", false, true, true);

            Response response = place(1);

            assertError(response, 409, "DISH_UNAVAILABLE");
            assertThat(response.json().get("details").get("removedLines")).hasSize(3);
            assertThat(response.json().get("details").get("cart").get("lineCount").asInt()).isZero();
            assertThat(redis("EXISTS", "cart:" + CUSTOMER)).isEqualTo("0");
        }

        @Test
        void aDishThatNoLongerExistsHasNoNameInTheRemovedLines() {
            addToCart(901, 1, null);
            addToCart(902, 1, "x");
            RESTAURANT.reset();
            RESTAURANT.putOpenRestaurant(REST_A, "Bún Chả Hàng Mành", OWNER, 15_000)
                    .putSellableDish(901, REST_A, "Bún chả", 45_000);

            JsonNode removed = place(1).json().get("details").get("removedLines").get(0);

            assertThat(removed.get("dishId").asLong()).isEqualTo(902);
            assertThat(removed.get("name").isNull()).isTrue();
            assertThat(removed.get("note").asString()).isEqualTo("x");
        }

        @Test
        void aPriceChangeIsPriceChangedWithTheNewCartAndPlacingAgainWithTheNewTotalSucceeds() {
            seedCart();
            String before = cartHash();
            RESTAURANT.putSellableDish(901, REST_A, "Bún chả", 50_000);
            String key = UUID.randomUUID().toString();

            Response response = place(CART_TOTAL, key);

            assertError(response, 409, "PRICE_CHANGED");
            assertThat(response.json().get("message").asString())
                    .isEqualTo("Giá món hoặc phí giao đã thay đổi, vui lòng xem lại giỏ hàng");
            long newTotal = response.json().get("details").get("cart").get("total").asLong();
            assertThat(newTotal).isEqualTo(CART_TOTAL + 2 * 5_000);
            assertThat(cartHash()).isEqualTo(before);
            assertNothingWritten();

            assertThat(place(newTotal, key).status()).isEqualTo(201);
        }

        @Test
        void aChangedShippingFeeIsAPriceChange() {
            seedCart();
            RESTAURANT.putOpenRestaurant(REST_A, "Bún Chả Hàng Mành", OWNER, 20_000);

            Response response = place(CART_TOTAL);

            assertError(response, 409, "PRICE_CHANGED");
            assertThat(response.json().get("details").get("cart").get("shippingFee").asLong()).isEqualTo(20_000);
        }

        @Test
        void anExpectedTotalOffByOneDongIsRejected() {
            seedCart();

            assertError(place(CART_TOTAL - 1), 409, "PRICE_CHANGED");
            assertError(place(CART_TOTAL + 1), 409, "PRICE_CHANGED");
            assertNothingWritten();
        }
    }

    @Nested
    class Failures {

        @Test
        void aFailingRestaurantServiceIs503AndTheCartIsKept() {
            seedCart();
            String before = cartHash();
            RESTAURANT.respondWithStatus(500);

            assertError(place(CART_TOTAL), 503, "RESTAURANT_SERVICE_UNAVAILABLE");
            assertThat(cartHash()).isEqualTo(before);
            assertNothingWritten();
        }

        @Test
        void aFailureWritingTheOutboxRollsEverythingBackAndKeepsTheCart() {
            seedCart();
            String before = cartHash();
            doThrow(new IllegalStateException("ghi outbox lỗi")).when(outboxRepository).save(any());

            assertError(place(CART_TOTAL), 500, "INTERNAL_ERROR");
            assertNothingWritten();
            assertThat(cartHash()).isEqualTo(before);
        }

        @Test
        void aFailureClearingTheCartAfterCommitStillCreatesTheOrder() {
            seedCart();
            doThrow(new CartStoreUnavailableException()).when(cartStore).clear(anyLong());

            Response response = place(CART_TOTAL);

            assertThat(response.status()).as(response.text()).isEqualTo(201);
            assertThat(rowCounts()).containsExactly(1, 2, 1, 1);
        }

        @Test
        void aDuplicateOrderCodeIsRetriedWithANewCode() {
            seedCart();
            assertThat(place(CART_TOTAL).json().get("orderCode").asString()).isEqualTo("DH2612070001");
            seedCart();
            redis("SET", "order:code-seq:261207", "0");

            Response response = place(CART_TOTAL);

            assertThat(response.status()).as(response.text()).isEqualTo(201);
            assertThat(response.json().get("orderCode").asString()).isEqualTo("DH2612070002");
            assertThat(rowCounts()).containsExactly(2, 4, 2, 2);
        }

        /** Hết {@code CODE_RETRIES} lần thử lại vẫn trùng mã: lỗi hệ thống {@code 500}, không tạo đơn, giỏ giữ nguyên. */
        @Test
        void aDuplicateOrderCodeOnEveryRetryIs500InternalErrorAndNothingIsWritten() {
            int attempts = PlaceOrderService.CODE_RETRIES + 1;
            for (int i = 1; i <= attempts; i++) {
                seedCart();
                assertThat(place(CART_TOTAL).status()).isEqualTo(201);
            }
            seedCart();
            redis("SET", "order:code-seq:261207", "0");

            Response response = place(CART_TOTAL);

            assertThat(response.status()).as(response.text()).isEqualTo(500);
            assertThat(response.json().get("code").asString()).isEqualTo("INTERNAL_ERROR");
            assertThat(response.json().get("message").asString()).isEqualTo("Đã xảy ra lỗi, vui lòng thử lại sau");
            assertThat(rowCounts()).containsExactly(attempts, 2 * attempts, attempts, attempts);
            assertThat(redis("HLEN", "cart:" + CUSTOMER)).isEqualTo("3");
        }

        @Test
        void aFailingRedisWhileRemovingUnavailableLinesIs503() {
            seedCart();
            RESTAURANT.putDish(902, REST_A, "Nem rán", 30_000, "APPROVED", false, false, false);
            doThrow(new CartStoreUnavailableException()).when(cartStore).removeLines(anyLong(), anyCollection());

            assertError(place(CART_TOTAL), 503, "CART_STORE_UNAVAILABLE");
            assertNothingWritten();
        }
    }
}
