package vn.giaodoan.flashsale.reservation;

/**
 * Thân {@code POST /reservations} đã kiểm và chuẩn hóa (tính năng 014, contracts/purchase-api.md mục 2): khoảng trắng hai
 * đầu đã bỏ, số điện thoại đã bỏ khoảng trắng và dấu chấm, chỉ dẫn giao rỗng thành {@code null}. Tên trường giao hàng
 * trùng {@code PlaceOrderRequest} của 008.
 */
public record PurchaseRequest(long itemId, int quantity, String recipientName, String recipientPhone,
        String deliveryStreet, String deliveryWard, String deliveryProvince, String deliveryNote) {

    /** Không in dữ liệu cá nhân: record mặc định sẽ in tên, số điện thoại, địa chỉ nếu lỡ đưa vào nhật ký (FR-113). */
    @Override
    public String toString() {
        return "PurchaseRequest[itemId=" + itemId + ", quantity=" + quantity + "]";
    }
}
