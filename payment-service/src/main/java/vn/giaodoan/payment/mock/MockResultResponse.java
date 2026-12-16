package vn.giaodoan.payment.mock;

/**
 * Phản hồi {@code 200} của đường Mock (contracts/payment-api-delta.md mục 2): {@code outcome} lặp lại giá trị đã nhận;
 * {@code ipnRspCode} là {@code "00"} (xử lý xong lần này) hoặc {@code "02"} (giao dịch đã được xử lý trước đó). Không có
 * {@code paymentUrl}, {@code txnRef}, khóa ký hay tham số {@code vnp_*}.
 */
public record MockResultResponse(long orderId, String outcome, String ipnRspCode) {
}
