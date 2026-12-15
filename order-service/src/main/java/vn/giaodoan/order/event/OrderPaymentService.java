package vn.giaodoan.order.event;

import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeParseException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.JsonNode;
import vn.giaodoan.event.consumer.EventEnvelope;
import vn.giaodoan.event.consumer.InvalidEventException;
import vn.giaodoan.order.order.OrderRepository;
import vn.giaodoan.order.order.OrderSystemTransitionService;
import vn.giaodoan.order.order.OrderSystemTransitionService.Outcome;
import vn.giaodoan.order.order.SystemAction;

/**
 * Nghiệp vụ nhận {@code payment-events} của order-service (tasks.md T044; research.md D155, D156; FR-160–FR-163,
 * FR-166). Mỗi sự kiện chạy trong giao dịch của {@code IdempotentEventProcessor} (đánh dấu {@code processed_events}
 * trước, rồi tới đây); gọi trực tiếp thì tự mở giao dịch.
 *
 * <ul>
 *   <li>{@code PaymentCompleted} (cần {@code paidAt} hợp lệ): đơn {@code PENDING_PAYMENT} sang
 *       {@code PENDING_CONFIRMATION}, đã trả, qua {@link OrderSystemTransitionService}.</li>
 *   <li>{@code PaymentFailed}: đơn {@code PENDING_PAYMENT} bị hủy, lý do {@code PAYMENT_FAILED}.</li>
 *   <li>Đơn đã sang trạng thái khác: bỏ qua, không đổi gì (không hồi sinh đơn đã hủy). Đơn không có: bỏ qua kèm
 *       {@code WARN}. {@code orderId} hoặc {@code paidAt} sai: {@link InvalidEventException} (thông điệp hỏng).</li>
 *   <li>Cập nhật không đổi được dòng vì {@code version} bị bên khác đổi: đọc lại và thử tối đa {@value #MAX_ATTEMPTS}
 *       lần, hết lần thì {@link OrderUpdateConflictException} (lỗi tạm thời).</li>
 *   <li>{@code PaymentRefunded}: chỉ đặt {@code payment_status = REFUNDED} nếu chưa; {@code status} và lịch sử giữ
 *       nguyên. Đơn không có: bỏ qua kèm {@code WARN}.</li>
 *   <li>Loại lạ: bỏ qua (vẫn được đánh dấu đã xử lý).</li>
 * </ul>
 */
@Service
public class OrderPaymentService {

    static final int MAX_ATTEMPTS = 3;
    static final String COMPLETED = "PaymentCompleted";
    static final String FAILED = "PaymentFailed";
    static final String REFUNDED = "PaymentRefunded";

    private static final Logger log = LoggerFactory.getLogger(OrderPaymentService.class);

    private final OrderSystemTransitionService transitions;
    private final OrderRepository orders;
    private final Clock clock;

    OrderPaymentService(OrderSystemTransitionService transitions, OrderRepository orders, Clock clock) {
        this.transitions = transitions;
        this.orders = orders;
        this.clock = clock;
    }

    @Transactional
    public void handle(EventEnvelope event) {
        switch (event.eventType()) {
            case COMPLETED -> apply(SystemAction.PAYMENT_COMPLETED, event, paidAt(event.payload()));
            case FAILED -> apply(SystemAction.PAYMENT_FAILED, event, null);
            case REFUNDED -> refunded(event);
            default -> log.debug("Bỏ qua sự kiện thanh toán chưa xử lý: eventId={}, eventType={}", event.eventId(),
                    event.eventType());
        }
    }

    private void apply(SystemAction action, EventEnvelope event, Instant paidAt) {
        long orderId = orderId(event.payload());
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            Outcome outcome = transitions.apply(action, orderId, paidAt);
            switch (outcome) {
                case APPLIED -> {
                    log.info("Đơn {}: {} đã áp dụng (eventId={})", orderId, event.eventType(), event.eventId());
                    return;
                }
                case SKIPPED -> {
                    log.info("Đơn {} không còn ở trạng thái chờ thanh toán, bỏ qua {} (eventId={})", orderId,
                            event.eventType(), event.eventId());
                    return;
                }
                case NOT_FOUND -> {
                    log.warn("Không có đơn {} cho {} (eventId={}), bỏ qua", orderId, event.eventType(),
                            event.eventId());
                    return;
                }
                case CONFLICT -> log.debug("Đơn {} bị đổi version, thử lại lần {}", orderId, attempt);
            }
        }
        throw new OrderUpdateConflictException(orderId, MAX_ATTEMPTS);
    }

    private void refunded(EventEnvelope event) {
        long orderId = orderId(event.payload());
        if (orders.markRefunded(orderId, clock.instant()) == 1) {
            log.info("Đơn {}: đã hoàn tiền (eventId={})", orderId, event.eventId());
        } else if (!orders.existsById(orderId)) {
            log.warn("Không có đơn {} cho {} (eventId={}), bỏ qua", orderId, event.eventType(), event.eventId());
        } else {
            log.debug("Đơn {} đã REFUNDED, bỏ qua (eventId={})", orderId, event.eventId());
        }
    }

    /** {@code orderId}: số nguyên dương (contracts/payment-events.md mục 3). */
    private static long orderId(JsonNode payload) {
        JsonNode node = payload.get("orderId");
        if (node == null || !node.isIntegralNumber() || !node.canConvertToLong() || node.asLong() <= 0) {
            throw new InvalidEventException("orderId phải là số nguyên dương");
        }
        return node.asLong();
    }

    /** {@code paidAt}: thời điểm ISO-8601 hợp lệ. */
    private static Instant paidAt(JsonNode payload) {
        JsonNode node = payload.get("paidAt");
        if (node == null || !node.isString() || node.asString().isBlank()) {
            throw new InvalidEventException("PaymentCompleted thiếu paidAt");
        }
        try {
            return Instant.parse(node.asString());
        } catch (DateTimeParseException e) {
            throw new InvalidEventException("paidAt không phải thời điểm ISO-8601: " + node.asString(), e);
        }
    }
}
