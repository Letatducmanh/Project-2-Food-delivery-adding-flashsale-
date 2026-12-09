package vn.giaodoan.payment.payment;

/** Thân trả về của hai đường khách (contracts/payment-api.md mục 2, 3); mỗi bản là một {@code record} để Jackson ghi theo tên trường. */
public sealed interface PaymentView permits PaymentPreparingResponse, PaymentLinkResponse, PaymentStatusResponse {
}
