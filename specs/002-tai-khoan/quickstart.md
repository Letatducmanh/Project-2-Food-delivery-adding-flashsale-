# Quickstart: kiểm chứng tính năng 002 (Tài khoản và đăng nhập)

Hướng dẫn chạy và kiểm tra từng user story. Hợp đồng chi tiết ở [contracts/identity-api.md](contracts/identity-api.md); dữ liệu ở [data-model.md](data-model.md). Lệnh viết cho PowerShell trên Windows; dùng `curl.exe` (không phải alias `curl`).

## 1. Điều kiện

- Docker Desktop đang chạy; đã có `.env` (sao từ `.env.example`, có thêm biến identity-service sau khi làm tính năng này).
- Cặp khóa dev đã có: `secrets/jwt-private.pem`, `secrets/jwt-public.pem` (nếu chưa: `.\scripts\gen-dev-keys.ps1`).
- Hạ tầng: `docker compose up -d --build` (PostgreSQL 16 tạo sẵn `identity_db`, Redis, Kafka, discovery-server). Kiểm: `docker compose ps` toàn `healthy`.

## 2. Chạy các service từ IDE hoặc `mvnw` (cách phát triển)

**Bắt buộc `-Duser.timezone=UTC`** (Windows báo múi giờ `Asia/Saigon`, PostgreSQL 16 từ chối kết nối).

identity-service (cổng 8082, quản trị 8083):

```powershell
$env:JWT_PRIVATE_KEY_LOCATION = "file:$PWD/secrets/jwt-private.pem"      # đường dẫn tuyệt đối
$env:IDENTITY_DB_URL          = "jdbc:postgresql://localhost:5434/identity_db"
$env:IDENTITY_DB_PASSWORD     = "identity_dev_pwd"
$env:REDIS_HOST = "localhost"; $env:REDIS_PORT = "6380"
$env:EUREKA_URL = "http://localhost:8761/eureka"
.\mvnw -pl identity-service spring-boot:run "-Dspring-boot.run.jvmArguments=-Duser.timezone=UTC"
```

api-gateway (cổng 8080):

```powershell
$env:JWT_PUBLIC_KEY_LOCATION = "file:$PWD/secrets/jwt-public.pem"
.\mvnw -pl api-gateway spring-boot:run "-Dspring-boot.run.jvmArguments=-Duser.timezone=UTC"
```

Chạy cả hai cùng từ máy host (xem research.md D13 về hạn chế khi gateway ở trong container còn identity-service ở host). Kiểm: `http://localhost:8761` thấy `IDENTITY-SERVICE` và `API-GATEWAY`, địa chỉ là IP (không phải tên máy). Flyway chạy `V1`, `V2` lần đầu: `SELECT version FROM flyway_schema_history` trong `identity_db` có hai dòng.

Tắt service bằng Ctrl+C để hủy đăng ký ở Eureka. Nếu kill tiến trình thì Eureka giữ đăng ký cũ và Gateway có thể cân tải sang bản đã chết (lỗi 504); khi đó chờ vài phút hoặc xóa đăng ký cũ bằng REST: xem instanceId bằng `curl.exe -s -H "Accept: application/json" http://localhost:8761/eureka/apps/<TÊN-SERVICE>`, rồi chạy `curl.exe -X DELETE "http://localhost:8761/eureka/apps/<TÊN-SERVICE>/<instanceId>"` (TÊN-SERVICE viết hoa, ví dụ `IDENTITY-SERVICE` hoặc `API-GATEWAY`).

Biến dùng ở các lệnh dưới: `$gw = "http://localhost:8080/api/identity-service"`.

## 3. Kịch bản theo user story

### US1 – Đăng ký khách hàng

```powershell
curl.exe -s -X POST "$gw/auth/register/customer" -H "Content-Type: application/json" `
  -d '{\"fullName\":\"Nguyen Van A\",\"email\":\"A@Example.com\",\"phone\":\"0901 234 567\",\"password\":\"matkhau123\",\"role\":\"ADMIN\"}'
```

Mong đợi: `201`, thân `roles:["CUSTOMER"]`, `email` chữ thường, **không có token**; trường `role` bị bỏ qua.

| Thử | Mong đợi |
|-----|----------|
| Lặp lại với `a@example.COM` | `409 CONFLICT`, `errors[0].field = email`, "Email đã được dùng" |
| Email mới, cùng số điện thoại `0901.234.567` | `409`, `errors[0].field = phone` |
| `password` = `matkhau` / `Matkhau12 ` (dấu cách) / `mậtkhẩu123` / 65 ký tự | `400 VALIDATION_ERROR`, lỗi tại `password` nêu quy tắc |
| Số điện thoại `+84901234567`, `090123456`, thiếu | `400`, lỗi tại `phone` |

Kiểm DB (PowerShell, container postgres): `docker compose exec postgres psql -U identity_svc -d identity_db -c "select u.id,u.email,u.status,u.phone,r.code from users u join user_roles ur on ur.user_id=u.id join roles r on r.id=ur.role_id order by u.id"` → dòng mới `ACTIVE`, phone `0901234567`; và `select event_type,status,payload from outbox_events` → đúng một `UserRegistered`, `PENDING`, payload không có số điện thoại hay mật khẩu.

### US5 – Đăng ký đối tác

Như US1 nhưng `POST $gw/auth/register/merchant` với email khác. Mong đợi `201`, `roles:["MERCHANT"]`, thêm một dòng `outbox_events` `PENDING`. Hai đường đăng ký không dùng chung vai trò.

### US2 – Đăng nhập

```powershell
$login = curl.exe -s -X POST "$gw/auth/login" -H "Content-Type: application/json" -d '{\"email\":\"a@example.com\",\"password\":\"matkhau123\"}' | ConvertFrom-Json
$login.expiresIn; $login.refreshExpiresIn; $login.user.roles
```

Mong đợi `200`: `expiresIn = 900`, `refreshExpiresIn = 604800`, có `accessToken`, `refreshToken`.

| Thử | Mong đợi |
|-----|----------|
| Admin: `admin@giaodoan.local` / `Admin@123` | `200`, `roles:["ADMIN"]` |
| Sai mật khẩu; email không tồn tại | Cả hai `401 INVALID_CREDENTIALS`, **cùng `message` và cùng cấu trúc** |
| Đặt `LOCKED` rồi đăng nhập đúng: `update users set status='LOCKED', locked_at=now() where email='a@example.com'` | `403 ACCOUNT_LOCKED`; sai mật khẩu của tài khoản đó vẫn `401 INVALID_CREDENTIALS` |
| Sau đó trả lại: `update users set status='ACTIVE', locked_at=null, locked_reason=null where email='a@example.com'` | Đăng nhập lại được |

Kiểm token: giải mã phần giữa của `accessToken` (Base64URL) → đúng năm claim `sub`, `roles`, `jti`, `iat`, `exp`, `exp − iat = 900`. Gọi thử đường cần đăng nhập qua Gateway kèm `Authorization: Bearer <accessToken>` tới đường chưa có service (ví dụ `/api/order-service/x`) → `503` (không phải `401`), nghĩa là Gateway chấp nhận token. Đăng nhập hai lần: `select count(*) from refresh_tokens` tăng 2; `select token_hash` có 64 ký tự hex và **không** chứa chuỗi `refreshToken` gốc.

### US3 – Làm mới

```powershell
curl.exe -s -X POST "$gw/auth/refresh" -H "Content-Type: application/json" -d "{\`"refreshToken\`":\`"$($login.refreshToken)\`"}"
```

Mong đợi `200`: `accessToken` mới (`jti` khác token cũ), **không có** `refreshToken`. Gọi lại nhiều lần với cùng refresh token vẫn `200`. Không gửi `Authorization` (kể cả access token hết hạn). Refresh token sai → `401 INVALID_REFRESH_TOKEN`. Tài khoản `LOCKED` → `403 ACCOUNT_LOCKED`. Hết hạn: `update refresh_tokens set expires_at = now() - interval '1 minute' where id = <id>` → `401`.

### US4 – Đăng xuất

Đăng nhập hai lần (thiết bị A và B, hai `$loginA`, `$loginB`), rồi:

```powershell
curl.exe -s -i -X POST "$gw/auth/logout" -H "Authorization: Bearer $($loginA.accessToken)" -H "Content-Type: application/json" -d "{\`"refreshToken\`":\`"$($loginA.refreshToken)\`"}"
```

| Bước | Mong đợi |
|------|----------|
| Đăng xuất A | `204`; trong `refresh_tokens` phiên A có `revoked_at`; Redis: `docker compose exec redis redis-cli ttl auth:blacklist:<jti của A>` ≈ thời gian còn lại của access token + 60 (≤ 960) |
| Dùng lại access token của A tới bất kỳ đường cần đăng nhập | `401 UNAUTHENTICATED` ngay từ yêu cầu kế |
| Làm mới bằng refresh token của A | `401 INVALID_REFRESH_TOKEN` |
| Access token và refresh token của B | Vẫn dùng và làm mới được |
| Đăng xuất bằng refresh token của một tài khoản KHÁC (đăng ký và đăng nhập thêm một người dùng thứ hai, ví dụ c@example.com, rồi gọi đăng xuất bằng access token của người này nhưng refresh token của tài khoản đầu) | `400 INVALID_REFRESH_TOKEN`; không có `revoked_at` mới, không có khóa blacklist mới; refresh token của tài khoản đầu vẫn làm mới được |
| Đăng xuất bằng refresh token của thiết bị khác cùng tài khoản (ví dụ access token của A, refresh token của B) | `204` hợp lệ, vì access token không mang mã phiên; phiên B bị thu hồi, khóa blacklist ghi cho access token của A |
| Không có `Authorization` | `401 UNAUTHENTICATED` (do Gateway) |
| Dừng Redis (`docker compose stop redis`) rồi đăng xuất | `503` (Gateway chặn); bật lại Redis rồi thử lại → `204` |

### Cổng: đường công khai

`/auth/register/*`, `/auth/login`, `/auth/refresh` gọi **không** token và với `Authorization: Bearer rac` đều không `401` từ Gateway; `/auth/logout` không token → `401`. Phản hồi công khai có `X-RateLimit-Remaining`. Gọi nhanh hơn 10 yêu cầu/giây từ một máy → `429` (giới hạn của Gateway, không phải của tính năng này).

## 4. Chạy test tự động

```powershell
.\mvnw -pl identity-service test      # cần Docker (Testcontainers postgres:16, redis:8)
.\mvnw -pl api-gateway test           # bộ test của cổng, gồm đường công khai mới và header mới
.\mvnw test                           # cả dự án
```

Kết quả chấp nhận được: 0 lỗi, 0 test bị bỏ qua. Ghi số lượng test và ngày vào `docs/tien-do-thiet-ke-csdl.md` khi tính năng xong.

## 5. Dọn dẹp

`docker compose down` (giữ dữ liệu) hoặc `docker compose down -v` (xóa sạch, kể cả tài khoản đã đăng ký). Xóa nhanh dữ liệu thử mà giữ Admin: `delete from users where email <> 'admin@giaodoan.local'` (cascade xóa `user_roles`, `refresh_tokens`); dòng `outbox_events` còn lại tự xóa tay.
