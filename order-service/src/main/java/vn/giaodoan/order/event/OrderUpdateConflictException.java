package vn.giaodoan.order.event;

/**
 * Cập nhật đơn có điều kiện không đổi được dòng nào dù đơn vẫn ở trạng thái cũ, sau mọi lần thử (research.md D155): bên
 * khác liên tục đổi {@code version}. Là lỗi tạm thời: giao dịch rollback (không đánh dấu đã xử lý) và bộ xử lý lỗi của
 * Kafka thử lại thông điệp.
 */
public class OrderUpdateConflictException extends RuntimeException {

    public OrderUpdateConflictException(long orderId, int attempts) {
        super("Đơn " + orderId + " bị đổi liên tục, đã thử " + attempts + " lần");
    }
}
