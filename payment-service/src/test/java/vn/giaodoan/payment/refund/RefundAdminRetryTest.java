package vn.giaodoan.payment.refund;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import vn.giaodoan.payment.gateway.MockPaymentGateway;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.VnpayFixtures;
import vn.giaodoan.payment.support.VnpayIntegrationTest;
import vn.giaodoan.payment.web.ApiException;

/**
 * {@code POST /admin/refunds/{refundId}/retry} (củng cố sau 011, việc 3): chạy lại lệnh hoàn {@code FAILED} bằng đúng
 * MỘT lần gọi cổng. Cổng là {@link MockPaymentGateway} bọc spy; N = 5 (mặc định), nên lệnh {@code FAILED} có
 * {@code retry_count = 5} và lần chạy lại là lần gọi thứ 5 của lịch.
 */
class RefundAdminRetryTest extends VnpayIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-09T09:00:00Z");
    private static final Instant DEADLINE = Instant.parse("2026-12-09T08:10:00Z");
    private static final int MAX_ATTEMPTS = 5;

    @Autowired
    WebApplicationContext context;

    @Autowired
    RefundService refunds;

    @Autowired
    RefundAdminService admin;

    @Autowired
    RefundStore store;

    @Autowired
    RefundRetryScheduler scheduler;

    @Autowired
    PlatformTransactionManager transactionManager;

    @MockitoSpyBean
    MockPaymentGateway gateway;

    private MockMvc mvc;
    private VnpayFixtures fixtures;
    private TransactionTemplate transaction;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        gateway.reset();
        fixtures = new VnpayFixtures(jdbc);
        transaction = new TransactionTemplate(transactionManager);
        clock.setInstant(NOW);
    }

    // ---- dữ liệu ----

    /** Thanh toán {@code PAID} có giao dịch thành công và một lệnh hoàn ở {@code status} (đặt thẳng bằng SQL). */
    private long[] refundWith(String status, int retryCount, String lastError) {
        long paymentId = fixtures.payment(OrderEvents.newOrderId(), "PAID", DEADLINE);
        fixtures.transaction(paymentId, "SUCCESS");
        long refundId = jdbc.queryForObject("""
                INSERT INTO refunds (payment_id, amount, reason, status, vnp_request_id, retry_count, last_error,
                    requested_at)
                VALUES (?, ?, 'RESTAURANT_REJECTED', ?, ?, ?, ?, ?) RETURNING id""", Long.class, paymentId,
                VnpayFixtures.AMOUNT, status, UUID.randomUUID().toString().replace("-", ""), retryCount, lastError,
                Timestamp.from(NOW.minusSeconds(86_400)));
        return new long[] {refundId, paymentId};
    }

    /** Lệnh {@code FAILED} đi đúng đường thật: tạo lệnh rồi để cổng từ chối đủ N lần. */
    private long[] failedThroughTheRealPath() {
        long paymentId = fixtures.payment(OrderEvents.newOrderId(), "PAID", DEADLINE);
        fixtures.transaction(paymentId, "SUCCESS");
        long refundId = transaction.execute(
                s -> refunds.requestRefund(paymentId, RefundService.Reason.RESTAURANT_REJECTED)).getAsLong();
        gateway.failNextRefunds(MAX_ATTEMPTS);
        for (int i = 0; i < MAX_ATTEMPTS; i++) {
            refunds.execute(refundId);
        }
        assertThat(refund(refundId)).containsEntry("status", "FAILED").containsEntry("retry_count", MAX_ATTEMPTS);
        gateway.reset();
        return new long[] {refundId, paymentId};
    }

    private Map<String, Object> refund(long refundId) {
        return jdbc.queryForMap("SELECT * FROM refunds WHERE id = ?", refundId);
    }

    private Map<String, Object> payment(long paymentId) {
        return jdbc.queryForMap("SELECT * FROM payments WHERE id = ?", paymentId);
    }

    private int outboxCount(String eventType) {
        return jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE event_type = ?", Integer.class,
                eventType);
    }

    private static MockHttpServletRequestBuilder retry(Object refundId) {
        return post("/admin/refunds/{id}/retry", refundId);
    }

    private static MockHttpServletRequestBuilder asAdmin(MockHttpServletRequestBuilder request) {
        return request.header("X-User-Id", "9").header("X-User-Roles", "ADMIN");
    }

    // ---- chạy lại thành công ----

    @Test
    void retryingAFailedRefundThatTheGatewayNowAcceptsMakesItSuccessAndRefundsThePaymentOnce() throws Exception {
        long[] ids = failedThroughTheRealPath();
        String requestId = (String) refund(ids[0]).get("vnp_request_id");

        mvc.perform(asAdmin(retry(ids[0])))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refundId").value(ids[0]))
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.retryCount").value(MAX_ATTEMPTS))
                .andExpect(jsonPath("$.vnpResponseCode").value("00"));

        assertThat(refund(ids[0])).containsEntry("status", "SUCCESS").containsEntry("retry_count", MAX_ATTEMPTS);
        assertThat(refund(ids[0]).get("completed_at")).isNotNull();
        assertThat(payment(ids[1])).containsEntry("status", "REFUNDED");
        assertThat(outboxCount("PaymentRefunded")).isEqualTo(1);
        assertThat(gateway.refundCalls()).isEqualTo(1);
        // giữ NGUYÊN vnp_RequestId như các lần tự thử lại (U5 của T126 chưa xác nhận với cổng thật)
        assertThat(gateway.receivedRequestIds()).containsExactly(requestId);
    }

    @Test
    void retryingAgainAfterSuccessIs409AndCallsNothing() throws Exception {
        long[] ids = failedThroughTheRealPath();
        mvc.perform(asAdmin(retry(ids[0]))).andExpect(status().isOk());

        mvc.perform(asAdmin(retry(ids[0])))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REFUND_NOT_FAILED"))
                .andExpect(jsonPath("$.details.currentStatus").value("SUCCESS"));

        assertThat(gateway.refundCalls()).isEqualTo(1);
        assertThat(outboxCount("PaymentRefunded")).isEqualTo(1);
    }

    // ---- cổng lại từ chối ----

    @Test
    void whenTheGatewayRejectsAgainTheRefundStaysFailedWithTheNewErrorAndThePaymentStaysPaid() throws Exception {
        long[] ids = failedThroughTheRealPath();
        jdbc.update("UPDATE refunds SET last_error = 'loi cu', vnp_response_code = '97' WHERE id = ?", ids[0]);
        gateway.failNextRefunds(1);

        mvc.perform(asAdmin(retry(ids[0])))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.retryCount").value(MAX_ATTEMPTS))
                .andExpect(jsonPath("$.lastError").value("Mock: từ chối 99"))
                .andExpect(jsonPath("$.vnpResponseCode").value("99"));

        assertThat(refund(ids[0])).containsEntry("status", "FAILED").containsEntry("retry_count", MAX_ATTEMPTS)
                .containsEntry("last_error", "Mock: từ chối 99");
        assertThat(payment(ids[1])).containsEntry("status", "PAID");
        assertThat(outboxCount("PaymentRefunded")).isZero();
        assertThat(gateway.refundCalls()).isEqualTo(1);
    }

    @Test
    void aFailedRetryCanBeRetriedAgainWithOneMoreCallEachTime() throws Exception {
        long[] ids = failedThroughTheRealPath();
        gateway.failNextRefunds(1);
        mvc.perform(asAdmin(retry(ids[0]))).andExpect(jsonPath("$.status").value("FAILED"));

        mvc.perform(asAdmin(retry(ids[0]))).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUCCESS"));

        assertThat(gateway.refundCalls()).isEqualTo(2);
        assertThat(outboxCount("PaymentRefunded")).isEqualTo(1);
    }

    @Test
    void aGatewayThatThrowsAlsoLeavesTheRefundFailedAndAnswers200() throws Exception {
        long[] ids = failedThroughTheRealPath();
        gateway.throwOnNextRefunds(1);

        mvc.perform(asAdmin(retry(ids[0])))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.lastError").value("PaymentGatewayException"));

        assertThat(payment(ids[1])).containsEntry("status", "PAID");
    }

    // ---- không phải FAILED, không tồn tại, tham số sai ----

    @ParameterizedTest(name = "lệnh {0} → 409 REFUND_NOT_FAILED, không gọi cổng")
    @ValueSource(strings = {"PENDING", "SUCCESS"})
    void onlyAFailedRefundCanBeRetried(String current) throws Exception {
        long[] ids = refundWith(current, 1, null);

        mvc.perform(asAdmin(retry(ids[0])))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REFUND_NOT_FAILED"))
                .andExpect(jsonPath("$.details.currentStatus").value(current));

        assertThat(gateway.refundCalls()).isZero();
        assertThat(refund(ids[0])).containsEntry("status", current).containsEntry("retry_count", 1);
    }

    @Test
    void anUnknownRefundIs404() throws Exception {
        mvc.perform(asAdmin(retry(987_654_321L)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REFUND_NOT_FOUND"));
        assertThat(gateway.refundCalls()).isZero();
    }

    @ParameterizedTest(name = "refundId \"{0}\" → 400 VALIDATION_ERROR")
    @ValueSource(strings = {"0", "-3", "abc", "1.5"})
    void aBadRefundIdIs400(String refundId) throws Exception {
        mvc.perform(asAdmin(retry(refundId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        assertThat(gateway.refundCalls()).isZero();
    }

    // ---- vai trò ----

    @ParameterizedTest(name = "vai trò \"{0}\" → 403 FORBIDDEN, không gọi cổng")
    @ValueSource(strings = {"CUSTOMER", "MERCHANT", "CUSTOMER,MERCHANT", ""})
    void onlyAnAdminMayRetry(String roles) throws Exception {
        long[] ids = refundWith("FAILED", MAX_ATTEMPTS, "loi cu");

        mvc.perform(retry(ids[0]).header("X-User-Id", "42").header("X-User-Roles", roles))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(retry(ids[0]).header("X-User-Id", "42"))
                .andExpect(status().isForbidden());

        assertThat(gateway.refundCalls()).isZero();
        assertThat(refund(ids[0])).containsEntry("status", "FAILED");
    }

    @Test
    void withoutAUserIdItIs401() throws Exception {
        long[] ids = refundWith("FAILED", MAX_ATTEMPTS, null);

        mvc.perform(retry(ids[0])).andExpect(status().isUnauthorized());

        assertThat(gateway.refundCalls()).isZero();
    }

    // ---- đồng thời ----

    @Test
    void twoConcurrentRetriesOfTheSameRefundCallTheGatewayOnceAndRefundOnce() throws Exception {
        for (int round = 0; round < 25; round++) {
            resetState();
            gateway.reset();
            long[] ids = refundWith("FAILED", MAX_ATTEMPTS, "loi cu");
            CyclicBarrier barrier = new CyclicBarrier(2);

            List<CompletableFuture<Object>> calls = List.of(
                    CompletableFuture.supplyAsync(() -> raceRetry(barrier, ids[0])),
                    CompletableFuture.supplyAsync(() -> raceRetry(barrier, ids[0])));
            List<Object> results = calls.stream().map(c -> c.orTimeout(30, TimeUnit.SECONDS).join()).toList();

            assertThat(gateway.refundCalls()).as("vòng %d: số lần gọi cổng", round).isEqualTo(1);
            assertThat(results.stream().filter(RefundView.class::isInstance)).as("vòng %d: bên thắng", round)
                    .hasSize(1);
            assertThat(results.stream().filter(ApiException.class::isInstance)).as("vòng %d: bên thua", round)
                    .hasSize(1);
            assertThat(payment(ids[1])).containsEntry("status", "REFUNDED");
            assertThat(outboxCount("PaymentRefunded")).isEqualTo(1);
        }
    }

    private Object raceRetry(CyclicBarrier barrier, long refundId) {
        try {
            barrier.await(10, TimeUnit.SECONDS);
            return admin.retry(9, refundId);
        } catch (ApiException e) {
            return e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void aRetryRacingTheSweeperStillCallsTheGatewayOnlyOnce() throws Exception {
        for (int round = 0; round < 25; round++) {
            resetState();
            gateway.reset();
            long[] ids = refundWith("FAILED", MAX_ATTEMPTS, "loi cu");
            CyclicBarrier barrier = new CyclicBarrier(2);

            CompletableFuture<Object> retry = CompletableFuture.supplyAsync(() -> raceRetry(barrier, ids[0]));
            CompletableFuture<Object> sweep = CompletableFuture.supplyAsync(() -> {
                try {
                    barrier.await(10, TimeUnit.SECONDS);
                    scheduler.sweep();
                    return "swept";
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
            retry.orTimeout(30, TimeUnit.SECONDS).join();
            sweep.orTimeout(30, TimeUnit.SECONDS).join();

            assertThat(gateway.refundCalls()).as("vòng %d: số lần gọi cổng", round).isEqualTo(1);
            assertThat(refund(ids[0])).containsEntry("status", "SUCCESS");
            assertThat(payment(ids[1])).containsEntry("status", "REFUNDED");
            assertThat(outboxCount("PaymentRefunded")).isEqualTo(1);
        }
    }

    /**
     * Bộ quét đang giữ khóa dòng của lệnh vừa được mở lại: bước gọi cổng của đường chạy lại bỏ qua ({@code SKIP LOCKED}),
     * không gọi lần hai. Bên đang giữ khóa là bên gọi cổng; ở đây giả lập bằng một giao dịch giữ khóa.
     */
    @Test
    void whileAnotherPartyHoldsTheRowLockTheRetryStepCallsNoGateway() throws Exception {
        long[] ids = refundWith("FAILED", MAX_ATTEMPTS, "loi cu");
        assertThat(store.reopenFailed(ids[0], MAX_ATTEMPTS)).isEqualTo(1);

        transaction.executeWithoutResult(s -> {
            assertThat(store.lockPending(ids[0])).isPresent();
            try {
                CompletableFuture.runAsync(() -> refunds.execute(ids[0])).get(20, TimeUnit.SECONDS);
            } catch (InterruptedException | ExecutionException | java.util.concurrent.TimeoutException e) {
                throw new IllegalStateException(e);
            }
            assertThat(gateway.refundCalls()).isZero();
        });
    }

    // ---- cửa sổ của lịch tuyệt đối ----

    @Test
    void reopeningSetsRetryCountToMaxAttemptsMinusOneAndNeverTouchesRequestedAt() {
        long[] ids = refundWith("FAILED", MAX_ATTEMPTS, "loi cu");
        Object requestedAt = refund(ids[0]).get("requested_at");

        assertThat(store.reopenFailed(ids[0], MAX_ATTEMPTS)).isEqualTo(1);

        assertThat(refund(ids[0])).containsEntry("status", "PENDING").containsEntry("retry_count", MAX_ATTEMPTS - 1)
                .containsEntry("requested_at", requestedAt);
        // lần thứ hai không còn gì để mở: lệnh không còn FAILED
        assertThat(store.reopenFailed(ids[0], MAX_ATTEMPTS)).isZero();
    }
}
