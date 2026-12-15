package vn.giaodoan.payment.gateway;

import java.time.Instant;

/**
 * Trạng thái giao dịch do cổng báo. {@code amount} tính bằng đồng (đã chia 100); các trường có thể {@code null} khi cổng
 * không trả.
 */
public record TransactionStatusResult(Status status, String responseCode, String transactionStatus,
        String transactionNo, String bankCode, Long amount, Instant payDate) {

    /**
     * {@code PAID}: đã trả; {@code PENDING}: chưa hoàn tất; {@code FAILED}: thất bại; {@code NOT_FOUND}: cổng không biết;
     * {@code UNKNOWN}: không xác định (Mock mặc định; đối soát coi như chưa có kết quả và KHÔNG đổi trạng thái).
     */
    public enum Status {
        PAID, PENDING, FAILED, NOT_FOUND, UNKNOWN
    }
}
