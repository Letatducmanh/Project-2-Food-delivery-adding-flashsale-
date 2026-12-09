package vn.giaodoan.order.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.order.support.KafkaTestSupport.Message;
import vn.giaodoan.order.support.OutboxFixtures;
import vn.giaodoan.order.support.OutboxKafkaIntegrationTest;

/**
 * Một lượt phát (US1 kịch bản 1, 2, 5; FR-001–FR-003, FR-006; research.md D132, D135), gọi trực tiếp
 * {@link OutboxRelay#runOnce()} với Kafka 4.3.1 thật: khóa = mã đơn, giá trị là nội dung JSON tương đương {@code payload}
 * (so cây JSON, không so chuỗi, vì JSONB chuẩn hóa thứ tự khóa và khoảng trắng), {@code SENT} kèm {@code sent_at}, mỗi
 * lượt một sự kiện mỗi đơn, phát lại khi đánh {@code SENT} lỗi.
 */
class OutboxPublisherTest extends OutboxKafkaIntegrationTest {

    @Autowired
    OutboxRelay relay;

    private OutboxFixtures outbox;

    @BeforeEach
    void fixtures() {
        outbox = new OutboxFixtures(jdbc);
    }

    @AfterEach
    void clearHook() {
        relay.setMarkSentHook(null);
    }

    private List<Message> messagesFor(String orderId, int expected) {
        return readOrderEvents(Duration.ofSeconds(15),
                all -> all.stream().filter(m -> orderId.equals(m.key())).count() >= expected)
                .stream().filter(m -> orderId.equals(m.key())).toList();
    }

    private String payloadOf(UUID id) {
        return jdbc.queryForObject("SELECT payload::text FROM outbox_events WHERE id = ?", String.class, id);
    }

    @Test
    void aPendingRowIsPublishedWithTheOrderIdAsKeyAndTheEquivalentPayloadThenMarkedSent() {
        String orderId = OutboxFixtures.newOrderId();
        UUID id = outbox.insert(orderId, "OrderCreated");

        OutboxRelay.RelayResult result = relay.runOnce();

        assertThat(result.sent()).isEqualTo(1);
        List<Message> messages = messagesFor(orderId, 1);
        assertThat(messages).singleElement().satisfies(message -> {
            assertThat(message.key()).isEqualTo(orderId);
            JsonNode value = JSON.readTree(message.value());
            assertThat(value).isEqualTo(JSON.readTree(payloadOf(id)));
            assertThat(value.get("eventId").asString()).isEqualTo(id.toString());
        });
        Map<String, Object> row = jdbc.queryForMap("SELECT status, sent_at, retry_count, last_error FROM outbox_events"
                + " WHERE id = ?", id);
        assertThat(row.get("status")).isEqualTo("SENT");
        assertThat(row.get("sent_at")).isNotNull();
        assertThat(((Number) row.get("retry_count")).intValue()).isZero();
        assertThat(row.get("last_error")).isNull();
    }

    @Test
    void eventsOfOneOrderArePublishedOnePerRoundInCreationOrderOnOnePartition() {
        String orderId = OutboxFixtures.newOrderId();
        UUID created = outbox.insert(orderId, "OrderCreated");
        UUID confirmed = outbox.insert(orderId, "OrderConfirmed");
        UUID delivering = outbox.insert(orderId, "OrderDelivering");

        relay.runOnce();
        assertThat(List.of(outbox.status(created), outbox.status(confirmed), outbox.status(delivering)))
                .containsExactly("SENT", "PENDING", "PENDING");
        relay.runOnce();
        assertThat(List.of(outbox.status(confirmed), outbox.status(delivering))).containsExactly("SENT", "PENDING");
        relay.runOnce();
        assertThat(outbox.status(delivering)).isEqualTo("SENT");

        List<Message> messages = messagesFor(orderId, 3);
        assertThat(messages).extracting(m -> JSON.readTree(m.value()).get("eventType").asString())
                .containsExactly("OrderCreated", "OrderConfirmed", "OrderDelivering");
        assertThat(messages).extracting(Message::partition).containsOnly(messages.get(0).partition());
    }

    @Test
    void oneRoundTakesOneRowPerOrderAndAtMostTheBatchSize() {
        List<String> orders = IntStream.range(0, 55).mapToObj(i -> OutboxFixtures.newOrderId()).toList();
        List<UUID> firsts = new ArrayList<>();
        for (String orderId : orders) {
            firsts.add(outbox.insert(orderId, "OrderCreated"));
        }
        UUID secondOfFirstOrder = outbox.insert(orders.get(0), "OrderConfirmed");

        OutboxRelay.RelayResult result = relay.runOnce();

        assertThat(result.sent()).isEqualTo(50);
        assertThat(firsts.subList(0, 50)).allSatisfy(id -> assertThat(outbox.status(id)).isEqualTo("SENT"));
        assertThat(firsts.subList(50, 55)).allSatisfy(id -> assertThat(outbox.status(id)).isEqualTo("PENDING"));
        assertThat(outbox.status(secondOfFirstOrder)).isEqualTo("PENDING");
    }

    @Test
    void whenMarkingSentFailsTheRoundRollsBackAndTheNextRoundPublishesAgain() {
        String orderId = OutboxFixtures.newOrderId();
        UUID id = outbox.insert(orderId, "OrderCreated");
        AtomicBoolean failOnce = new AtomicBoolean(true);
        relay.setMarkSentHook(eventId -> {
            if (failOnce.getAndSet(false)) {
                throw new IllegalStateException("đánh SENT lỗi (chèn trong test)");
            }
        });

        assertThatThrownBy(relay::runOnce).isInstanceOf(IllegalStateException.class);
        assertThat(outbox.status(id)).isEqualTo("PENDING");

        relay.runOnce();

        assertThat(outbox.status(id)).isEqualTo("SENT");
        // Giao ít nhất một lần: Kafka đã nhận ở lượt đầu, nên trên topic có hai bản của cùng sự kiện (US1 kịch bản 5)
        assertThat(messagesFor(orderId, 2)).hasSize(2)
                .allSatisfy(m -> assertThat(JSON.readTree(m.value()).get("eventId").asString())
                        .isEqualTo(id.toString()));
    }

    @Test
    void anOrderPlacedThroughTheApiIsPublishedWithEveryFieldOfThe008Contract() {
        RESTAURANT.putOpenRestaurant(144, "Bún Chả Hàng Mành", 77, 15_000).putSellableDish(901, 144, "Bún chả", 45_000);
        Identity customer = asCustomer(501);
        Response added = postJson("/cart/items", customer, "{\"dishId\":901,\"quantity\":2,\"note\":null}");
        assertThat(added.status()).as(added.text()).isEqualTo(200);
        Response placed = postJson("/orders", customer, """
                {"paymentMethod":"COD","expectedTotal":105000,"recipientName":"Nguyễn Văn A",
                 "recipientPhone":"0901234567","deliveryStreet":"12 Lý Thường Kiệt","deliveryWard":"Phường Hàng Bài",
                 "deliveryProvince":"Hà Nội","deliveryNote":null}""", "Idempotency-Key", UUID.randomUUID().toString());
        assertThat(placed.status()).as(placed.text()).isEqualTo(201);
        String orderId = Long.toString(placed.json().get("id").asLong());

        relay.runOnce();

        JsonNode event = JSON.readTree(messagesFor(orderId, 1).get(0).value());
        assertThat(event.propertyNames()).contains("eventId", "eventType", "occurredAt", "orderId", "orderCode",
                "orderType", "customerId", "restaurantId", "merchantId", "paymentMethod", "totalAmount", "status",
                "confirmDeadline", "paymentDeadline");
        assertThat(event.get("eventType").asString()).isEqualTo("OrderCreated");
        assertThat(event.get("orderId").asLong()).isEqualTo(Long.parseLong(orderId));
        assertThat(event.get("paymentMethod").asString()).isEqualTo("COD");
        assertThat(event.get("totalAmount").asLong()).isEqualTo(105_000);
        assertThat(event.get("customerId").asLong()).isEqualTo(501);
    }
}
