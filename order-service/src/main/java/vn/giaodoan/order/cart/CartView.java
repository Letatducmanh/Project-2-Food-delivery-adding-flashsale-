package vn.giaodoan.order.cart;

import java.time.Instant;
import java.util.List;

/**
 * Giỏ trả cho khách (contracts/cart-api.md mục 1): giá, tên, tình trạng lấy mới từ restaurant-service mỗi lần. Dòng không
 * còn bán có {@code available = false}, {@code unitPrice} và {@code lineTotal} {@code null}, không tính vào
 * {@code subtotal}. {@code total} là số giao diện gửi lại làm {@code expectedTotal} khi đặt hàng.
 */
public record CartView(Restaurant restaurant, List<Item> items, int lineCount, long subtotal, long shippingFee,
        long total, Instant expiresAt) {

    public static final CartView EMPTY = new CartView(null, List.of(), 0, 0, 0, 0, null);

    public CartView {
        items = List.copyOf(items);
    }

    /** Quán của giỏ; {@code acceptingOrders} = quán {@code APPROVED} và {@code OPEN}. */
    public record Restaurant(long id, String name, boolean acceptingOrders, long deliveryFee) {
    }

    /** Một dòng; {@code name} và {@code imageUrl} {@code null} khi món không còn tìm thấy. */
    public record Item(String lineId, long dishId, String name, String imageUrl, String note, int quantity,
            Long unitPrice, Long lineTotal, boolean available) {
    }
}
