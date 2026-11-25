package vn.giaodoan.restaurant.web;

/**
 * Mã lỗi trong trường {@code code} của thân lỗi (contracts/restaurant-api.md mục 17). Mã HTTP do {@link ApiException}
 * mang theo vì cùng một mã có thể đi với mã HTTP khác nhau tùy ngữ cảnh.
 */
public enum ErrorCode {
    /** 400: dữ liệu sai theo trường ({@code errors[]}), JSON hoặc multipart hỏng. */
    VALIDATION_ERROR,
    /** 401: thiếu hoặc sai {@code X-User-Id} (chỉ gặp khi gọi trực tiếp không qua Gateway). */
    UNAUTHENTICATED,
    /** 403: sai vai trò (service tự kiểm lại sau Gateway). */
    FORBIDDEN,
    /** 404: không có nhà hàng (hoặc không thuộc người gọi, cùng thân lỗi). */
    RESTAURANT_NOT_FOUND,
    /** 404: không có giấy tờ (hoặc không thuộc người gọi, cùng thân lỗi). */
    DOCUMENT_NOT_FOUND,
    /** 404 do khung xử lý trả ra (đường không có). */
    NOT_FOUND,
    /** 405 do khung xử lý trả ra. */
    METHOD_NOT_ALLOWED,
    /** 415 do khung xử lý trả ra. */
    UNSUPPORTED_MEDIA_TYPE,
    /** 409: chủ quán đã có nhà hàng (mọi trạng thái). */
    RESTAURANT_ALREADY_EXISTS,
    /** 409: {@code version} gửi lên khác giá trị đang lưu, dữ liệu đã đổi. */
    STALE_VERSION,
    /** 409: hồ sơ hoặc giấy đã được xử lý. */
    ALREADY_PROCESSED,
    /** 409: hồ sơ đang chờ duyệt, không sửa được. */
    RESTAURANT_LOCKED,
    /** 409: giấy đã hợp lệ bị khóa khi hồ sơ bị từ chối. */
    DOCUMENT_LOCKED,
    /** 409: thao tác không hợp lệ ở trạng thái hiện tại của hồ sơ. */
    RESTAURANT_STATE_INVALID,
    /** 409: gửi lại khi còn giấy bị từ chối. */
    DOCUMENTS_REJECTED,
    /** 409: duyệt hồ sơ khi giấy bắt buộc chưa được duyệt. */
    DOCUMENTS_NOT_APPROVED,
    /** 413: tệp quá 10 MiB (kèm {@code errors[]}) hoặc cả yêu cầu quá 21 MiB (không có {@code errors[]}). */
    PAYLOAD_TOO_LARGE,
    /** 500: bản ghi giấy tờ còn nhưng tệp đã mất khỏi kho. */
    DOCUMENT_FILE_MISSING,
    /** 500: lỗi không dự kiến, thông báo chung. */
    INTERNAL_ERROR
}
