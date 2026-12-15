package vn.giaodoan.payment.event;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.event.consumer.EventEnvelope;
import vn.giaodoan.event.consumer.EventHandler;
import vn.giaodoan.event.consumer.InvalidEventException;
import vn.giaodoan.payment.payment.CodPaymentService;
import vn.giaodoan.payment.payment.CodPaymentService.CodOrderEvent;
import vn.giaodoan.payment.payment.CodPaymentService.NewPayment;
import vn.giaodoan.payment.payment.CodPaymentService.OrderEventType;
import vn.giaodoan.payment.payment.OrderCancelReason;
import vn.giaodoan.payment.payment.PaymentMethod;
import vn.giaodoan.payment.payment.VnpayPaymentService;
import vn.giaodoan.payment.payment.VnpayPaymentService.VnpayOrderEvent;

/**
 * Nghiệp vụ của payment-service cho một sự kiện {@code order-events} đã qua chống trùng (contracts/order-events.md mục 1,
 * 2; research.md D139):
 *
 * <ol>
 *   <li>{@code orderId} phải là số nguyên dương với mọi sự kiện;</li>
 *   <li>{@code OrderConfirmed}, {@code OrderDelivering}, loại lạ: không làm gì (A2);</li>
 *   <li>{@code paymentMethod} phải là {@code COD} hoặc {@code VNPAY};</li>
 *   <li>đơn COD: áp bảng quy tắc ở {@link CodPaymentService} (không đổi so với 010);</li>
 *   <li>đơn VNPAY: áp bảng quy tắc ở {@link VnpayPaymentService} (011, research.md D152).</li>
 * </ol>
 *
 * Dữ liệu sai ném {@link InvalidEventException}: cả giao dịch rollback và thông điệp vào topic thông điệp hỏng ngay.
 */
@Component
public class OrderEventHandler implements EventHandler {

    private static final Logger log = LoggerFactory.getLogger(OrderEventHandler.class);
    private static final int ORDER_CODE_MAX_LENGTH = 20;

    private final CodPaymentService payments;
    private final VnpayPaymentService vnpayPayments;

    public OrderEventHandler(CodPaymentService payments, VnpayPaymentService vnpayPayments) {
        this.payments = payments;
        this.vnpayPayments = vnpayPayments;
    }

    @Override
    public void handle(EventEnvelope event) {
        JsonNode payload = event.payload();
        long orderId = positiveLong(payload, "orderId");
        Optional<OrderEventType> type = OrderEventType.of(event.eventType());
        if (type.isEmpty()) {
            log.debug("Bỏ qua {} của đơn {} (eventId {}): payment-service không xử lý loại này", event.eventType(),
                    orderId, event.eventId());
            return;
        }
        PaymentMethod method = paymentMethod(payload);
        if (method == PaymentMethod.VNPAY) {
            OrderCancelReason cancelReason = type.get() == OrderEventType.CANCELLED ? cancelReason(payload) : null;
            vnpayPayments.apply(new VnpayOrderEvent(event.eventId(), type.get(), orderId, () -> newPayment(payload),
                    () -> paymentDeadline(payload), cancelReason));
            return;
        }
        payments.apply(new CodOrderEvent(event.eventId(), type.get(), orderId, () -> newPayment(payload),
                () -> occurredAt(payload)));
    }

    private static NewPayment newPayment(JsonNode payload) {
        JsonNode code = payload.get("orderCode");
        if (code == null || !code.isString() || code.asString().isBlank()
                || code.asString().length() > ORDER_CODE_MAX_LENGTH) {
            throw new InvalidEventException("orderCode thiếu, rỗng hoặc dài quá " + ORDER_CODE_MAX_LENGTH + " ký tự");
        }
        return new NewPayment(code.asString(), positiveLong(payload, "customerId"),
                positiveLong(payload, "totalAmount"));
    }

    /** {@code paymentDeadline} bắt buộc với đơn VNPAY khi tạo bản ghi (research.md D152): thiếu, null hoặc sai dạng là hỏng. */
    private static Instant paymentDeadline(JsonNode payload) {
        JsonNode node = payload.get("paymentDeadline");
        if (node == null || !node.isString()) {
            throw new InvalidEventException("Đơn VNPAY thiếu paymentDeadline");
        }
        try {
            return OffsetDateTime.parse(node.asString()).toInstant();
        } catch (DateTimeParseException e) {
            throw new InvalidEventException("paymentDeadline không phải thời điểm ISO-8601: " + node.asString(), e);
        }
    }

    private static OrderCancelReason cancelReason(JsonNode payload) {
        JsonNode node = payload.get("cancelReason");
        if (node == null || !node.isString()) {
            throw new InvalidEventException("OrderCancelled của đơn VNPAY thiếu cancelReason");
        }
        try {
            return OrderCancelReason.valueOf(node.asString());
        } catch (IllegalArgumentException e) {
            throw new InvalidEventException("cancelReason lạ: " + node.asString(), e);
        }
    }

    private static Instant occurredAt(JsonNode payload) {
        JsonNode node = payload.get("occurredAt");
        if (node == null || !node.isString()) {
            throw new InvalidEventException("Thiếu occurredAt");
        }
        try {
            return OffsetDateTime.parse(node.asString()).toInstant();
        } catch (DateTimeParseException e) {
            throw new InvalidEventException("occurredAt không phải thời điểm ISO-8601: " + node.asString(), e);
        }
    }

    private static PaymentMethod paymentMethod(JsonNode payload) {
        JsonNode node = payload.get("paymentMethod");
        if (node == null || !node.isString()) {
            throw new InvalidEventException("Thiếu paymentMethod");
        }
        try {
            return PaymentMethod.valueOf(node.asString());
        } catch (IllegalArgumentException e) {
            throw new InvalidEventException("paymentMethod lạ: " + node.asString(), e);
        }
    }

    private static long positiveLong(JsonNode payload, String field) {
        JsonNode node = payload.get(field);
        if (node == null || !node.isIntegralNumber() || !node.canConvertToLong() || node.asLong() <= 0) {
            throw new InvalidEventException(field + " thiếu hoặc không phải số nguyên dương");
        }
        return node.asLong();
    }
}
