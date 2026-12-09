package vn.giaodoan.payment.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.event.consumer.IdempotentEventProcessor;
import vn.giaodoan.payment.ipn.VnpayIpnService;
import vn.giaodoan.payment.outbox.OutboxRelay;
import vn.giaodoan.payment.support.KafkaTestSupport;
import vn.giaodoan.payment.support.KafkaTestSupport.Message;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.VnpayFixtures;
import vn.giaodoan.payment.support.VnpayIntegrationTest;

/**
 * IPN → {@code outbox_events} → {@code payment-events} trên Kafka 4.3.1 thật (research.md D154; FR-140–FR-142; contracts/
 * payment-events.md): khóa = mã đơn, đúng trường theo loại, IPN trùng không phát thêm, đơn COD không có sự kiện, Kafka ngừng
 * thì IPN vẫn {@code 00} và dòng outbox {@code PENDING}, bật lại thì {@code SENT}. Bộ tạo thông điệp trỏ tới container Kafka
 * RIÊNG của lớp này (ngừng bằng {@code docker pause}); container {@code PaymentIntegrationTest.KAFKA} dùng chung không bao
 * giờ bị tạm dừng.
 */
@TestPropertySource(properties = {"app.outbox.publisher.enabled=false", "spring.kafka.admin.auto-create=true"})
class PaymentEventsKafkaTest extends VnpayIntegrationTest {

    private static final KafkaContainer OWN_KAFKA = KafkaTestSupport.newContainer();
    private static final Instant DEADLINE = Instant.parse("2026-12-09T08:10:00Z");
    private static final Instant RECEIVED_AT = Instant.parse("2026-12-09T08:03:12Z");

    @DynamicPropertySource
    static void ownKafka(DynamicPropertyRegistry registry) {
        registry.add("spring.kafka.producer.bootstrap-servers", OWN_KAFKA::getBootstrapServers);
    }

    @Autowired
    VnpayIpnService ipnService;

    @Autowired
    OutboxRelay relay;

    @Autowired
    IdempotentEventProcessor processor;

    @Autowired
    OrderEventHandler handler;

    private VnpayFixtures fixtures;
    private long orderId;
    private long paymentId;
    private String txnRef;
    private boolean paused;

    @BeforeEach
    void setUp() {
        fixtures = new VnpayFixtures(jdbc);
        clock.setInstant(RECEIVED_AT);
        orderId = OrderEvents.newOrderId();
        paymentId = fixtures.payment(orderId, "PENDING", DEADLINE);
        txnRef = fixtures.transaction(paymentId, "PENDING");
    }

    @AfterEach
    void resumeKafka() {
        if (paused) {
            KafkaTestSupport.unpause(OWN_KAFKA);
            paused = false;
        }
    }

    private String ipn(String responseCode, String transactionStatus) {
        return ipnService.process(VnpayFixtures.ipn(HASH_SECRET, TMN_CODE, txnRef, VnpayFixtures.AMOUNT, responseCode,
                transactionStatus)).rspCode();
    }

    private void runUntilAllSent(Duration max) {
        long deadline = System.nanoTime() + max.toNanos();
        while (System.nanoTime() < deadline) {
            relay.runOnce();
            if (jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE status <> 'SENT'", Integer.class) == 0) {
                return;
            }
        }
    }

    private List<Message> messages(String key, int expected) {
        return KafkaTestSupport.read(OWN_KAFKA, "payment-events", Duration.ofSeconds(15),
                all -> all.stream().filter(m -> key.equals(m.key())).count() >= expected).stream()
                .filter(m -> key.equals(m.key())).toList();
    }

    @Test
    void aSuccessfulIpnPublishesPaymentCompletedKeyedByTheOrderId() {
        assertThat(ipn("00", "00")).isEqualTo("00");
        UUID eventId = jdbc.queryForObject("SELECT id FROM outbox_events", UUID.class);

        runUntilAllSent(Duration.ofSeconds(30));

        List<Message> sent = messages(Long.toString(orderId), 1);
        assertThat(sent).hasSize(1);
        JsonNode payload = JSON.readTree(sent.get(0).value());
        assertThat(payload.get("eventType").asString()).isEqualTo("PaymentCompleted");
        assertThat(payload.get("eventId").asString()).isEqualTo(eventId.toString());
        assertThat(payload.get("orderId").asLong()).isEqualTo(orderId);
        assertThat(payload.get("orderCode").asString()).isEqualTo(OrderEvents.orderCode(orderId));
        assertThat(payload.get("customerId").asLong()).isEqualTo(OrderEvents.CUSTOMER_ID);
        assertThat(payload.get("amount").asLong()).isEqualTo(VnpayFixtures.AMOUNT);
        assertThat(payload.get("paymentMethod").asString()).isEqualTo("VNPAY");
        assertThat(Instant.parse(payload.get("paidAt").asString())).isEqualTo(VnpayFixtures.PAID_AT);
        assertThat(Instant.parse(payload.get("occurredAt").asString())).isEqualTo(RECEIVED_AT);
        assertThat(payload.propertyNames()).containsExactlyInAnyOrder("eventId", "eventType", "occurredAt", "orderId",
                "orderCode", "customerId", "amount", "paymentMethod", "paidAt");
        assertThat(jdbc.queryForObject("SELECT status FROM outbox_events", String.class)).isEqualTo("SENT");
    }

    @Test
    void aFailedIpnPublishesPaymentFailedWithTheResponseCode() {
        assertThat(ipn("24", "02")).isEqualTo("00");

        runUntilAllSent(Duration.ofSeconds(30));

        List<Message> sent = messages(Long.toString(orderId), 1);
        assertThat(sent).hasSize(1);
        JsonNode payload = JSON.readTree(sent.get(0).value());
        assertThat(payload.get("eventType").asString()).isEqualTo("PaymentFailed");
        assertThat(payload.get("vnpResponseCode").asString()).isEqualTo("24");
        assertThat(payload.propertyNames()).containsExactlyInAnyOrder("eventId", "eventType", "occurredAt", "orderId",
                "orderCode", "customerId", "amount", "paymentMethod", "vnpResponseCode");
    }

    @Test
    void aRepeatedIpnPublishesNothingMore() {
        ipn("00", "00");
        assertThat(ipn("00", "00")).isEqualTo("02");
        assertThat(ipn("00", "00")).isEqualTo("02");

        runUntilAllSent(Duration.ofSeconds(30));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events", Integer.class)).isEqualTo(1);
        assertThat(messages(Long.toString(orderId), 2)).hasSize(1);
    }

    @Test
    void aCodOrderProducesNoPaymentEvent() {
        long codOrder = OrderEvents.newOrderId();
        processor.process("order-events", OrderEvents.event("OrderCreated", codOrder).json(), handler);
        processor.process("order-events", OrderEvents.event("OrderCompleted", codOrder).json(), handler);

        runUntilAllSent(Duration.ofSeconds(10));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE aggregate_id = ?", Integer.class,
                Long.toString(codOrder))).isZero();
        assertThat(KafkaTestSupport.read(OWN_KAFKA, "payment-events", Duration.ofSeconds(3), all -> false).stream()
                .filter(m -> Long.toString(codOrder).equals(m.key()))).isEmpty();
    }

    @Test
    void whileKafkaIsDownTheIpnStillAnswers00AndTheRowStaysPendingThenIsSentWhenItComesBack() {
        KafkaTestSupport.pause(OWN_KAFKA);
        paused = true;

        assertThat(ipn("00", "00")).isEqualTo("00");

        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo("PAID");
        for (int round = 0; round < 3; round++) {
            relay.runOnce();
            Map<String, Object> row = jdbc.queryForMap("SELECT status, retry_count FROM outbox_events");
            assertThat(row.get("status")).isEqualTo("PENDING");
            assertThat(((Number) row.get("retry_count")).intValue()).isZero();
        }

        KafkaTestSupport.unpause(OWN_KAFKA);
        paused = false;
        runUntilAllSent(Duration.ofSeconds(40));

        assertThat(jdbc.queryForObject("SELECT status FROM outbox_events", String.class)).isEqualTo("SENT");
        // Giao ít nhất một lần (payment-events.md mục 1): một lần gửi lúc Kafka ngừng có thể đã tới broker dù bị báo lỗi,
        // nên cùng một eventId có thể xuất hiện hai lần; bên nhận chống trùng theo eventId
        List<Message> sent = messages(Long.toString(orderId), 1);
        assertThat(sent).isNotEmpty();
        assertThat(sent.stream().map(m -> JSON.readTree(m.value()).get("eventId").asString()).distinct().count())
                .isEqualTo(1);
    }
}
