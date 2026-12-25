package vn.giaodoan.order.flashsale;

/**
 * Lỗi khác khi xử lý {@code FlashSaleReserved}: thử tối đa {@code app.consumer.retry.max-attempts} lần rồi vào topic thông
 * điệp hỏng (tính năng 015, research.md D230). Đã làm sạch như {@link FlashSaleDependencyUnavailableException}.
 */
public class FlashSaleEventFailedException extends RuntimeException {

    public FlashSaleEventFailedException(String message) {
        super(message);
    }
}
