package vn.giaodoan.payment.web;

/**
 * Mã lỗi trong trường {@code code} của thân lỗi (contracts/payment-api.md mục 1). Mã HTTP do {@link ApiException} mang theo.
 */
public enum ErrorCode {
    /** 400: {@code orderId} không phải số nguyên dương; 415: sai {@code Content-Type} (giữ mã HTTP 415). */
    VALIDATION_ERROR,
    /** 401: thiếu hoặc sai {@code X-User-Id} (chỉ gặp khi gọi thẳng, không qua Gateway). */
    UNAUTHENTICATED,
    /** 403: sai vai trò. */
    FORBIDDEN,
    /** 404: thanh toán của đơn thuộc khách khác. */
    PAYMENT_NOT_FOUND,
    /** 404 do khung xử lý trả ra (đường không có). */
    NOT_FOUND,
    /** 405 do khung xử lý trả ra. */
    METHOD_NOT_ALLOWED,
    /** 404: lệnh hoàn không tồn tại (đường quản trị chạy lại hoàn tiền). */
    REFUND_NOT_FOUND,
    /** 409: chỉ lệnh hoàn {@code FAILED} mới chạy lại được; {@code details.currentStatus}. */
    REFUND_NOT_FAILED,
    /** 409: lấy liên kết cho đơn COD. */
    PAYMENT_NOT_ONLINE,
    /** 409: {@code payments} không còn {@code PENDING}; {@code details.currentStatus}. */
    PAYMENT_NOT_PENDING,
    /** 409: {@code now >= payment_deadline} (hoặc bản ghi {@code PENDING} không có hạn); {@code details.paymentDeadline}. */
    PAYMENT_EXPIRED,
    /** 503: chưa đặt {@code VNPAY_HASH_SECRET} (hoặc {@code VNPAY_TMN_CODE} khi dùng VNPay thật). */
    PAYMENT_NOT_CONFIGURED,
    /** 500: lỗi không dự kiến, thông báo chung. */
    INTERNAL_ERROR
}
