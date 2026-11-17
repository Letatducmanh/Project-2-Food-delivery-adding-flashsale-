package vn.giaodoan.identity.auth;

import jakarta.validation.constraints.NotBlank;

/** Thân làm mới: token làm mới nhận được lúc đăng nhập (contracts/identity-api.md mục 3). */
public record RefreshRequest(@NotBlank(message = "Token làm mới không được để trống") String refreshToken) {

    /** Che token làm mới gốc: Spring ghi log DEBUG đối tượng yêu cầu bằng {@code toString()}. */
    @Override
    public String toString() {
        return "RefreshRequest[refreshToken=***]";
    }
}
