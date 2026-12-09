package vn.giaodoan.payment.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import vn.giaodoan.event.consumer.IdempotentEventProcessor;
import vn.giaodoan.payment.event.OrderEventHandler;
import vn.giaodoan.payment.payment.CodPaymentService.CodOrderEvent;
import vn.giaodoan.payment.payment.CodPaymentService.NewPayment;
import vn.giaodoan.payment.payment.CodPaymentService.OrderEventType;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.PaymentIntegrationTest;

/**
 * Nhánh "đổi đồng thời quá nhiều lần" của {@link CodPaymentService} (research.md D139): {@code changeStatus} luôn trả 0
 * (giả lập bản ghi bị đổi ngay trước mỗi lần cập nhật) → đọc và thử đúng {@value CodPaymentService#MAX_ROUNDS} vòng rồi ném
 * {@link PaymentConflictException}; qua {@link IdempotentEventProcessor} thì cả giao dịch rollback, {@code processed_events}
 * không có dòng của sự kiện, để bên nhận thử lại được.
 *
 * <p>Ngữ cảnh riêng (có bean gián điệp) nên bên nhận Kafka tắt ({@code auto-startup=false}): không giành partition của nhóm
 * {@code payment-service} với ngữ cảnh của các lớp test khác. {@code @DirtiesContext} đóng ngữ cảnh này sau lớp.
 */
@DirtiesContext
@TestPropertySource(properties = "spring.kafka.listener.auto-startup=false")
class PaymentConflictTest extends PaymentIntegrationTest {

    @MockitoSpyBean
    PaymentRepository repository;

    @Autowired
    CodPaymentService service;

    @Autowired
    IdempotentEventProcessor processor;

    @Autowired
    OrderEventHandler handler;

    private long orderId;

    @BeforeEach
    void pendingRecordWhoseUpdateAlwaysLoses() {
        orderId = OrderEvents.newOrderId();
        jdbc.update("""
                INSERT INTO payments (order_id, order_code, customer_id, method, amount, status)
                VALUES (?, ?, ?, 'COD', ?, 'PENDING')""", orderId, OrderEvents.orderCode(orderId),
                OrderEvents.CUSTOMER_ID, OrderEvents.TOTAL_AMOUNT);
        doReturn(0).when(repository).changeStatus(anyLong(), anyString(), anyInt(), anyString(), any());
    }

    private void assertRecordUnchanged() {
        Map<String, Object> row = jdbc.queryForMap("SELECT status, version, paid_at FROM payments WHERE order_id = ?",
                orderId);
        assertThat(row.get("status")).isEqualTo("PENDING");
        assertThat(((Number) row.get("version")).intValue()).isZero();
        assertThat(row.get("paid_at")).isNull();
    }

    @Test
    void applyReadsAndTriesExactlyThreeTimesThenThrowsPaymentConflictException() {
        CodOrderEvent event = new CodOrderEvent(UUID.randomUUID(), OrderEventType.COMPLETED, orderId,
                () -> new NewPayment(OrderEvents.orderCode(orderId), OrderEvents.CUSTOMER_ID, OrderEvents.TOTAL_AMOUNT),
                () -> Instant.parse("2026-12-09T04:20:00Z"));

        assertThatThrownBy(() -> service.apply(event)).isInstanceOf(PaymentConflictException.class)
                .hasMessageContaining(Long.toString(orderId));

        verify(repository, times(CodPaymentService.MAX_ROUNDS)).findByOrderId(orderId);
        verify(repository, times(CodPaymentService.MAX_ROUNDS)).changeStatus(anyLong(), anyString(), anyInt(),
                anyString(), any());
        verify(repository, times(0)).insertIfAbsent(anyLong(), anyString(), anyLong(), anyString(), anyLong(),
                anyString(), any());
        assertRecordUnchanged();
    }

    @Test
    void throughTheIdempotentProcessorTheEventIsNotMarkedProcessed() {
        OrderEvents.Builder completed = OrderEvents.event("OrderCompleted", orderId);

        assertThatThrownBy(() -> processor.process("order-events", completed.json(), handler))
                .isInstanceOf(PaymentConflictException.class);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM processed_events WHERE event_id = ?", Integer.class,
                completed.eventId())).isZero();
        assertRecordUnchanged();
    }
}
