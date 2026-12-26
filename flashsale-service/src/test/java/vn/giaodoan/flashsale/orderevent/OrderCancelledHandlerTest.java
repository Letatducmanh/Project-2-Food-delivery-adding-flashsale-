package vn.giaodoan.flashsale.orderevent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

import ch.qos.logback.classic.Level;
import vn.giaodoan.event.consumer.IdempotentEventProcessor;
import vn.giaodoan.event.consumer.InvalidEventException;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;
import vn.giaodoan.flashsale.support.LogCapture;
import vn.giaodoan.flashsale.support.OrderEventFixtures;

/**
 * {@code OrderCancelled} hoàn kho (tính năng 015, T050; US2-2, US2-3, US2-9; FR-201, FR-207, FR-124). Lượt giữ được tạo
 * bằng đường mua thật; sự kiện đi thẳng qua {@link IdempotentEventProcessor} và {@link OrderEventHandler}, không qua Kafka.
 */
class OrderCancelledHandlerTest extends FlashSaleIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-26T10:00:00Z");
    private static final long ORDER = 412;

    @Autowired
    private IdempotentEventProcessor processor;
    @Autowired
    private OrderEventHandler handler;

    private long itemId;

    @BeforeEach
    void anItemOnSale() throws Exception {
        clock.setInstant(NOW);
        itemId = loadedItem(activeSession(), 901, 10, 2, null);
        // Lượt giữ của khách khác, để sold_quantity không chạm ràng buộc khi hoàn sai
        buy(502);
    }

    /** Khách mua 2 suất bằng đường mua của 014. */
    private UUID buy(long customer) throws Exception {
        String order = body("itemId", itemId, "quantity", 2, "recipientName", "A", "recipientPhone", "0901234567",
                "deliveryStreet", "1", "deliveryWard", "B", "deliveryProvince", "C");
        var response = mvc.perform(asCustomer(customer, json(post("/reservations"), order))).andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(201);
        return UUID.fromString(
                JSON.readTree(response.getContentAsString(StandardCharsets.UTF_8)).get("reservationId").asString());
    }

    private void handle(OrderEventFixtures event) {
        processor.process(OrderEventFixtures.TOPIC, event.json(), handler);
    }

    private static OrderEventFixtures cancelled(long orderId, UUID reservationId) {
        return OrderEventFixtures.flashSale("OrderCancelled", orderId, reservationId);
    }

    private String status(UUID id) {
        return jdbc.queryForObject("SELECT status FROM flash_sale_reservations WHERE id = ?", String.class, id);
    }

    private String releaseReason(UUID id) {
        return jdbc.queryForObject("SELECT release_reason FROM flash_sale_reservations WHERE id = ?", String.class,
                id);
    }

    private Long boundOrder(UUID id) {
        return jdbc.queryForObject("SELECT order_id FROM flash_sale_reservations WHERE id = ?", Long.class, id);
    }

    private List<String> warnings(OrderEventFixtures event) {
        try (LogCapture logs = new LogCapture()) {
            handle(event);
            return logs.text().lines().filter(line -> line.startsWith(Level.WARN + " vn.giaodoan.flashsale.")).toList();
        }
    }

    @ParameterizedTest
    @CsvSource({"PAYMENT_TIMEOUT, PAYMENT_TIMEOUT", "CUSTOMER_CANCELLED, ORDER_CANCELLED",
            "RESTAURANT_REJECTED, ORDER_CANCELLED", "PAYMENT_FAILED, ORDER_CANCELLED",
            "CONFIRMATION_TIMEOUT, ORDER_CANCELLED"})
    void everyCancelReasonGivesTheStockBack(String cancelReason, String releaseReason) throws Exception {
        UUID id = buy(501);
        handle(OrderEventFixtures.flashSale("OrderCreated", ORDER, id));

        assertThat(warnings(cancelled(ORDER, id).with("cancelReason", cancelReason))).isEmpty();

        assertThat(status(id)).isEqualTo("RELEASED");
        assertThat(releaseReason(id)).isEqualTo(releaseReason);
        assertThat(boundOrder(id)).isEqualTo(ORDER);
        assertThat(fixtures.soldQuantity(itemId)).isEqualTo(2);
    }

    @Test
    void tenDeliveriesWithTwoEventIdsGiveTheStockBackOnce() throws Exception {
        UUID id = buy(501);
        SaleState beforeCancel = saleState(itemId);
        OrderEventFixtures first = cancelled(ORDER, id);
        OrderEventFixtures other = cancelled(ORDER, id);

        for (int delivery = 0; delivery < 5; delivery++) {
            assertThat(warnings(first)).isEmpty();
            assertThat(warnings(other)).isEmpty();
        }

        assertThat(status(id)).isEqualTo("RELEASED");
        assertThat(fixtures.soldQuantity(itemId)).isEqualTo(beforeCancel.soldQuantity() - 2);
        assertThat(Integer.parseInt(saleState(itemId).stock())).isEqualTo(
                Integer.parseInt(beforeCancel.stock()) + 2);
        assertThat(saleState(itemId).buyers()).containsExactly("502");
    }

    @ParameterizedTest
    @ValueSource(strings = {"OrderCreated", "OrderCompleted"})
    void aLateOrderEventAfterTheReleaseChangesNothingAndWarns(String type) throws Exception {
        UUID id = buy(501);
        handle(cancelled(ORDER, id));
        SaleState released = saleState(itemId);
        assertThat(status(id)).isEqualTo("RELEASED");

        assertThat(warnings(OrderEventFixtures.flashSale(type, ORDER, id))).singleElement().asString()
                .contains(id.toString(), "RELEASED", type);

        assertThat(status(id)).isEqualTo("RELEASED");
        assertThat(saleState(itemId)).isEqualTo(released);
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "UNKNOWN_REASON", "payment_timeout"})
    void aMissingOrUnknownCancelReasonIsABrokenMessage(String reason) throws Exception {
        UUID id = buy(501);
        SaleState before = saleState(itemId);
        OrderEventFixtures event = "missing".equals(reason) ? cancelled(ORDER, id).without("cancelReason")
                : cancelled(ORDER, id).with("cancelReason", reason);

        assertThatThrownBy(() -> handle(event)).isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("cancelReason");

        assertThat(status(id)).isEqualTo("RESERVED");
        assertThat(saleState(itemId)).isEqualTo(before);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM processed_events WHERE event_id = ?", Long.class,
                event.eventId())).isZero();
    }

    @Test
    void theCancellationOfAnotherOrderChangesNothingAndWarns() throws Exception {
        UUID id = buy(501);
        handle(OrderEventFixtures.flashSale("OrderCreated", ORDER, id));
        SaleState before = saleState(itemId);

        assertThat(warnings(cancelled(999, id))).singleElement().asString().contains(id.toString(), "412", "999");

        assertThat(status(id)).isEqualTo("ORDERED");
        assertThat(boundOrder(id)).isEqualTo(ORDER);
        assertThat(saleState(itemId)).isEqualTo(before);
    }

    @Test
    void theCancellationOfANormalOrderTouchesNothing() throws Exception {
        UUID id = buy(501);
        SaleState before = saleState(itemId);

        assertThat(warnings(OrderEventFixtures.normal("OrderCancelled", ORDER))).isEmpty();

        assertThat(status(id)).isEqualTo("RESERVED");
        assertThat(saleState(itemId)).isEqualTo(before);
    }

    @Test
    void anOldCancellationAfterTheCustomerBoughtAgainLeavesTheNewReservationAlone() throws Exception {
        UUID first = buy(501);
        OrderEventFixtures oldCancellation = cancelled(ORDER, first);
        handle(oldCancellation);
        UUID second = buy(501);
        SaleState afterSecondPurchase = saleState(itemId);

        handle(oldCancellation);
        handle(cancelled(ORDER, first));

        assertThat(second).isNotEqualTo(first);
        assertThat(status(second)).isEqualTo("RESERVED");
        assertThat(saleState(itemId)).isEqualTo(afterSecondPurchase);
        assertThat(afterSecondPurchase.buyers()).containsExactlyInAnyOrder("501", "502");
    }
}
