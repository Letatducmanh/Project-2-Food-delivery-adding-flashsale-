package vn.giaodoan.order.order;

import java.time.Instant;

/** Một dòng của "Đơn của tôi" (contracts/order-api.md mục 2); {@code itemCount} = tổng số lượng các dòng món. */
public record OrderSummary(long id, String orderCode, String restaurantName, OrderStatus status,
        PaymentMethod paymentMethod, long totalAmount, long itemCount, Instant createdAt) {
}
