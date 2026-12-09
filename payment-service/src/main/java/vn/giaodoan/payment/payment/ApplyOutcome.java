package vn.giaodoan.payment.payment;

/** Kết quả của {@link PaymentResultService#apply} (research.md D151). */
public enum ApplyOutcome {
    /** Đã ghi nhận kết quả (kể cả thất bại bị bỏ qua vì thanh toán đã {@code PAID}). */
    APPLIED,
    /** Giao dịch không còn {@code PENDING}: kết quả đã được xử lý trước đó. */
    DUPLICATE,
    /** Thành công của một giao dịch khác khi thanh toán đã có giao dịch thành công (FR-219): không đổi gì. */
    SECOND_SUCCESS
}
