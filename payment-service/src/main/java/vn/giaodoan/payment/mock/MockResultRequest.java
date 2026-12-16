package vn.giaodoan.payment.mock;

/**
 * Thân của {@code POST /payments/orders/{orderId}/mock-result} (contracts/payment-api-delta.md mục 2): chỉ một trường
 * {@code outcome}, bắt buộc, {@code "SUCCESS"} hoặc {@code "FAILED"}. Không nhận mã giao dịch hay tham số {@code vnp_*}.
 */
public record MockResultRequest(String outcome) {

    public static final String SUCCESS = "SUCCESS";
    public static final String FAILED = "FAILED";

    /** {@code outcome} có phải đúng một trong hai giá trị cho phép (phân biệt hoa thường). */
    public boolean isValid() {
        return SUCCESS.equals(outcome) || FAILED.equals(outcome);
    }

    public boolean isSuccess() {
        return SUCCESS.equals(outcome);
    }
}
