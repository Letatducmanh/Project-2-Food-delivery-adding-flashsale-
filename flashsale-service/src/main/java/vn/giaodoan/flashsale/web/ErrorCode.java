package vn.giaodoan.flashsale.web;

/**
 * Mã lỗi trong trường {@code code} của thân lỗi (013 contracts/common.md mục 3; đường mua: 014
 * contracts/purchase-api.md). Mã HTTP do {@link ApiException} mang theo.
 * Tập mã này khớp đúng bảng của hợp đồng; thêm hay bớt mã phải sửa hợp đồng và {@code ErrorEnvelopeTest}.
 */
public enum ErrorCode {
    /** 400 (và 415 sai {@code Content-Type}): trường sai, JSON hỏng, số vượt phạm vi, {@code page}/{@code size}/{@code status} sai. */
    VALIDATION_ERROR,
    /** 401: thiếu hoặc sai {@code X-User-Id} ở đường đòi vai trò (chỉ gặp khi gọi thẳng, không qua Gateway). */
    UNAUTHENTICATED,
    /** 403: sai vai trò. */
    FORBIDDEN,
    /** 404: không có phiên (kể cả {@code {sessionId}} không phải số). */
    SESSION_NOT_FOUND,
    /** 404: không có đăng ký (kể cả {@code {itemId}} không phải số). */
    ITEM_NOT_FOUND,
    /** 404: đăng ký món không hợp lệ (món không có, của quán khác, chưa duyệt, đã xóa, quán chưa duyệt): một thông điệp chung. */
    DISH_NOT_FOUND,
    /** 404 do khung xử lý trả ra (đường không có). */
    NOT_FOUND,
    /** 405 do khung xử lý trả ra (kể cả phương thức khác {@code GET}/{@code HEAD} ở {@code /sessions}). */
    METHOD_NOT_ALLOWED,
    /** 409: khung giờ chồng một phiên chưa hủy; {@code details.overlapping}. */
    SESSION_OVERLAP,
    /** 409: sửa, hủy, đăng ký, duyệt hoặc từ chối khi phiên không còn {@code SCHEDULED}; {@code details.currentStatus}. */
    SESSION_NOT_SCHEDULED,
    /** 409: {@code version} của yêu cầu đã cũ, hoặc phiên vừa bị đổi bởi Admin khác hoặc bộ lập lịch. */
    VERSION_CONFLICT,
    /** 409: món đã có đăng ký trong phiên (mọi trạng thái, kể cả {@code REJECTED}). */
    ITEM_ALREADY_REGISTERED,
    /** 409: duyệt hoặc từ chối đăng ký không còn {@code PENDING}; {@code details.currentStatus}. */
    ITEM_ALREADY_REVIEWED,
    /** 503: lời gọi {@code order-lookup} lỗi, hết giờ, mạch mở, bulkhead đầy (chỉ đường đăng ký). */
    RESTAURANT_SERVICE_UNAVAILABLE,
    /** 500: lỗi không dự kiến (kể cả {@code order-lookup} trả 4xx), thông báo chung. */
    INTERNAL_ERROR,
    /** 409 (mua): phiên chưa mở. */
    SESSION_NOT_STARTED,
    /** 409 (mua): phiên đã kết thúc hoặc đã hủy. */
    SESSION_ENDED,
    /** 409 (mua): suất bán đã bị gỡ hoặc không còn được duyệt. */
    ITEM_WITHDRAWN,
    /** 409 (mua): số lượng vượt số suất tối đa mỗi khách. */
    LIMIT_EXCEEDED,
    /** 409 (mua): khách đã giữ suất này; {@code details.reservationId}, {@code details.expiresAt} của chính khách. */
    ALREADY_RESERVED,
    /** 409 (mua): không còn đủ suất. */
    SOLD_OUT,
    /** 503 (mua): quá số yêu cầu mua xử lý đồng thời (Bulkhead, tính năng 014 Phase P2). */
    PURCHASE_BUSY,
    /** 503 (mua): chưa xác định được kết quả giữ suất, khách thử lại. */
    RESERVATION_UNAVAILABLE
}
