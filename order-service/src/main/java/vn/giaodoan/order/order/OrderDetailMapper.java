package vn.giaodoan.order.order;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.springframework.stereotype.Component;

/** Dựng {@link OrderDetail} từ đơn, các dòng món và dòng thời gian (đọc từ database). */
@Component
public class OrderDetailMapper {

    private final OrderItemRepository items;
    private final OrderStatusHistoryRepository history;
    private final Clock clock;

    OrderDetailMapper(OrderItemRepository items, OrderStatusHistoryRepository history, Clock clock) {
        this.items = items;
        this.history = history;
        this.clock = clock;
    }

    public OrderDetail toDetail(Order order) {
        return new OrderDetail(order.getId(), order.getOrderCode(), order.getStatus(), order.getPaymentMethod(),
                order.getPaymentStatus(),
                new OrderDetail.Restaurant(order.getRestaurantId(), order.getRestaurantName()),
                new OrderDetail.Recipient(order.getRecipientName(), order.getRecipientPhone()),
                new OrderDetail.Delivery(order.getDeliveryStreet(), order.getDeliveryWard(),
                        order.getDeliveryProvince(), order.getDeliveryNote()),
                items.findByOrderIdOrderByIdAsc(order.getId()).stream()
                        .map(item -> new OrderDetail.Item(item.getDishId(), item.getDishName(),
                                item.getDishImageUrl(), item.getUnitPrice(), item.getQuantity(), item.getNote(),
                                item.getLineTotal()))
                        .toList(),
                order.getSubtotal(), order.getShippingFee(), order.getDiscountAmount(), order.getTotalAmount(),
                order.getConfirmDeadline(), remainingSeconds(order), order.getCancelReason(), order.getCancelNote(),
                order.getCreatedAt(), order.getConfirmedAt(), order.getPreparingAt(), order.getDeliveringAt(),
                order.getCompletedAt(), order.getCancelledAt(),
                history.findByOrderIdOrderByCreatedAtAscIdAsc(order.getId()).stream()
                        .map(entry -> new OrderDetail.TimelineEntry(entry.getFromStatus(), entry.getToStatus(),
                                entry.getActorType(), entry.getNote(), entry.getCreatedAt()))
                        .toList());
    }

    /** Giây còn lại tới hạn quán xác nhận, tối thiểu 0; {@code null} khi đơn không chờ xác nhận. */
    public Long remainingSeconds(Order order) {
        if (order.getStatus() != OrderStatus.PENDING_CONFIRMATION || order.getConfirmDeadline() == null) {
            return null;
        }
        Instant now = clock.instant();
        return Math.max(0, Duration.between(now, order.getConfirmDeadline()).getSeconds());
    }
}
