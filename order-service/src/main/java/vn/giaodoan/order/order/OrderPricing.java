package vn.giaodoan.order.order;

import java.util.ArrayList;
import java.util.List;

/**
 * Tính tiền (FR-025), lớp thuần: thành tiền dòng = đơn giá × số lượng; tạm tính = Σ thành tiền; phí giao = phí hiện tại
 * của quán; giảm giá = 0 (008 không có mã giảm giá); tổng = tạm tính + phí giao. Tiền là {@code long} đồng; tràn số là
 * lỗi ({@link ArithmeticException}), không bao giờ ra số sai. Giỏ hàng dùng {@link #lineTotal} và {@link #total} cho cùng
 * công thức.
 */
public record OrderPricing(List<Long> lineTotals, long subtotal, long shippingFee, long discount, long total) {

    /** Một dòng cần tính: đơn giá ({@code > 0}) và số lượng (1–99). */
    public record Line(long unitPrice, int quantity) {
    }

    public OrderPricing {
        lineTotals = List.copyOf(lineTotals);
    }

    public static long lineTotal(long unitPrice, int quantity) {
        return Math.multiplyExact(unitPrice, (long) quantity);
    }

    /** Tổng phải trả: tạm tính cộng phí giao (giảm giá luôn 0 ở 008). */
    public static long total(long subtotal, long shippingFee) {
        return Math.addExact(subtotal, shippingFee);
    }

    /**
     * Tiền của một đơn. Đơn phải có ít nhất một dòng (tạm tính {@code > 0}, khớp {@code ck_orders_amounts}).
     *
     * @throws IllegalArgumentException không có dòng, đơn giá {@code <= 0}, số lượng ngoài 1–99, phí giao âm
     */
    public static OrderPricing of(List<Line> lines, long shippingFee) {
        if (lines.isEmpty()) {
            throw new IllegalArgumentException("Đơn phải có ít nhất một món");
        }
        if (shippingFee < 0) {
            throw new IllegalArgumentException("Phí giao không được âm");
        }
        List<Long> lineTotals = new ArrayList<>(lines.size());
        long subtotal = 0;
        for (Line line : lines) {
            if (line.unitPrice() <= 0 || line.quantity() < 1 || line.quantity() > 99) {
                throw new IllegalArgumentException("Dòng món không hợp lệ");
            }
            long lineTotal = lineTotal(line.unitPrice(), line.quantity());
            lineTotals.add(lineTotal);
            subtotal = Math.addExact(subtotal, lineTotal);
        }
        return new OrderPricing(lineTotals, subtotal, shippingFee, 0, total(subtotal, shippingFee));
    }
}
