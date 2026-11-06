# Hợp đồng token JWT giữa identity-service và API Gateway

identity-service (tính năng 002) **cấp** token; cổng (tính năng 001) **kiểm tra**. Hai bên phải khớp mục này.

## 1. Chữ ký

- Thuật toán: `RS256` (cổng chỉ chấp nhận thuật toán này).
- Khóa: cặp RSA, tối thiểu 2048 bit. identity-service giữ khóa bí mật; cổng chỉ giữ khóa công khai (PEM).
- Truyền khóa công khai cho cổng: biến môi trường `JWT_PUBLIC_KEY_LOCATION` (ví dụ `file:/run/secrets/jwt-public.pem`), ánh xạ vào `spring.security.oauth2.resourceserver.jwt.public-key-location`.
- Khóa dev sinh bằng `scripts/gen-dev-keys.ps1` vào `secrets/` (không vào Git). Khóa demo/triển khai phải khác khóa dev.

## 2. Claim

| Claim | Kiểu | Bắt buộc | Ý nghĩa |
|-------|------|----------|---------|
| `sub` | chuỗi số | có | Mã người dùng (`users.id`). Cổng đặt vào `X-User-Id`. |
| `roles` | mảng chuỗi | có (có thể rỗng) | Mã vai trò, tập con của `CUSTOMER`, `MERCHANT`, `ADMIN`. |
| `jti` | chuỗi | có | Mã token, dùng để đưa vào danh sách đăng xuất. |
| `iat` | số (giây epoch) | có | Thời điểm cấp, so với `auth:user-revoked:{userId}`. |
| `exp` | số (giây epoch) | có | Hết hạn; access token sống 15 phút. |

Token thiếu `sub`, `jti` hoặc `iat` bị coi là không hợp lệ (401).

## 3. Quy tắc kiểm tra của cổng

1. Chữ ký và `exp` hợp lệ (Spring Security).
2. `MGET auth:blacklist:{jti} auth:user-revoked:{sub}`.
3. Khóa `blacklist` tồn tại ⇒ 401.
4. Khóa `user-revoked` có giá trị `T` và `iat` ≤ `T` ⇒ 401. Token cấp sau `T` được qua.
5. Redis không trả lời ⇒ 503 (route cần đăng nhập).

## 4. Khóa Redis do identity-service ghi

| Khóa | Giá trị | TTL |
|------|---------|-----|
| `auth:blacklist:{jti}` | `"1"` | thời gian còn lại của access token |
| `auth:user-revoked:{userId}` | epoch giây lúc khóa | 15 phút (thời hạn access token) |
