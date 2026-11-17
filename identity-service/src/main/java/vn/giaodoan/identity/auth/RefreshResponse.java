package vn.giaodoan.identity.auth;

/**
 * Phản hồi làm mới thành công. Không có trường refresh token: token làm mới không xoay vòng, bản cũ dùng tiếp tới
 * khi hết hạn hoặc bị thu hồi.
 */
public record RefreshResponse(String accessToken, String tokenType, long expiresIn) {

    /** Che token truy cập: Spring ghi log DEBUG đối tượng phản hồi bằng {@code toString()}. */
    @Override
    public String toString() {
        return "RefreshResponse[accessToken=***, tokenType=" + tokenType + ", expiresIn=" + expiresIn + "]";
    }
}
