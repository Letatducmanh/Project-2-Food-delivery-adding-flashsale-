package vn.giaodoan.payment.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import vn.giaodoan.event.consumer.IdempotentEventProcessor;
import vn.giaodoan.event.consumer.InvalidEventException;
import vn.giaodoan.payment.event.OrderEventHandler;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.OrderEvents.Builder;
import vn.giaodoan.payment.support.PaymentIntegrationTest;

/**
 * Quy tắc ghi {@code payments} của đơn COD (US2 kịch bản 1–7, 10–13; FR-033–FR-039; SC-004, SC-010; research.md D139),
 * gọi {@link IdempotentEventProcessor} với {@link OrderEventHandler} thật, không qua Kafka. Bản ghi ban đầu (khi cần) chèn
 * thẳng bằng JDBC để mỗi ô của bảng quy tắc có điểm xuất phát xác định.
 */
@ExtendWith(OutputCaptureExtension.class)
class CodPaymentRulesTest extends PaymentIntegrationTest {

    private static final String TOPIC = "order-events";
    private static final Instant SEEDED_AT = Instant.parse("2026-12-01T00:00:00Z");
    private static final Instant OLD_PAID_AT = Instant.parse("2026-12-05T10:00:00Z");
    private static final Instant COMPLETED_AT = Instant.parse("2026-12-09T04:20:00Z");
    private static final Instant OCCURRED_PLUS_TEN_MINUTES = OrderEvents.OCCURRED_AT.plusSeconds(600);

    @Autowired
    IdempotentEventProcessor processor;

    @Autowired
    OrderEventHandler handler;

    private void process(Builder event) {
        processor.process(TOPIC, event.json(), handler);
    }

    /** Chèn bản ghi COD ở {@code status} với {@code created_at = updated_at = SEEDED_AT}, {@code version = 0}. */
    private void seed(long orderId, String status) {
        jdbc.update("""
                INSERT INTO payments (order_id, order_code, customer_id, method, amount, status, paid_at, created_at,
                    updated_at, version)
                VALUES (?, ?, ?, 'COD', ?, ?, ?, ?, ?, 0)""", orderId, OrderEvents.orderCode(orderId),
                OrderEvents.CUSTOMER_ID, OrderEvents.TOTAL_AMOUNT, status,
                "PAID".equals(status) ? OffsetDateTime.parse(OLD_PAID_AT.toString()) : null,
                OffsetDateTime.parse(SEEDED_AT.toString()), OffsetDateTime.parse(SEEDED_AT.toString()));
    }

    private List<Map<String, Object>> rows(long orderId) {
        return jdbc.queryForList("SELECT * FROM payments WHERE order_id = ?", orderId);
    }

    private Map<String, Object> row(long orderId) {
        List<Map<String, Object>> rows = rows(orderId);
        assertThat(rows).as("số bản ghi của đơn " + orderId).hasSize(1);
        return rows.get(0);
    }

    private static Instant instant(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof java.sql.Timestamp timestamp) {
            return timestamp.toInstant();
        }
        return ((OffsetDateTime) value).toInstant();
    }

    private boolean processed(UUID eventId) {
        return jdbc.queryForObject("SELECT count(*) FROM processed_events WHERE event_id = ?", Integer.class,
                eventId) == 1;
    }

    private int paymentCount() {
        return jdbc.queryForObject("SELECT count(*) FROM payments", Integer.class);
    }

    // ---- Mọi ô của bảng quy tắc D139 (4 trạng thái × 5 loại sự kiện) ----

    @ParameterizedTest(name = "{1} khi {0} → {2}")
    @CsvSource({
        "NONE,      OrderCreated,    PENDING",
        "NONE,      OrderCompleted,  PAID",
        "NONE,      OrderCancelled,  CANCELLED",
        "NONE,      OrderConfirmed,  NONE",
        "NONE,      OrderDelivering, NONE",
        "PENDING,   OrderCreated,    PENDING",
        "PENDING,   OrderCompleted,  PAID",
        "PENDING,   OrderCancelled,  CANCELLED",
        "PENDING,   OrderConfirmed,  PENDING",
        "PENDING,   OrderDelivering, PENDING",
        "PAID,      OrderCreated,    PAID",
        "PAID,      OrderCompleted,  PAID",
        "PAID,      OrderCancelled,  PAID",
        "PAID,      OrderConfirmed,  PAID",
        "PAID,      OrderDelivering, PAID",
        "CANCELLED, OrderCreated,    CANCELLED",
        "CANCELLED, OrderCompleted,  CANCELLED",
        "CANCELLED, OrderCancelled,  CANCELLED",
        "CANCELLED, OrderConfirmed,  CANCELLED",
        "CANCELLED, OrderDelivering, CANCELLED"})
    void everyCellOfTheRuleTable(String from, String eventType, String to) {
        long orderId = OrderEvents.newOrderId();
        if (!"NONE".equals(from)) {
            seed(orderId, from);
        }
        Builder event = OrderEvents.event(eventType, orderId).occurredAt(COMPLETED_AT);

        process(event);

        assertThat(processed(event.eventId())).isTrue();
        if ("NONE".equals(to)) {
            assertThat(rows(orderId)).isEmpty();
            return;
        }
        Map<String, Object> row = row(orderId);
        assertThat(row.get("status")).isEqualTo(to);
        boolean created = "NONE".equals(from);
        boolean changed = !created && !from.equals(to);
        // version: bản ghi mới bắt đầu ở 0; đổi trạng thái tăng đúng 1; không đổi thì giữ
        assertThat(((Number) row.get("version")).intValue()).isEqualTo(changed ? 1 : 0);
        Instant updatedAt = instant(row.get("updated_at"));
        if (changed || created) {
            assertThat(updatedAt).isAfter(SEEDED_AT);
        } else {
            assertThat(updatedAt).isEqualTo(SEEDED_AT);
        }
        Instant paidAt = instant(row.get("paid_at"));
        if (!"PAID".equals(to)) {
            assertThat(paidAt).isNull();
        } else if ("PAID".equals(from)) {
            assertThat(paidAt).as("PAID giữ paid_at cũ").isEqualTo(OLD_PAID_AT);
        } else {
            assertThat(paidAt).as("paid_at = occurredAt của OrderCompleted").isEqualTo(COMPLETED_AT);
        }
        assertThat(row.get("refunded_at")).isNull();
    }

    // ---- Từng dòng của bảng quy tắc ----

    @Test
    void orderCreatedOfACodOrderCreatesOnePendingPaymentWithTheOrderFields() {
        long orderId = OrderEvents.newOrderId();

        process(OrderEvents.event("OrderCreated", orderId));

        Map<String, Object> row = row(orderId);
        assertThat(row.get("order_code")).isEqualTo(OrderEvents.orderCode(orderId));
        assertThat(((Number) row.get("customer_id")).longValue()).isEqualTo(OrderEvents.CUSTOMER_ID);
        assertThat(row.get("method")).isEqualTo("COD");
        assertThat(((Number) row.get("amount")).longValue()).isEqualTo(105_000);
        assertThat(row.get("status")).isEqualTo("PENDING");
        assertThat(row.get("paid_at")).isNull();
        assertThat(row.get("refunded_at")).isNull();
        assertThat(((Number) row.get("version")).intValue()).isZero();
    }

    @Test
    void orderCompletedTurnsAPendingPaymentPaidWithPaidAtFromOccurredAt() {
        long orderId = OrderEvents.newOrderId();
        process(OrderEvents.event("OrderCreated", orderId));

        process(OrderEvents.event("OrderCompleted", orderId).occurredAt(COMPLETED_AT));

        Map<String, Object> row = row(orderId);
        assertThat(row.get("status")).isEqualTo("PAID");
        assertThat(instant(row.get("paid_at"))).isEqualTo(COMPLETED_AT);
        assertThat(((Number) row.get("version")).intValue()).isEqualTo(1);
    }

    @Test
    void orderCompletedWithoutARecordCreatesItPaidWithPaidAtFromOccurredAt() {
        long orderId = OrderEvents.newOrderId();

        process(OrderEvents.event("OrderCompleted", orderId).occurredAt(COMPLETED_AT));

        Map<String, Object> row = row(orderId);
        assertThat(row.get("status")).isEqualTo("PAID");
        assertThat(instant(row.get("paid_at"))).isEqualTo(COMPLETED_AT);
        assertThat(((Number) row.get("amount")).longValue()).isEqualTo(OrderEvents.TOTAL_AMOUNT);
    }

    @Test
    void orderCancelledTurnsAPendingPaymentCancelled() {
        long orderId = OrderEvents.newOrderId();
        process(OrderEvents.event("OrderCreated", orderId));

        process(OrderEvents.event("OrderCancelled", orderId));

        Map<String, Object> row = row(orderId);
        assertThat(row.get("status")).isEqualTo("CANCELLED");
        assertThat(row.get("paid_at")).isNull();
        assertThat(((Number) row.get("version")).intValue()).isEqualTo(1);
    }

    @Test
    void orderCancelledWithoutARecordCreatesItCancelled() {
        long orderId = OrderEvents.newOrderId();

        process(OrderEvents.event("OrderCancelled", orderId));

        assertThat(row(orderId).get("status")).isEqualTo("CANCELLED");
    }

    @ParameterizedTest(name = "{0} trước rồi OrderCreated, so với thứ tự thường")
    @CsvSource({"OrderCompleted, PAID", "OrderCancelled, CANCELLED"})
    void bothArrivalOrdersEndInTheSameStateWithOneRecord(String finalEvent, String expected) {
        long normal = OrderEvents.newOrderId();
        process(OrderEvents.event("OrderCreated", normal));
        process(OrderEvents.event(finalEvent, normal).occurredAt(COMPLETED_AT));

        long reversed = OrderEvents.newOrderId();
        process(OrderEvents.event(finalEvent, reversed).occurredAt(COMPLETED_AT));
        process(OrderEvents.event("OrderCreated", reversed));

        Map<String, Object> a = row(normal);
        Map<String, Object> b = row(reversed);
        assertThat(a.get("status")).isEqualTo(expected);
        assertThat(b.get("status")).isEqualTo(expected);
        assertThat(instant(b.get("paid_at"))).isEqualTo(instant(a.get("paid_at")));
        assertThat(((Number) b.get("amount")).longValue()).isEqualTo(((Number) a.get("amount")).longValue());
    }

    @Test
    void orderCancelledOnAPaidPaymentKeepsPaidAndTheOldPaidAtAndWarns(CapturedOutput output) {
        long orderId = OrderEvents.newOrderId();
        seed(orderId, "PAID");

        process(OrderEvents.event("OrderCancelled", orderId));

        Map<String, Object> row = row(orderId);
        assertThat(row.get("status")).isEqualTo("PAID");
        assertThat(instant(row.get("paid_at"))).isEqualTo(OLD_PAID_AT);
        assertThat(((Number) row.get("version")).intValue()).isZero();
        assertThat(output.getAll().lines()
                .filter(l -> l.contains("WARN") && l.contains(Long.toString(orderId)) && l.contains("OrderCancelled")))
                .hasSize(1);
    }

    @Test
    void orderCompletedOnACancelledPaymentKeepsCancelledAndWarns(CapturedOutput output) {
        long orderId = OrderEvents.newOrderId();
        seed(orderId, "CANCELLED");

        process(OrderEvents.event("OrderCompleted", orderId).occurredAt(COMPLETED_AT));

        Map<String, Object> row = row(orderId);
        assertThat(row.get("status")).isEqualTo("CANCELLED");
        assertThat(row.get("paid_at")).isNull();
        assertThat(((Number) row.get("version")).intValue()).isZero();
        assertThat(output.getAll().lines()
                .filter(l -> l.contains("WARN") && l.contains(Long.toString(orderId)) && l.contains("OrderCompleted")))
                .hasSize(1);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"OrderConfirmed", "OrderDelivering", "OrderRefunded"})
    void confirmedDeliveringAndUnknownTypesChangeNothingButAreMarkedProcessed(String eventType) {
        long withRecord = OrderEvents.newOrderId();
        seed(withRecord, "PENDING");
        long withoutRecord = OrderEvents.newOrderId();
        Builder first = OrderEvents.event(eventType, withRecord);
        Builder second = OrderEvents.event(eventType, withoutRecord);

        process(first);
        process(second);

        assertThat(row(withRecord).get("status")).isEqualTo("PENDING");
        assertThat(((Number) row(withRecord).get("version")).intValue()).isZero();
        assertThat(rows(withoutRecord)).isEmpty();
        assertThat(processed(first.eventId())).isTrue();
        assertThat(processed(second.eventId())).isTrue();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"OrderCreated", "OrderCompleted", "OrderCancelled"})
    void eventsOfAVnpayOrderAreNoLongerSkippedAndAreMarkedProcessedWithoutWarn(String eventType,
            CapturedOutput output) {
        long orderId = OrderEvents.newOrderId();
        Builder event = OrderEvents.event(eventType, orderId).vnpay()
                .set("paymentDeadline", OCCURRED_PLUS_TEN_MINUTES.toString());

        process(event);

        // FR-150, FR-151, FR-153 (research.md D152): đơn VNPAY đi theo quy tắc riêng, không còn bị bỏ qua
        switch (eventType) {
            case "OrderCreated" -> {
                Map<String, Object> row = row(orderId);
                assertThat(row.get("method")).isEqualTo("VNPAY");
                assertThat(row.get("status")).isEqualTo("PENDING");
                assertThat(instant(row.get("payment_deadline"))).isEqualTo(OCCURRED_PLUS_TEN_MINUTES);
            }
            case "OrderCompleted" -> assertThat(rows(orderId)).isEmpty();
            default -> {
                Map<String, Object> row = row(orderId);
                assertThat(row.get("method")).isEqualTo("VNPAY");
                assertThat(row.get("status")).isEqualTo("CANCELLED");
            }
        }
        assertThat(processed(event.eventId())).isTrue();
        assertThat(output.getAll().lines()
                .filter(l -> l.contains("WARN") && l.contains(event.eventId().toString())))
                .isEmpty();
    }

    @Test
    void aDuplicateEventIsIgnored() {
        long orderId = OrderEvents.newOrderId();
        process(OrderEvents.event("OrderCreated", orderId));
        Builder completed = OrderEvents.event("OrderCompleted", orderId).occurredAt(COMPLETED_AT);

        process(completed);
        // Cùng eventId nhưng nội dung khác: vẫn bị bỏ qua vì đã xử lý (chống trùng theo eventId)
        processor.process(TOPIC, completed.occurredAt(COMPLETED_AT.plusSeconds(60)).json(), handler);
        processor.process(TOPIC, completed.json(), handler);

        Map<String, Object> row = row(orderId);
        assertThat(row.get("status")).isEqualTo("PAID");
        assertThat(instant(row.get("paid_at"))).isEqualTo(COMPLETED_AT);
        assertThat(((Number) row.get("version")).intValue()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM processed_events WHERE event_id = ?", Integer.class,
                completed.eventId())).isEqualTo(1);
    }

    // ---- Dữ liệu sai: InvalidEventException, không ghi gì ----

    static Stream<Arguments> invalidEvents() {
        return Stream.of(
                invalid("OrderCreated totalAmount = 0", "OrderCreated", b -> b.set("totalAmount", 0)),
                invalid("OrderCreated totalAmount âm", "OrderCreated", b -> b.set("totalAmount", -5)),
                invalid("OrderCreated thiếu totalAmount", "OrderCreated", b -> b.remove("totalAmount")),
                invalid("OrderCreated thiếu orderCode", "OrderCreated", b -> b.remove("orderCode")),
                invalid("OrderCreated thiếu customerId", "OrderCreated", b -> b.remove("customerId")),
                invalid("OrderCompleted tạo PAID thiếu occurredAt", "OrderCompleted", b -> b.remove("occurredAt")),
                invalid("OrderCompleted occurredAt sai dạng", "OrderCompleted", b -> b.set("occurredAt", "hôm qua")),
                invalid("OrderCancelled tạo mới thiếu totalAmount", "OrderCancelled", b -> b.remove("totalAmount")),
                invalid("paymentMethod lạ", "OrderCreated", b -> b.set("paymentMethod", "CASH")),
                invalid("thiếu paymentMethod", "OrderCompleted", b -> b.remove("paymentMethod")),
                invalid("thiếu orderId", "OrderCreated", b -> b.remove("orderId")),
                invalid("orderId không phải số", "OrderCreated", b -> b.set("orderId", "abc")),
                invalid("orderId = 0", "OrderCancelled", b -> b.set("orderId", 0)),
                invalid("thiếu orderId ở OrderConfirmed", "OrderConfirmed", b -> b.remove("orderId")));
    }

    private static Arguments invalid(String name, String eventType, UnaryOperator<Builder> change) {
        return Arguments.of(name, eventType, change);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidEvents")
    void invalidEventsAreRejectedWithoutWritingAnything(String name, String eventType, UnaryOperator<Builder> change) {
        Builder event = change.apply(OrderEvents.event(eventType, OrderEvents.newOrderId()));

        assertThatThrownBy(() -> process(event)).isInstanceOf(InvalidEventException.class);

        assertThat(paymentCount()).isZero();
        assertThat(processed(event.eventId())).isFalse();
    }

    @Test
    void occurredAtIsNotNeededWhenOrderCompletedChangesNothing() {
        long orderId = OrderEvents.newOrderId();
        seed(orderId, "PAID");

        process(OrderEvents.event("OrderCompleted", orderId).remove("occurredAt"));

        assertThat(instant(row(orderId).get("paid_at"))).isEqualTo(OLD_PAID_AT);
    }

    // ---- Phạm vi ghi (FR-031, FR-039) ----

    @Test
    void paymentServiceWritesOnlyPaymentsAndProcessedEvents() {
        long orderId = OrderEvents.newOrderId();
        process(OrderEvents.event("OrderCreated", orderId));
        process(OrderEvents.event("OrderCompleted", orderId));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM information_schema.tables WHERE table_schema = 'public'"
                + " AND table_name = 'orders'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events", Integer.class)).isZero();
        for (String table : List.of("payment_transactions", "vnpay_ipn_logs", "refunds")) {
            assertThat(jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class)).as(table).isZero();
        }
    }
}
