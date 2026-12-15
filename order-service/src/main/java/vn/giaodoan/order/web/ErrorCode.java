package vn.giaodoan.order.web;

/**
 * Mã lỗi trong trường {@code code} của thân lỗi (contracts/common.md mục 3). Mã HTTP do {@link ApiException} mang theo.
 */
public enum ErrorCode {
    /** 400: trường sai, JSON hỏng, {@code Idempotency-Key} sai hoặc thiếu, {@code page}/{@code size}/{@code status} sai. */
    VALIDATION_ERROR,
    /** 400: {@code paymentMethod = VNPAY} (chưa hỗ trợ ở 008). */
    PAYMENT_METHOD_NOT_SUPPORTED,
    /** 401: thiếu hoặc sai {@code X-User-Id} (chỉ gặp khi gọi thẳng, không qua Gateway). */
    UNAUTHENTICATED,
    /** 403: sai vai trò; chủ quán đọc hoặc đổi đơn của quán khác. */
    FORBIDDEN,
    /** 404: không có đơn; khách xem hoặc hủy đơn của khách khác; {@code {orderId}} không phải số. */
    ORDER_NOT_FOUND,
    /** 404: thêm vào giỏ món không có, chưa duyệt, bị gỡ, đã xóa, hoặc quán chưa duyệt. */
    DISH_NOT_FOUND,
    /** 404: {@code lineId} sai hoặc không có trong giỏ. */
    CART_LINE_NOT_FOUND,
    /** 404 do khung xử lý trả ra (đường không có). */
    NOT_FOUND,
    /** 405 do khung xử lý trả ra. */
    METHOD_NOT_ALLOWED,
    /** 409: thêm món của quán khác khi chưa xác nhận thay giỏ; {@code details.currentRestaurant}. */
    CART_RESTAURANT_CONFLICT,
    /** 409: thao tác tạo dòng thứ 31. */
    CART_FULL,
    /** 409: gộp dòng làm số lượng vượt 99. */
    CART_QUANTITY_EXCEEDED,
    /** 409: món hết món hoặc không còn bán; khi đặt hàng kèm {@code details.removedLines} và {@code details.cart}. */
    DISH_UNAVAILABLE,
    /** 409: quán chưa duyệt hoặc tạm ngưng. */
    RESTAURANT_NOT_ACCEPTING_ORDERS,
    /** 409: đặt hàng khi giỏ trống hoặc hết hạn. */
    CART_EMPTY,
    /** 409: tổng tính lại khác {@code expectedTotal}; {@code details.cart}. */
    PRICE_CHANGED,
    /** 409: cùng {@code Idempotency-Key}, yêu cầu trước chưa xong sau thời gian chờ. */
    ORDER_REQUEST_IN_PROGRESS,
    /** 409: cùng {@code Idempotency-Key} nhưng thân yêu cầu khác với lần đã tạo đơn (củng cố sau 011, việc 1). */
    IDEMPOTENCY_KEY_REUSED,
    /** 409: đổi trạng thái không hợp lệ (kể cả bên thua khi tranh nhau); {@code details.currentStatus}. */
    INVALID_STATUS_TRANSITION,
    /** 503: lời gọi {@code order-lookup} lỗi, hết giờ, mạch mở, bulkhead đầy. */
    RESTAURANT_SERVICE_UNAVAILABLE,
    /** 503: Redis lỗi khi thao tác giỏ hoặc đặt hàng. */
    CART_STORE_UNAVAILABLE,
    /** 503: quá 9999 đơn trong ngày. */
    ORDER_CODE_EXHAUSTED,
    /** 500: lỗi không dự kiến (kể cả {@code order-lookup} trả 4xx), thông báo chung. */
    INTERNAL_ERROR
}
