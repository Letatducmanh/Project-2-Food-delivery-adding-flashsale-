package vn.giaodoan.payment.refund;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.core.task.TaskExecutor;
import org.springframework.test.context.bean.override.convention.TestBean;
import vn.giaodoan.event.consumer.IdempotentEventProcessor;
import vn.giaodoan.payment.event.OrderEventHandler;
import vn.giaodoan.payment.gateway.MockPaymentGateway;
import vn.giaodoan.payment.ipn.VnpayIpnService;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.VnpayFixtures;
import vn.giaodoan.payment.support.VnpayIntegrationTest;

/**
 * SC-004 (research.md D151–D153): {@code OrderCancelled} và IPN thành công ở cả hai thứ tự và đồng thời, kèm giao lại; mỗi
 * thanh toán có đúng một lệnh hoàn {@code SUCCESS} bằng số tiền đã trả và cổng chỉ bị gọi một lần.
 */
class RefundRaceTest extends VnpayIntegrationTest {

    private static final int ROUNDS = 60;
    private static final Instant RECEIVED_AT = Instant.parse("2026-12-09T08:03:12Z");
    private static final Instant DEADLINE = Instant.parse("2026-12-09T08:10:00Z");

    @TestBean(name = "refundTaskExecutor")
    TaskExecutor refundTaskExecutor;

    static TaskExecutor refundTaskExecutor() {
        return new SyncTaskExecutor();
    }

    @Autowired
    VnpayIpnService ipnService;

    @Autowired
    IdempotentEventProcessor processor;

    @Autowired
    OrderEventHandler handler;

    @Autowired
    MockPaymentGateway gateway;

    private VnpayFixtures fixtures;

    @BeforeEach
    void setUp() {
        gateway.reset();
        fixtures = new VnpayFixtures(jdbc);
        clock.setInstant(RECEIVED_AT);
    }

    /** Một đơn đang chờ thanh toán, kèm sự kiện hủy và IPN thành công của nó. */
    private final class Order {
        private final long orderId = OrderEvents.newOrderId();
        private final long paymentId = fixtures.payment(orderId, "PENDING", DEADLINE);
        private final String txnRef = fixtures.transaction(paymentId, "PENDING");
        private final String cancelled = OrderEvents.event("OrderCancelled", orderId).vnpay().json();
        private final Map<String, String> ipn = VnpayFixtures.ipn(HASH_SECRET, TMN_CODE, txnRef, VnpayFixtures.AMOUNT,
                "00", "00");

        private void cancel() {
            processor.process("order-events", cancelled, handler);
        }

        private String pay() {
            return ipnService.process(ipn).rspCode();
        }
    }

    private void assertRefundedExactlyOnce(Order order, int calls, String context) {
        assertThat(jdbc.queryForList("SELECT status, amount FROM refunds WHERE payment_id = ?", order.paymentId))
                .as(context).containsExactly(Map.of("status", "SUCCESS", "amount", VnpayFixtures.AMOUNT));
        assertThat(fixtures.paymentStatus(order.paymentId)).as(context).isEqualTo("REFUNDED");
        assertThat(gateway.refundCalls()).as(context).isEqualTo(calls);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM outbox_events WHERE aggregate_id = ? AND event_type = 'PaymentRefunded'",
                Integer.class, Long.toString(order.orderId))).as(context).isEqualTo(1);
    }

    @ParameterizedTest(name = "hủy trước: {0}")
    @ValueSource(booleans = {true, false})
    void bothOrdersEndWithOneSuccessfulRefund(boolean cancelFirst) {
        Order order = new Order();

        if (cancelFirst) {
            order.cancel();
            assertThat(order.pay()).isEqualTo("00");
        } else {
            assertThat(order.pay()).isEqualTo("00");
            order.cancel();
        }

        assertRefundedExactlyOnce(order, 1, "thứ tự cố định");
    }

    @Test
    void racingCancelAndPaymentAlwaysRefundsExactlyOnceEvenWithRedeliveries() throws Exception {
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            for (int round = 1; round <= ROUNDS; round++) {
                Order order = new Order();
                CyclicBarrier barrier = new CyclicBarrier(2);
                CompletableFuture<Void> cancel = CompletableFuture.runAsync(() -> {
                    meet(barrier);
                    order.cancel();
                }, threads);
                CompletableFuture<String> pay = CompletableFuture.supplyAsync(() -> {
                    meet(barrier);
                    return order.pay();
                }, threads);

                cancel.get(30, TimeUnit.SECONDS);
                assertThat(pay.get(30, TimeUnit.SECONDS)).as("vòng %d", round).isEqualTo("00");

                // giao lại: cùng sự kiện, một OrderCancelled khác của cùng đơn, và cùng IPN
                order.cancel();
                processor.process("order-events",
                        OrderEvents.event("OrderCancelled", order.orderId).vnpay().json(), handler);
                assertThat(order.pay()).isEqualTo("02");

                assertRefundedExactlyOnce(order, round, "vòng " + round);
            }
        } finally {
            threads.shutdownNow();
        }
    }

    private static void meet(CyclicBarrier barrier) {
        try {
            barrier.await(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
