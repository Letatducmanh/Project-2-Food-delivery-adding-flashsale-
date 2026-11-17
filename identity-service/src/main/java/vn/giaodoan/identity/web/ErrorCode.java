package vn.giaodoan.identity.web;

/**
 * Mã lỗi trong trường {@code code} của thân lỗi (contracts/identity-api.md mục 5). Mã HTTP do {@link ApiException}
 * mang theo vì cùng một mã có thể đi với mã HTTP khác nhau (ví dụ {@code INVALID_REFRESH_TOKEN} là 401 khi làm mới
 * và 400 khi đăng xuất).
 */
public enum ErrorCode {
    VALIDATION_ERROR,
    CONFLICT,
    INVALID_CREDENTIALS,
    INVALID_REFRESH_TOKEN,
    ACCOUNT_LOCKED,
    SERVICE_UNAVAILABLE,
    INTERNAL_ERROR,
    /** Ngoài danh sách của T024: hợp đồng chưa đặt mã cho 404, 405, 415 do khung xử lý trả ra. */
    NOT_FOUND,
    METHOD_NOT_ALLOWED,
    UNSUPPORTED_MEDIA_TYPE
}
