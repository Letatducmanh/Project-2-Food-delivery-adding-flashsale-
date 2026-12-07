package vn.giaodoan.order.order;

/**
 * Thân {@code POST /orders} đã chuẩn hóa (contracts/order-api.md mục 1): khoảng trắng hai đầu đã bỏ, số điện thoại đã
 * bỏ khoảng trắng và dấu chấm, chỉ dẫn giao rỗng thành {@code null}.
 */
public record PlaceOrderRequest(PaymentMethod paymentMethod, long expectedTotal, String recipientName,
        String recipientPhone, String deliveryStreet, String deliveryWard, String deliveryProvince,
        String deliveryNote) {

    public Order.Delivery delivery() {
        return new Order.Delivery(recipientName, recipientPhone, deliveryStreet, deliveryWard, deliveryProvince,
                deliveryNote);
    }
}
