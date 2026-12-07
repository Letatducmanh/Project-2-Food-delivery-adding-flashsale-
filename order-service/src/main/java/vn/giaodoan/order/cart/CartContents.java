package vn.giaodoan.order.cart;

import java.time.Instant;
import java.util.List;

/**
 * Giỏ đọc từ Redis: mã quán ({@code null} khi giỏ trống), các dòng (xếp theo mã món rồi ghi chú, dòng không ghi chú
 * trước) và lúc hết hạn ({@code null} khi giỏ trống).
 */
public record CartContents(Long restaurantId, List<CartLine> lines, Instant expiresAt) {

    static final CartContents EMPTY = new CartContents(null, List.of(), null);

    public CartContents {
        lines = List.copyOf(lines);
    }

    public boolean isEmpty() {
        return lines.isEmpty();
    }
}
