package vn.giaodoan.payment.refund;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.giaodoan.payment.gateway.MockPaymentGateway;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.VnpayFixtures;
import vn.giaodoan.payment.support.VnpayIntegrationTest;

/**
 * {@code RefundTrigger} với {@code refundTaskExecutor} THẬT (research.md D153): gọi cổng sau commit, trên luồng khác; luồng
 * gọi không bị giữ. Mỗi test chờ lệnh chạy xong để không còn việc nền khi test sau dọn dữ liệu.
 */
class RefundTriggerTest extends VnpayIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-09T09:00:00Z");

    @Autowired
    RefundService refunds;

    @Autowired
    RefundTrigger trigger;

    @Autowired
    @Qualifier("refundTaskExecutor")
    TaskExecutor executor;

    @Autowired
    PlatformTransactionManager transactionManager;

    @MockitoSpyBean
    MockPaymentGateway gateway;

    private TransactionTemplate transaction;
    private long paymentId;

    @BeforeEach
    void setUp() {
        gateway.reset();
        clock.setInstant(NOW);
        transaction = new TransactionTemplate(transactionManager);
        VnpayFixtures fixtures = new VnpayFixtures(jdbc);
        paymentId = fixtures.payment(OrderEvents.newOrderId(), "PAID", NOW);
        fixtures.transaction(paymentId, "SUCCESS");
    }

    private long createRefund() {
        return transaction.execute(
                status -> refunds.requestRefund(paymentId, RefundService.Reason.CUSTOMER_CANCELLED)).getAsLong();
    }

    private String refundStatus(long id) {
        return jdbc.queryForObject("SELECT status FROM refunds WHERE id = ?", String.class, id);
    }

    private static void await(BooleanSupplier condition) {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) {
            pause(20);
        }
        assertThat(condition.getAsBoolean()).isTrue();
    }

    private static void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    void theAdapterIsCalledOnlyAfterTheCommit() {
        long id = transaction.execute(status -> {
            long created = refunds.requestRefund(paymentId, RefundService.Reason.CUSTOMER_CANCELLED).getAsLong();
            trigger.trigger(created);
            pause(300);
            verify(gateway, never()).refund(any());
            return created;
        });

        await(() -> "SUCCESS".equals(refundStatus(id)));
    }

    @Test
    void aRolledBackTransactionTriggersNothing() {
        long id = createRefund();

        transaction.executeWithoutResult(status -> {
            trigger.trigger(id);
            status.setRollbackOnly();
        });
        pause(500);

        verify(gateway, never()).refund(any());
        assertThat(refundStatus(id)).isEqualTo("PENDING");
    }

    @Test
    void theCallerIsNotHeldWhileTheGatewayIsSlow() {
        long id = createRefund();
        CountDownLatch release = new CountDownLatch(1);
        doAnswer(invocation -> {
            release.await(20, TimeUnit.SECONDS);
            return invocation.callRealMethod();
        }).when(gateway).refund(any());
        try {
            long started = System.nanoTime();
            transaction.executeWithoutResult(status -> trigger.trigger(id));

            assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(5));
            verify(gateway, timeout(5000)).refund(any());
            assertThat(refundStatus(id)).isEqualTo("PENDING");
        } finally {
            release.countDown();
        }
        await(() -> "SUCCESS".equals(refundStatus(id)));
    }

    @Test
    void theExecutorHasTwoThreadsAndABoundedQueue() {
        assertThat(executor).isInstanceOf(ThreadPoolTaskExecutor.class);
        ThreadPoolTaskExecutor pool = (ThreadPoolTaskExecutor) executor;
        assertThat(pool.getCorePoolSize()).isEqualTo(2);
        assertThat(pool.getMaxPoolSize()).isEqualTo(2);
        assertThat(pool.getQueueCapacity()).isBetween(1, 10_000);
    }

    @Test
    void aFullQueueDoesNotBreakTheCallerBecauseTheSweeperPicksTheRefundUp() {
        TaskExecutor full = task -> {
            throw new TaskRejectedException("đầy");
        };

        assertThatCode(() -> new RefundTrigger(full, mock(RefundService.class)).trigger(1L)).doesNotThrowAnyException();
    }

    @Test
    void aFailingExecutionDoesNotReachTheCaller() {
        RefundService failing = mock(RefundService.class);
        doThrow(new IllegalStateException("lỗi")).when(failing).execute(anyLong());

        assertThatCode(() -> new RefundTrigger(new SyncTaskExecutor(), failing).trigger(1L)).doesNotThrowAnyException();
    }
}
