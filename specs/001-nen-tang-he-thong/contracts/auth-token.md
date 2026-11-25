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

**Bổ sung ở tính năng 004:** token có payload bị sửa (ví dụ đổi claim `roles` thành `["ADMIN"]`) mà giữ nguyên header và chữ ký thì bị từ chối `401` ở bước 1, vì chữ ký không còn khớp với payload. Vai trò chỉ được tin khi chữ ký hợp lệ; Gateway luôn xóa `X-User-Id`, `X-User-Roles` do người gọi gửi rồi đặt lại từ token đã xác thực (xem `specs/004-nha-hang/contracts/gateway-delta.md` mục 0 và mục 4, test `JwtAuthenticationTest`).

## 4. Khóa Redis do identity-service ghi

| Khóa | Giá trị | TTL |
|------|---------|-----|
| `auth:blacklist:{jti}` | `"1"` | `max(exp − now, 0) + 60` giây (xem ghi chú dưới) |
| `auth:user-revoked:{userId}` | epoch giây lúc khóa | 15 phút (thời hạn access token) |

**Ghi chú TTL của `auth:blacklist:{jti}` (cập nhật ở tính năng 002):** TTL = `max(exp − now, 0) + 60` giây, với `exp − now` làm tròn lên giây; luôn ghi khóa, kể cả khi `exp ≤ now`. Con số 60 là độ lệch đồng hồ 60 giây mà cổng chấp nhận cho `exp` (mục 3, bước 1): token đã hết hạn dưới 60 giây vẫn qua được bước xác thực của cổng, nên khóa phải sống thêm đúng khoảng đó, nếu không khóa hết hạn trước khi cổng ngừng chấp nhận token và token đã đăng xuất dùng lại được. Ở identity-service giá trị này là thuộc tính `app.security.blacklist-clock-skew` (mặc định 60 giây); đổi độ lệch ở một bên thì phải đổi bên kia.
