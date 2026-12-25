package vn.giaodoan.order.flashsale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;

import tools.jackson.databind.JsonNode;

import vn.giaodoan.order.support.FakeRestaurantServer;
import vn.giaodoan.order.support.FlashSaleEventFixtures;
import vn.giaodoan.order.support.OrderIntegrationTest;

/**
 * Đơn Flash Sale tạo từ lượt giữ (tính năng 015, T007; US1-1, 2, 3, 4, 18; data-model.md mục 1; FR-104 đến FR-108, D228).
 */
class FlashSaleOrderCreateTest extends OrderIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");
    private static final Instant EXPIRES = Instant.parse("2026-12-25T10:05:00Z");
    private static final String TOPIC = FlashSaleEventFixtures.TOPIC;

    @Autowired
    private FlashSaleOrderService service;

    @BeforeEach
    void restaurant() {
        clock.setInstant(NOW);
        RESTAURANT.putOpenRestaurant(144, "Quán Cơm Tấm Ba Ghiền", 77, 15_000)
                .putSellableDish(901, 144, "Cơm tấm sườn bì chả", 50_000);
    }

    private long count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Long.class);
    }

    private static Instant instant(Object column) {
        return ((Timestamp) column).toInstant();
    }

    private Map<String, Object> onlyOrder() {
        assertThat(count("orders")).isEqualTo(1);
        return jdbc.queryForMap("SELECT * FROM orders");
    }

    @Test
    void anEventStillInTimeCreatesOneFlashSaleOrderWithEveryColumnOfTheDataModel() {
        FlashSaleEventFixtures event = FlashSaleEventFixtures.reserved();

        service.process(TOPIC, event.json());

        Map<String, Object> order = onlyOrder();
        assertThat((String) order.get("order_code")).matches("DH261225\\d{4}");
        assertThat(order).containsEntry("order_type", "FLASH_SALE")
                .containsEntry("flash_sale_reservation_id", event.reservationId())
                .containsEntry("payment_method", "VNPAY")
                .containsEntry("status", "PENDING_PAYMENT")
                .containsEntry("payment_status", "UNPAID")
                .containsEntry("confirm_deadline", null)
                .containsEntry("idempotency_key", null)
                .containsEntry("request_fingerprint", null)
                .containsEntry("customer_id", 501L)
                .containsEntry("restaurant_id", 144L)
                .containsEntry("restaurant_name", "Quán Cơm Tấm Ba Ghiền")
                .containsEntry("merchant_id", 77L)
                .containsEntry("recipient_name", FlashSaleEventFixtures.NAME_MARK)
                .containsEntry("recipient_phone", FlashSaleEventFixtures.PHONE_MARK)
                .containsEntry("delivery_street", FlashSaleEventFixtures.STREET_MARK)
                .containsEntry("delivery_ward", FlashSaleEventFixtures.WARD_MARK)
                .containsEntry("delivery_province", FlashSaleEventFixtures.PROVINCE_MARK)
                .containsEntry("delivery_note", FlashSaleEventFixtures.NOTE_MARK)
                .containsEntry("subtotal", 60_000L)
                .containsEntry("shipping_fee", 15_000L)
                .containsEntry("discount_amount", 0L)
                .containsEntry("total_amount", 75_000L)
                .containsEntry("voucher_id", null)
                .containsEntry("paid_at", null)
                .containsEntry("cancel_reason", null)
                .containsEntry("version", 0);
        assertThat(instant(order.get("payment_deadline"))).isEqualTo(EXPIRES);
        assertThat(instant(order.get("created_at"))).isEqualTo(NOW);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM processed_events WHERE event_id = ?", Long.class,
                event.eventId())).isEqualTo(1);
    }

    @Test
    void theOrderHasExactlyOneLineAtTheSalePriceKeepingTheOriginalPrice() {
        service.process(TOPIC, FlashSaleEventFixtures.reserved().json());

        List<Map<String, Object>> lines = jdbc.queryForList("SELECT * FROM order_items");
        assertThat(lines).hasSize(1);
        assertThat(lines.get(0)).containsEntry("dish_id", 901L)
                .containsEntry("dish_name", "Cơm tấm sườn bì chả")
                .containsEntry("dish_image_url", "https://example.com/com-tam.jpg")
                .containsEntry("unit_price", 30_000L)
                .containsEntry("original_price", 50_000L)
                .containsEntry("quantity", 2)
                .containsEntry("line_total", 60_000L);
    }

    @Test
    void theFirstHistoryEntryIsBySystemWithoutAnActor() {
        service.process(TOPIC, FlashSaleEventFixtures.reserved().json());

        List<Map<String, Object>> history = jdbc.queryForList("SELECT * FROM order_status_history");
        assertThat(history).hasSize(1);
        assertThat(history.get(0)).containsEntry("from_status", null)
                .containsEntry("to_status", "PENDING_PAYMENT")
                .containsEntry("actor_type", "SYSTEM")
                .containsEntry("actor_id", null);
    }

    @Test
    void theCartOfTheCustomerIsNotTouched() {
        assertThat(postJson("/cart/items", asCustomer(501), "{\"dishId\":901,\"quantity\":3,\"note\":\"ít cơm\"}")
                .status()).isBetween(200, 201);
        String before = get("/cart", asCustomer(501)).json().toString();

        service.process(TOPIC, FlashSaleEventFixtures.reserved().json());

        assertThat(count("orders")).isEqualTo(1);
        assertThat(get("/cart", asCustomer(501)).json().toString()).isEqualTo(before).contains("ít cơm");
    }

    @Test
    void exactlyOneOrderCreatedIsWrittenWithTheReservationIdAndThePaymentDeadline() {
        FlashSaleEventFixtures event = FlashSaleEventFixtures.reserved();

        service.process(TOPIC, event.json());

        assertThat(count("outbox_events")).isEqualTo(1);
        JsonNode payload = JSON.readTree(jdbc.queryForObject(
                "SELECT payload::text FROM outbox_events WHERE event_type = 'OrderCreated'", String.class));
        assertThat(payload.get("reservationId").asString()).isEqualTo(event.reservationId().toString());
        assertThat(payload.get("orderType").asString()).isEqualTo("FLASH_SALE");
        assertThat(payload.get("paymentDeadline").asString()).isEqualTo(EXPIRES.toString());
        assertThat(payload.get("totalAmount").asLong()).isEqualTo(75_000);
    }

    static Stream<Arguments> changesAfterTheReservation() {
        return Stream.of(
                Arguments.of("quán tạm nghỉ", (Runnable) () -> RESTAURANT.putRestaurant(144,
                        "Quán Cơm Tấm Ba Ghiền", 77, "APPROVED", "PAUSED", 15_000)),
                Arguments.of("món hết hàng", dish("APPROVED", false, false)),
                Arguments.of("món bị gỡ", dish("REMOVED", false, true)),
                Arguments.of("món xóa mềm", dish("APPROVED", true, true)));
    }

    private static Runnable dish(String approval, boolean deleted, boolean available) {
        return () -> RESTAURANT.putDish(901, 144, "Cơm tấm sườn bì chả", 50_000, approval, deleted, available, true);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("changesAfterTheReservation")
    void theOrderIsStillCreatedWhenTheRestaurantOrTheDishChangedAfterTheReservation(String name, Runnable change) {
        change.run();

        service.process(TOPIC, FlashSaleEventFixtures.reserved().json());

        assertThat(onlyOrder()).containsEntry("total_amount", 75_000L);
        assertThat(count("order_items")).isEqualTo(1);
    }

    @Test
    void theShippingFeeIsTheOneAtTheTimeTheOrderIsCreated() {
        RESTAURANT.putOpenRestaurant(144, "Quán Cơm Tấm Ba Ghiền", 77, 22_000);

        service.process(TOPIC, FlashSaleEventFixtures.reserved().json());

        assertThat(onlyOrder()).containsEntry("shipping_fee", 22_000L).containsEntry("total_amount", 82_000L);
    }

    @Test
    void namesPricesAndTheImageComeFromTheEventNotFromTheRestaurantService() {
        RESTAURANT.putOpenRestaurant(144, "Tên quán MỚI", 999, 15_000)
                .putDish(901, 144, "Tên món MỚI", 90_000, "APPROVED", false, true, false);

        service.process(TOPIC, FlashSaleEventFixtures.reserved().json());

        assertThat(onlyOrder()).containsEntry("restaurant_name", "Quán Cơm Tấm Ba Ghiền")
                .containsEntry("merchant_id", 77L).containsEntry("total_amount", 75_000L);
        assertThat(jdbc.queryForMap("SELECT * FROM order_items"))
                .containsEntry("dish_name", "Cơm tấm sườn bì chả")
                .containsEntry("dish_image_url", "https://example.com/com-tam.jpg")
                .containsEntry("unit_price", 30_000L)
                .containsEntry("original_price", 50_000L);
    }

    @Test
    void aRestaurantMissingFromTheLookupIsAnOtherFailureAndNothingIsWritten() {
        RESTAURANT.reset();
        FlashSaleEventFixtures event = FlashSaleEventFixtures.reserved();

        assertThatThrownBy(() -> service.process(TOPIC, event.json()))
                .isExactlyInstanceOf(IllegalStateException.class)
                .hasMessageContaining("144");
        assertThat(count("orders")).isZero();
        assertThat(count("outbox_events")).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM processed_events WHERE event_id = ?", Long.class,
                event.eventId())).isZero();
    }
}
