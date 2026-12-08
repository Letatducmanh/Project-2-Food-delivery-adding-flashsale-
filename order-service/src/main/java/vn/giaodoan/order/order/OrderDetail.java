package vn.giaodoan.order.order;

import java.time.Instant;
import java.util.List;

/**
 * Chi tiết đơn dùng chung cho khách và quán (contracts/common.md mục 6). {@code confirmRemainingSeconds} =
 * {@code max(0, confirmDeadline − bây giờ)} khi {@code PENDING_CONFIRMATION}, ngược lại {@code null}. Dòng thời gian
 * không có mã người làm.
 */
public record OrderDetail(long id, String orderCode, OrderStatus status, PaymentMethod paymentMethod,
        PaymentStatus paymentStatus, Restaurant restaurant, Recipient recipient, Delivery delivery, List<Item> items,
        long subtotal, long shippingFee, long discountAmount, long totalAmount, Instant confirmDeadline,
        Long confirmRemainingSeconds, CancelReason cancelReason, String cancelNote, Instant createdAt,
        Instant confirmedAt, Instant preparingAt, Instant deliveringAt, Instant completedAt, Instant cancelledAt,
        List<TimelineEntry> timeline) {

    public OrderDetail {
        items = List.copyOf(items);
        timeline = List.copyOf(timeline);
    }

    public record Restaurant(long id, String name) {
    }

    public record Recipient(String name, String phone) {
    }

    public record Delivery(String street, String ward, String province, String note) {
    }

    public record Item(long dishId, String name, String imageUrl, long unitPrice, int quantity, String note,
            long lineTotal) {
    }

    public record TimelineEntry(OrderStatus fromStatus, OrderStatus toStatus, ActorType actorType, String note,
            Instant at) {
    }
}
