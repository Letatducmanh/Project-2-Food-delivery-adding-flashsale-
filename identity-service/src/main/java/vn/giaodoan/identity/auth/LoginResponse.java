package vn.giaodoan.identity.auth;

import java.util.List;

/**
 * Phản hồi đăng nhập thành công (contracts/identity-api.md mục 2). {@code refreshToken} là token gốc, chỉ xuất
 * hiện một lần ở đây.
 */
public record LoginResponse(
        String accessToken,
        String tokenType,
        long expiresIn,
        String refreshToken,
        long refreshExpiresIn,
        UserSummary user) {

    public record UserSummary(Long id, String email, String fullName, List<String> roles) {
    }
}
