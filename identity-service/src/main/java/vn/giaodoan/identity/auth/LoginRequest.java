package vn.giaodoan.identity.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Thân đăng nhập. Không áp quy tắc mật khẩu của đăng ký (chỉ không rỗng): mật khẩu quá dài được xử lý ở
 * {@link LoginService}, không phải ở đây.
 */
public record LoginRequest(
        @NotBlank(message = "Email không được để trống") @Size(max = 255, message = "Email tối đa 255 ký tự") String email,
        @NotBlank(message = "Mật khẩu không được để trống") String password) {

    /** Che mật khẩu: Spring ghi log DEBUG đối tượng yêu cầu bằng {@code toString()}. */
    @Override
    public String toString() {
        return "LoginRequest[email=" + email + ", password=***]";
    }
}
