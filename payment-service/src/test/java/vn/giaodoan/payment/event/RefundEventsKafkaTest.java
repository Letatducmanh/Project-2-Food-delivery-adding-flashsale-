package vn.giaodoan.payment.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.payment.gateway.MockPaymentGateway;
import vn.giaodoan.payment.outbox.OutboxRelay;
import vn.giaodoan.payment.refund.RefundService;
import vn.giaodoan.payment.support.KafkaTestSupport.Message;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.PaymentKafkaIntegrationTest;
import vn.giaodoan.payment.support.VnpayFixtures;

/**
 * {@code PaymentRefunded} trên {@code payment-events} thật (research.md D154; FR-140, FR-219): hoàn thành công thì phát, hoàn
 * {@code FAILED} thì không phát gì. {@code max-attempts=1} để một lần từ chối là {@code FAILED}.
 */
@TestPropertySource(properties = "app.payment.refund.max-attempts=1")
class RefundEventsKafkaTest extends PaymentKafkaIntegrationTest {

    private static final Instant DEADLINE = Instant.parse("2026-12-09T08:10:00Z");

    @Autowired
    RefundService refunds;

    @Autowired
    MockPaymentGateway gateway;

    @Autowired
    OutboxRelay relay;

    @Autowired
    PlatformTransactionManager transactionManager;

    private long refundOf(long orderId) {
        VnpayFixtures fixtures = new VnpayFixtures(jdbc);
        long paymentId = fixtures.payment(orderId, "PAID", DEADLINE);
        fixtures.transaction(paymentId, "SUCCESS");
        return new TransactionTemplate(transactionManager).execute(
                status -> refunds.requestRefund(paymentId, RefundService.Reason.CONFIRMATION_TIMEOUT)).getAsLong();
    }

    @Test
    void aSuccessfulRefundIsPublishedAndAFailedOneIsNot() {
        gateway.reset();
        long refunded = OrderEvents.newOrderId();
        long failed = OrderEvents.newOrderId();
        long refundId = refundOf(refunded);
        long failedId = refundOf(failed);

        gateway.failNextRefunds(1);
        refunds.execute(failedId);
        refunds.execute(refundId);
        relay.runOnce();

        String key = Long.toString(refunded);
        List<Message> messages = readPaymentEvents(Duration.ofSeconds(20),
                all -> all.stream().anyMatch(m -> key.equals(m.key())));
        List<Message> mine = messages.stream().filter(m -> key.equals(m.key())).toList();
        assertThat(mine).hasSize(1);
        JsonNode payload = JSON.readTree(mine.get(0).value());
        assertThat(payload.get("eventType").asString()).isEqualTo("PaymentRefunded");
        assertThat(payload.get("orderId").asLong()).isEqualTo(refunded);
        assertThat(payload.get("orderCode").asString()).isEqualTo(OrderEvents.orderCode(refunded));
        assertThat(payload.get("customerId").asLong()).isEqualTo(OrderEvents.CUSTOMER_ID);
        assertThat(payload.get("amount").asLong()).isEqualTo(VnpayFixtures.AMOUNT);
        assertThat(payload.get("paymentMethod").asString()).isEqualTo("VNPAY");
        assertThat(payload.get("refundId").asLong()).isEqualTo(refundId);
        assertThat(payload.get("refundReason").asString()).isEqualTo("CONFIRMATION_TIMEOUT");
        assertThat(Instant.parse(payload.get("refundedAt").asString())).isNotNull();
        assertThat(payload.has("eventId")).isTrue();
        assertThat(payload.has("occurredAt")).isTrue();

        assertThat(jdbc.queryForObject("SELECT status FROM refunds WHERE id = ?", String.class, failedId))
                .isEqualTo("FAILED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE aggregate_id = ?", Integer.class,
                Long.toString(failed))).isZero();
        assertThat(messages).noneMatch(m -> Long.toString(failed).equals(m.key()));
    }
}
