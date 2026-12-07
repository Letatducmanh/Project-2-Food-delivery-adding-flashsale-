package vn.giaodoan.order.cart;

/** Một dòng của giỏ như lưu trong Redis: món, ghi chú đã chuẩn hóa ({@code null} = không có), số lượng. */
public record CartLine(long dishId, String note, int quantity) {

    public String lineId() {
        return LineId.encode(dishId, note);
    }

    public LineId.Key key() {
        return new LineId.Key(dishId, note);
    }
}
