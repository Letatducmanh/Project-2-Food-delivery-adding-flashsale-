package vn.giaodoan.identity.auth;

import java.util.List;

/** Phản hồi đăng ký thành công (201). Không có token: người dùng đăng nhập ở bước riêng (FR-009). */
public record RegistrationResponse(Long id, String email, String fullName, List<String> roles) {
}
