package vn.giaodoan.order.order;

import java.time.Instant;

/**
 * Một dòng của danh sách đơn của quán (contracts/merchant-order-api.md mục 1–2). Hai trường hạn chỉ có giá trị với đơn
 * {@code PENDING_CONFIRMATION}; {@code confirmRemainingSeconds} tối thiểu 0 (008 không tự hủy, FR-046).
 */
public record MerchantOrderSummary(long id, String orderCode, OrderStatus status, long totalAmount,
        PaymentMethod paymentMethod, long itemCount, String recipientName, Instant createdAt, Instant confirmDeadline,
        Long confirmRemainingSeconds) {
}
