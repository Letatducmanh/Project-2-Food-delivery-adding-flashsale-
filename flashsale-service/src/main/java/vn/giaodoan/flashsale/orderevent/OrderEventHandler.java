package vn.giaodoan.flashsale.orderevent;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import vn.giaodoan.event.consumer.EventEnvelope;
import vn.giaodoan.event.consumer.EventHandler;
import vn.giaodoan.event.consumer.InvalidEventException;
import vn.giaodoan.flashsale.release.ReservationReleaser;

/**
 * Nghiệp vụ của {@code order-events} ở flashsale-service (tính năng 015; research.md D233;
 * contracts/order-events-delta.md). Chỉ đơn {@code FLASH_SALE} tác động tới lượt giữ; {@code OrderCancelled} hoàn kho qua
 * {@link ReservationReleaser}. Giờ có đơn, giờ hoàn tất và giờ hoàn kho là giờ service xử lý. Thiếu hoặc sai trường bắt
 * buộc là {@link InvalidEventException}; thông báo chỉ nêu tên trường, không nêu giá trị (FR-403). Không tìm thấy lượt giữ
 * hay mã đơn khác đều không phải lỗi.
 */
@Component
public class OrderEventHandler implements EventHandler {

    private static final Logger log = LoggerFactory.getLogger(OrderEventHandler.class);

    private static final String CREATED = "OrderCreated";
    private static final String COMPLETED = "OrderCompleted";
    private static final String CANCELLED = "OrderCancelled";

    /** Năm lý do hủy của order-service (008, 011). */
    private static final Set<String> CANCEL_REASONS = Set.of("CUSTOMER_CANCELLED", "RESTAURANT_REJECTED",
            "PAYMENT_FAILED", "PAYMENT_TIMEOUT", "CONFIRMATION_TIMEOUT");

    private final ReservationTransitions transitions;
    private final ReservationReleaser releaser;
    private final Clock clock;

    public OrderEventHandler(ReservationTransitions transitions, ReservationReleaser releaser, Clock clock) {
        this.transitions = transitions;
        this.releaser = releaser;
        this.clock = clock;
    }

    @Override
    public void handle(EventEnvelope event) {
        JsonNode payload = event.payload();
        String orderType = text(payload, "orderType");
        if ("NORMAL".equals(orderType)) {
            return;
        }
        if (!"FLASH_SALE".equals(orderType)) {
            throw invalid("orderType");
        }
        String type = event.eventType();
        if (!CREATED.equals(type) && !COMPLETED.equals(type) && !CANCELLED.equals(type)) {
            return;
        }
        long orderId = orderId(payload);
        UUID reservationId = reservationId(payload);
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        if (CANCELLED.equals(type)) {
            String cancelReason = text(payload, "cancelReason");
            // Set.of không nhận null khi tra cứu
            if (cancelReason == null || !CANCEL_REASONS.contains(cancelReason)) {
                throw invalid("cancelReason");
            }
            // Hoàn kho tự ghi cảnh báo khi không đổi được gì (D234)
            releaser.releaseForCancelledOrder(reservationId, orderId, cancelReason, now);
            return;
        }
        boolean changed = CREATED.equals(type) ? transitions.toOrdered(reservationId, orderId, now)
                : transitions.toCompleted(reservationId, orderId, now);
        if (!changed) {
            explainNoChange(type, reservationId, orderId);
        }
    }

    /** Bảng ghi nhật ký của D233: sự kiện nhận lại cho đúng đơn thì im lặng, mọi tình trạng khác thì cảnh báo. */
    private void explainNoChange(String type, UUID reservationId, long orderId) {
        Optional<ReservationTransitions.Current> current = transitions.current(reservationId);
        if (current.isEmpty()) {
            log.warn("Không có lượt giữ của sự kiện đơn: reservationId={}, orderId={}, eventType={}", reservationId,
                    orderId, type);
            return;
        }
        String status = current.get().status();
        Long storedOrderId = current.get().orderId();
        boolean alreadyApplied = storedOrderId != null && storedOrderId == orderId
                && ("ORDERED".equals(status) || "COMPLETED".equals(status));
        if (!alreadyApplied) {
            log.warn("Không chuyển được lượt giữ: reservationId={}, trạng thái={}, mã đơn đang gắn={}, "
                    + "mã đơn của sự kiện={}, eventType={}", reservationId, status, storedOrderId, orderId, type);
        }
    }

    private static String text(JsonNode payload, String field) {
        JsonNode node = payload.get(field);
        return node != null && node.isString() ? node.asString() : null;
    }

    private static long orderId(JsonNode payload) {
        JsonNode node = payload.get("orderId");
        if (node == null || !node.isIntegralNumber() || !node.canConvertToLong() || node.asLong() <= 0) {
            throw invalid("orderId");
        }
        return node.asLong();
    }

    private static UUID reservationId(JsonNode payload) {
        String value = text(payload, "reservationId");
        if (value != null) {
            try {
                UUID id = UUID.fromString(value);
                // UUID.fromString chấp nhận dạng rút gọn như "1-1-1-1-1"; chỉ nhận dạng chuẩn
                if (id.toString().equalsIgnoreCase(value)) {
                    return id;
                }
            } catch (IllegalArgumentException notAUuid) {
                // rơi xuống lỗi chung: thông báo không nêu giá trị
            }
        }
        throw invalid("reservationId");
    }

    private static InvalidEventException invalid(String field) {
        return new InvalidEventException("Thiếu hoặc sai " + field);
    }
}
