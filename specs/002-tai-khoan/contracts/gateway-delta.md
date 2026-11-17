# Thay đổi ở api-gateway (tính năng 002)

Mô tả phần **thêm** vào hợp đồng của `specs/001-nen-tang-he-thong/contracts/gateway-http.md` và `auth-token.md`. Mọi mục khác giữ nguyên. Khi tính năng xong, chép các mục này vào hai tệp đó.

## 1. Bốn đường công khai

Thêm vào `app.gateway.public-paths` (`api-gateway/src/main/resources/application.yml`), giữ nguyên hai đường VNPay tạm:

```yaml
public-paths:
  - /api/payment-service/vnpay/ipn
  - /api/payment-service/vnpay/return
  - /api/identity-service/auth/register/customer
  - /api/identity-service/auth/register/merchant
  - /api/identity-service/auth/login
  - /api/identity-service/auth/refresh
```

- **Đường chính xác, không ký tự đại diện** (`/auth/**` sẽ mở luôn `/auth/logout`). `/api/identity-service/auth/logout` **không** có trong danh sách: đi qua chuỗi mặc định, cần đăng nhập và qua kiểm tra thu hồi.
- Bốn đường công khai bỏ qua `Authorization`, không có `X-User-Id`/`X-User-Roles`/`X-Token-*`, vẫn dùng route `identity-service` hiện có nên **vẫn chịu `RequestSize 1MB` và `RequestRateLimiter` khóa theo địa chỉ** (`ip:`), gắn `X-Correlation-Id`.
- Tệp `api-gateway/src/test/resources/application-test.yml` **thay thế cả danh sách** `public-paths` nên phải chép đủ bốn đường mới (giữ hai đường VNPay và `/api/public-limited/**`).
- Route đã có sẵn: `identity-service` (`/api/identity-service/**`, `StripPrefix=2`). Không thêm route mới, không thêm `role-rules`.

## 2. Hai header danh tính mới (ĐÃ DUYỆT 2026-11-17)

| Header | Chiều | Quy tắc |
|--------|-------|---------|
| `X-Token-Id` | cổng → service | Giá trị claim `jti` của token đã xác thực. Cổng xóa mọi giá trị do người gọi gửi, kể cả ở route công khai. Route công khai không có header này |
| `X-Token-Expires-At` | cổng → service | Giá trị claim `exp`, số nguyên giây epoch dạng chuỗi. Cổng xóa mọi giá trị do người gọi gửi; route công khai không có |

- Sửa duy nhất `IdentityHeaderGlobalFilter` (xóa hai header khi vào; nếu yêu cầu đã xác thực bằng JWT thì đặt theo token). Đường WebSocket (token qua URL) cũng là JWT đã xác thực nên được đặt như nhau.
- Không đổi claim JWT, không đổi cách kiểm tra thu hồi, không đổi mã lỗi.
- Mục đích: identity-service ghi `auth:blacklist:{jti}` với TTL `max(exp − now, 0) + 60` giây (60 giây là độ lệch đồng hồ mà chính Gateway chấp nhận cho `exp`) khi đăng xuất mà không giải mã JWT (nguyên tắc III). Các service khác có thể bỏ qua.
- (Đã duyệt; ghi lại hệ quả nếu đổi ý) Nếu không có hai header này: đăng xuất không thể bảo đảm "Gateway từ chối token cũ ngay" (SC-003) và cần chọn lại phương án ở research.md D5.

## 3. Test của api-gateway

| Test | Kiểm |
|------|------|
| `PublicIdentityPathsTest` (mới) | Mỗi đường trong bốn đường: không token → 200 từ service giả; token hết hạn hoặc rác → vẫn 200 (không 401); không có `X-User-Id`, `X-User-Roles`, `X-Token-Id`, `X-Token-Expires-At`; `X-User-Id` giả bị xóa; vẫn có `X-RateLimit-Remaining` (vẫn giới hạn tần suất) |
| `PublicIdentityPathsTest` | `/api/identity-service/auth/logout` không token → 401 `UNAUTHENTICATED`; có token hợp lệ → 200 và có `X-User-Id`; token đã thu hồi → 401 |
| `IdentityHeaderTest` (mở rộng) | `X-Token-Id` = `jti`, `X-Token-Expires-At` = `exp` đúng; giá trị giả do người gọi gửi bị thay; route công khai không nhận |
| Test hiện có | Chạy lại toàn bộ `mvnw -pl api-gateway test`; test nào giả định danh sách `public-paths` chỉ có hai đường VNPay thì sửa theo |

Service giả của test (`MockDownstreamController`) đã trả lại mọi header nên không cần sửa; cần thêm đường `/auth/...` (trả như `/echo`) vào danh sách đường khớp của nó.

## 4. Không thuộc thay đổi này

`role-rules` (chưa có endpoint theo vai trò), route mới, đổi `denied-paths`, đổi giới hạn tần suất, hành vi thu hồi `auth:user-revoked` (UC30).
