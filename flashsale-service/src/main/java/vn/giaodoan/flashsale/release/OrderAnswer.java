package vn.giaodoan.flashsale.release;

/**
 * Câu trả lời của order-service cho một lượt giữ (tính năng 015, research.md D236; FR-206).
 *
 * @param state        kết luận
 * @param orderId      mã đơn khi có đơn, ngược lại {@code 0}
 * @param cancelReason lý do hủy khi {@code state = CANCELLED}, ngược lại {@code null}
 */
public record OrderAnswer(State state, long orderId, String cancelReason) {

    public enum State {
        /** Không trả lời được: không được đổi gì. */
        UNKNOWN,
        /** order-service nói rõ lượt giữ này không có đơn. */
        NOT_FOUND,
        /** Có đơn chưa hủy, chưa hoàn tất. */
        ACTIVE,
        COMPLETED,
        CANCELLED
    }

    public static final OrderAnswer UNKNOWN = new OrderAnswer(State.UNKNOWN, 0, null);
    public static final OrderAnswer NOT_FOUND = new OrderAnswer(State.NOT_FOUND, 0, null);
}
