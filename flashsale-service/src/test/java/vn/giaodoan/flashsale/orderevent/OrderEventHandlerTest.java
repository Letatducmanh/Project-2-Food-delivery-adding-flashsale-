package vn.giaodoan.flashsale.orderevent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

import ch.qos.logback.classic.Level;
import vn.giaodoan.event.consumer.IdempotentEventProcessor;
import vn.giaodoan.event.consumer.InvalidEventException;
import vn.giaodoan.flashsale.redis.FlashSaleKeys;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;
import vn.giaodoan.flashsale.support.LogCapture;
import vn.giaodoan.flashsale.support.OrderEventFixtures;

/**
 * Chuyển trạng thái lượt giữ theo {@code order-events} (tính năng 015, T034; US1-11, US1-12; FR-120 đến FR-123; research.md
 * D233). Gọi thẳng {@link IdempotentEventProcessor} cùng {@link OrderEventHandler}, không qua Kafka.
 */
class OrderEventHandlerTest extends FlashSaleIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");
    private static final long ORDER = 412;

    @Autowired
    private IdempotentEventProcessor processor;
    @Autowired
    private OrderEventHandler handler;

    private long itemId;

    @BeforeEach
    void oneSoldItem() {
        clock.setInstant(NOW);
        ActiveSession session = activeSession();
        itemId = loadedItem(session, 901, 10, 2, null);
        // Lượt giữ của test chiếm 2 suất, như đường mua để lại
        jdbc.update("UPDATE flash_sale_items SET sold_quantity = 2 WHERE id = ?", itemId);
        redis.opsForValue().set(FlashSaleKeys.stock(itemId), "8");
        redis.opsForSet().add(FlashSaleKeys.buyers(itemId), "501");
    }

    private record Row(String status, Long orderId, Instant orderedAt, Instant completedAt, String releaseReason,
            int version) {
    }

    /** Lượt giữ ở một trạng thái bất kỳ; {@code orderedAt} của lượt đã có đơn là một phút trước. */
    private UUID reservation(String status, Long orderId) {
        UUID id = UUID.randomUUID();
        Instant before = NOW.minusSeconds(60);
        boolean released = "RELEASED".equals(status);
        jdbc.update("""
                INSERT INTO flash_sale_reservations (id, item_id, customer_id, unit_price, quantity, status, order_id,
                    release_reason, expires_at, created_at, ordered_at, completed_at, released_at)
                VALUES (?, ?, 501, 30000, 2, ?, ?, ?, ?, ?, ?, ?, ?)""", id, itemId, status, orderId,
                released ? "PAYMENT_TIMEOUT" : null, utc(NOW.plusSeconds(240)), utc(before),
                orderId == null ? null : utc(before), "COMPLETED".equals(status) ? utc(before) : null,
                released ? utc(before) : null);
        return id;
    }

    private Row row(UUID id) {
        return jdbc.queryForObject("""
                SELECT status, order_id, ordered_at, completed_at, release_reason, version
                FROM flash_sale_reservations WHERE id = ?""",
                (rs, i) -> new Row(rs.getString("status"), rs.getObject("order_id", Long.class),
                        instant(rs.getObject("ordered_at", OffsetDateTime.class)),
                        instant(rs.getObject("completed_at", OffsetDateTime.class)), rs.getString("release_reason"),
                        rs.getInt("version")),
                id);
    }

    private void handle(OrderEventFixtures event) {
        processor.process(OrderEventFixtures.TOPIC, event.json(), handler);
    }

    private boolean marked(OrderEventFixtures event) {
        return jdbc.queryForObject("SELECT count(*) FROM processed_events WHERE event_id = ?", Long.class,
                event.eventId()) == 1;
    }

    /** Xử lý một sự kiện, khẳng định không đổi suất và Redis, trả các dòng {@code WARN} của bên xử lý. */
    private List<String> handleWithoutTouchingStock(OrderEventFixtures event) {
        SaleState before = saleState(itemId);
        try (LogCapture logs = new LogCapture()) {
            handle(event);
            assertThat(saleState(itemId)).as("sold_quantity và Redis không đổi").isEqualTo(before);
            assertThat(marked(event)).as("đã ghi dấu").isTrue();
            return logs.text().lines()
                    .filter(line -> line.startsWith(Level.WARN + " vn.giaodoan.flashsale.orderevent.")).toList();
        }
    }

    // ---------------------------------------------------------------- bảng cập nhật của D233

    @Test
    void orderCreatedMovesAReservedReservationToOrdered() {
        UUID id = reservation("RESERVED", null);

        assertThat(handleWithoutTouchingStock(OrderEventFixtures.flashSale("OrderCreated", ORDER, id))).isEmpty();

        assertThat(row(id)).isEqualTo(new Row("ORDERED", ORDER, NOW, null, null, 1));
    }

    @Test
    void orderCompletedMovesAnOrderedReservationToCompletedAndKeepsTheOrderedTime() {
        UUID id = reservation("ORDERED", ORDER);

        assertThat(handleWithoutTouchingStock(OrderEventFixtures.flashSale("OrderCompleted", ORDER, id))).isEmpty();

        assertThat(row(id)).isEqualTo(new Row("COMPLETED", ORDER, NOW.minusSeconds(60), NOW, null, 1));
    }

    @Test
    void orderCompletedOnAStillReservedReservationFillsTheOrderAndBothTimes() {
        UUID id = reservation("RESERVED", null);

        assertThat(handleWithoutTouchingStock(OrderEventFixtures.flashSale("OrderCompleted", ORDER, id))).isEmpty();

        assertThat(row(id)).isEqualTo(new Row("COMPLETED", ORDER, NOW, NOW, null, 1));
    }

    // ---------------------------------------------------------------- bảng ghi nhật ký của D233

    @ParameterizedTest
    @ValueSource(strings = {"ORDERED", "COMPLETED"})
    void orderCreatedReceivedAgainChangesNothingAndDoesNotWarn(String status) {
        UUID id = reservation(status, ORDER);
        Row before = row(id);

        assertThat(handleWithoutTouchingStock(OrderEventFixtures.flashSale("OrderCreated", ORDER, id))).isEmpty();

        assertThat(row(id)).isEqualTo(before);
    }

    @ParameterizedTest
    @ValueSource(strings = {"OrderCreated", "OrderCompleted"})
    void aReleasedReservationNeverComesBackAndIsWarned(String eventType) {
        UUID id = reservation("RELEASED", ORDER);
        Row before = row(id);

        List<String> warnings = handleWithoutTouchingStock(OrderEventFixtures.flashSale(eventType, ORDER, id));

        assertThat(warnings).singleElement().asString().contains(id.toString()).contains("RELEASED")
                .contains(Long.toString(ORDER));
        assertThat(row(id)).isEqualTo(before);
    }

    @ParameterizedTest
    @ValueSource(strings = {"OrderCreated", "OrderCompleted"})
    void anotherOrderIdNeverOverwritesAndIsWarned(String eventType) {
        UUID id = reservation("ORDERED", ORDER);
        Row before = row(id);

        List<String> warnings = handleWithoutTouchingStock(OrderEventFixtures.flashSale(eventType, ORDER + 1, id));

        assertThat(warnings).singleElement().asString().contains(id.toString()).contains(Long.toString(ORDER + 1));
        assertThat(row(id)).isEqualTo(before);
    }

    @ParameterizedTest
    @ValueSource(strings = {"OrderCreated", "OrderCompleted"})
    void anUnknownReservationIsWarnedAndIsNotAnError(String eventType) {
        UUID unknown = UUID.randomUUID();

        List<String> warnings = handleWithoutTouchingStock(OrderEventFixtures.flashSale(eventType, ORDER, unknown));

        assertThat(warnings).singleElement().asString().contains(unknown.toString());
    }

    @Test
    void theSameEventTwiceChangesTheReservationOnce() {
        UUID id = reservation("RESERVED", null);
        OrderEventFixtures event = OrderEventFixtures.flashSale("OrderCreated", ORDER, id);
        handle(event);
        clock.setInstant(NOW.plusSeconds(30));

        handle(event);

        assertThat(row(id)).isEqualTo(new Row("ORDERED", ORDER, NOW, null, null, 1));
    }

    // ---------------------------------------------------------------- hành vi tạm của P1

    /** P1 chưa hoàn kho: {@code OrderCancelled} chỉ ghi dấu và một dòng nhật ký. T051 thay ca này. */
    @ParameterizedTest
    @ValueSource(strings = {"RESERVED", "ORDERED"})
    void atP1OrderCancelledOnlyMarksTheEvent(String status) {
        UUID id = reservation(status, "ORDERED".equals(status) ? ORDER : null);
        Row before = row(id);
        OrderEventFixtures event = OrderEventFixtures.flashSale("OrderCancelled", ORDER, id);
        SaleState stock = saleState(itemId);

        try (LogCapture logs = new LogCapture()) {
            handle(event);

            assertThat(logs.text().lines().filter(line -> line.contains(" vn.giaodoan.flashsale.orderevent.")))
                    .singleElement().asString().startsWith(Level.INFO.toString()).contains(id.toString());
        }
        assertThat(marked(event)).isTrue();
        assertThat(row(id)).isEqualTo(before);
        assertThat(saleState(itemId)).isEqualTo(stock);
    }

    // ---------------------------------------------------------------- thông điệp hỏng

    @ParameterizedTest
    @ValueSource(strings = {"OrderCreated", "OrderCompleted", "OrderCancelled"})
    void aFlashSaleEventWithoutOrWithABadRequiredFieldIsInvalidAndLeavesNoMark(String eventType) {
        UUID id = reservation("RESERVED", null);
        Row before = row(id);
        OrderEventFixtures good = OrderEventFixtures.flashSale(eventType, ORDER, id);
        List<OrderEventFixtures> broken = new java.util.ArrayList<>(List.of(
                good.without("reservationId"),
                good.with("reservationId", "khong-phai-uuid"),
                good.with("reservationId", "1-1-1-1-1"),
                good.with("reservationId", 7),
                good.without("orderId"),
                good.with("orderId", 0),
                good.with("orderId", -3),
                good.with("orderId", "412"),
                good.with("orderId", 1.5),
                good.without("orderType"),
                good.with("orderType", "FLASH"),
                good.with("orderType", 1)));
        if ("OrderCancelled".equals(eventType)) {
            broken.add(good.without("cancelReason"));
            broken.add(good.with("cancelReason", "KHAC"));
        }

        for (OrderEventFixtures event : broken) {
            assertThatThrownBy(() -> handle(event)).as(event.json()).isInstanceOf(InvalidEventException.class);
            assertThat(marked(good)).as("không ghi dấu").isFalse();
        }
        assertThat(row(id)).isEqualTo(before);
    }

    @Test
    void everyOrderEventNeedsAKnownOrderTypeWhateverItsType() {
        OrderEventFixtures confirmed = OrderEventFixtures.normal("OrderConfirmed", ORDER);

        assertThatThrownBy(() -> handle(confirmed.without("orderType"))).isInstanceOf(InvalidEventException.class);
        assertThatThrownBy(() -> handle(confirmed.with("orderType", "KHAC")))
                .isInstanceOf(InvalidEventException.class);
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(OffsetDateTime value) {
        return value == null ? null : value.toInstant().truncatedTo(ChronoUnit.MILLIS);
    }
}
