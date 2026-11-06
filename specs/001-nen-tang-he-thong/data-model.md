# Data Model: Nền tảng hệ thống

Tính năng này **không tạo bảng PostgreSQL** và không chạy Flyway. Dữ liệu duy nhất là khóa Redis (do identity-service ghi ở tính năng 002, cổng chỉ đọc, ngoại trừ bộ đếm rate limit do cổng ghi), cấu hình của cổng, và nội dung token. Cấu trúc bảng của 6 service vẫn theo `database/<service>/V*.sql`.

## 1. Khóa Redis

Nguồn: `docs/thiet-ke-csdl.md` mục 5.

| Khóa | Kiểu | Ai ghi | Cổng làm gì | Ghi chú |
|------|------|--------|-------------|---------|
| `auth:blacklist:{jti}` | STRING `"1"` | identity-service | Đọc | TTL bằng thời hạn còn lại của access token. Có khóa ⇒ token bị từ chối. |
| `auth:user-revoked:{userId}` | STRING epoch giây | identity-service | Đọc | TTL bằng thời hạn access token. Từ chối token có `iat` ≤ giá trị này. |
| `request_rate_limiter.{key}.tokens`, `.timestamp` | STRING | Spring Cloud Gateway | Ghi và đọc | Tên do Spring đặt. `{key}` là `user:<id>` hoặc `ip:<địa chỉ>`. |

Đọc hai khóa đầu bằng một lệnh `MGET`. Thứ tự khóa: `blacklist` trước, `user-revoked` sau.

## 2. Cấu hình của cổng

| Khóa cấu hình | Kiểu | Mặc định | Ý nghĩa |
|---------------|------|----------|---------|
| `app.gateway.public-paths` | danh sách mẫu Ant | gồm hai đường VNPay tạm và các đường công khai sẽ thêm ở tính năng sau | Không cần token. |
| `app.gateway.role-rules` | danh sách `{pattern, methods, roles}` | rỗng | Vai trò bắt buộc cho từng nhóm route (FR-025). |
| `app.gateway.denied-paths` | danh sách mẫu Ant | `/api/*/actuator`, `/api/*/actuator/**` | Luôn bị từ chối (FR-033). |
| `app.gateway.ws-token-paths` | danh sách mẫu Ant | `/api/*/ws/**` | Đường được phép đọc token từ `access_token`; có chuỗi bảo mật riêng. |
| `app.gateway.cors.exposed-headers` | danh sách | `X-Correlation-Id`, `X-RateLimit-Remaining`, `X-RateLimit-Replenish-Rate`, `X-RateLimit-Burst-Capacity`, `X-RateLimit-Requested-Tokens` | Header lộ cho trình duyệt. |
| `app.gateway.cors.allowed-origins` | danh sách | `http://localhost:5173` | Nguồn gốc CORS. |
| Route (`id`, `uri`, `predicates`, `filters`) | cấu hình Gateway | 6 route nghiệp vụ + route WebSocket + 2 route VNPay | Mỗi route khai báo `StripPrefix=2`, `RequestSize.maxSize`, và (trừ VNPay) `RequestRateLimiter`. |
| `redis-rate-limiter.replenishRate` / `burstCapacity` / `requestedTokens` | số | `10` / `20` / `1` | Ngưỡng theo route. |
| Biến môi trường | | | `JWT_PUBLIC_KEY_LOCATION`, `REDIS_HOST`, `REDIS_PORT`, `EUREKA_URL`, `CORS_ALLOWED_ORIGINS` |

## 3. Nội dung token (cổng đọc)

Xem [contracts/auth-token.md](contracts/auth-token.md): `sub`, `roles`, `jti`, `iat`, `exp`.

## 4. Lỗi chuẩn

| Trường | Kiểu | Ghi chú |
|--------|------|---------|
| `code` | chuỗi | Mã lỗi ổn định cho frontend, ví dụ `UNAUTHENTICATED`. |
| `message` | chuỗi | Thông điệp tiếng Việt, không lộ chi tiết nội bộ. |
| `timestamp` | chuỗi ISO-8601 UTC | Thời điểm cổng sinh lỗi. |
| `traceId` | chuỗi UUID | Bằng `X-Correlation-Id`. |

## 5. Trạng thái

Cổng không giữ trạng thái riêng. Mọi trạng thái (thu hồi, bộ đếm) nằm ở Redis, nên chạy nhiều bản sao cổng vẫn nhất quán.
