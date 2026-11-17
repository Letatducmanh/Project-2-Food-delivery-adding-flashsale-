package vn.giaodoan.identity.auth;

import jakarta.validation.constraints.NotBlank;

/** Thân đăng xuất: token làm mới của đúng phiên (thiết bị) đang đăng xuất (contracts/identity-api.md mục 4). */
public record LogoutRequest(@NotBlank(message = "Token làm mới không được để trống") String refreshToken) {

    /** Che token làm mới gốc: Spring ghi log DEBUG đối tượng yêu cầu bằng {@code toString()}. */
    @Override
    public String toString() {
        return "LogoutRequest[refreshToken=***]";
    }
}
