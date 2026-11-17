package vn.giaodoan.identity.auth;

import jakarta.validation.constraints.NotBlank;

/** Thân làm mới: token làm mới nhận được lúc đăng nhập (contracts/identity-api.md mục 3). */
public record RefreshRequest(@NotBlank(message = "Token làm mới không được để trống") String refreshToken) {
}
