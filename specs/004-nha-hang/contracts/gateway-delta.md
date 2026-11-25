# Thay đổi ở api-gateway (tính năng 004)

Mô tả phần **thêm** vào hợp đồng của `specs/001-nen-tang-he-thong/contracts/gateway-http.md` và `auth-token.md` (và phần bổ sung của `specs/002-tai-khoan/contracts/gateway-delta.md`). Mọi mục khác giữ nguyên. Khi tính năng xong, chép các mục này vào hai tệp của 001. **Không đổi mã Java của Gateway**: chỉ đổi cấu hình `application.yml`, `application-test.yml` và thêm test. Các thay đổi này theo quyết định D3 (phương án A) trong `research.md`, đã được sinh viên duyệt ngày 2026-11-22.

## 0. Hiện trạng đã đọc trong repo (2026-11-22)

- Route `restaurant-service` **đã có** trong `api-gateway/src/main/resources/application.yml`: `Path=/api/restaurant-service/**`, `StripPrefix=2`, `RequestSize` `maxSize: 1MB` (neo YAML `&size`), `RequestRateLimiter` (neo `&limit`, 10 yêu cầu/giây, dồn tối đa 20, khóa theo người dùng hoặc địa chỉ). Không thêm route chung nữa.
- Giới hạn kích thước hiện là **1 MB** (không phải 2 MB; 2 MB là thân thử trong `RequestSizeTest`). `RequestSize` chỉ đọc `Content-Length`; thân chunked không bị giới hạn (đã biết từ 001).
- `app.gateway.role-rules: []` đang trống; cơ chế `RoleRule(pattern, methods, roles)` đã có và đã có test (`RoleRuleTest`).
- `app.gateway.public-paths` khớp chính xác; `application-test.yml` thay cả danh sách nên phải chép đủ.
- `IdentityHeaderGlobalFilter` luôn xóa mọi `X-User-*`, `X-Token-*` và `Authorization` do người gọi gửi trước khi đặt lại từ JWT đã xác thực.

## 1. Một đường công khai mới

Thêm vào `app.gateway.public-paths` ở **cả** `application.yml` và `src/test/resources/application-test.yml`:

```yaml
public-paths:
  # ... (giữ nguyên các đường hiện có)
  - /api/restaurant-service/cuisine-types
```

- **Đường chính xác, không ký tự đại diện.** Vì mẫu công khai khớp mọi phương thức, `POST` tới đường này vẫn qua Gateway nhưng restaurant-service trả `405`.
- Không token, token sai hoặc hết hạn đều vẫn `200` (chuỗi công khai bỏ qua `Authorization`); không có `X-User-Id`, `X-User-Roles` xuống service; vẫn chịu `RequestRateLimiter` khóa theo địa chỉ và gắn `X-Correlation-Id` (route `restaurant-service` hiện có).

## 2. Route riêng cho hai đường tải tệp (D3, phương án A, đã duyệt)

Thêm **trước** route `restaurant-service` (route khớp đầu tiên thắng):

```yaml
- id: restaurant-service-upload
  uri: lb://restaurant-service
  predicates:
    - Path=/api/restaurant-service/restaurants/me,/api/restaurant-service/restaurants/me/documents/*
    - Method=POST
  filters:
    - StripPrefix=2
    - name: RequestSize
      args:
        maxSize: 21MB
    - *limit
```

- 21 MB = 2 tệp × 10 MiB + dư khoảng 1 MiB cho các phần biểu mẫu. Chỉ hai đường (nộp hồ sơ, nộp giấy tờ) bằng `POST` được nới; `GET /restaurants/me`, `PUT /restaurants/me`, `POST /restaurants/me/resubmit`, tải tệp và mọi đường khác của restaurant-service giữ **1 MB** (route chung).
- Vẫn có `RequestRateLimiter` (một yêu cầu tải tệp tính một lượt).
- Hạn chế đã biết (giữ từ 001): thân chunked không bị `RequestSize` đo. restaurant-service tự giới hạn multipart ở 21 MiB và từng tệp ở 10 MiB (`research.md` D8), nên đây không phải lỗ hổng, chỉ là vòng ngoài không đo được.
- `response-timeout: 10s` hiện có của `httpclient` giữ nguyên; tải 2 tệp 10 MiB qua máy dev nằm trong ngưỡng này. Nếu smoke ghi nhận 504 với tệp lớn thì mới chỉnh (không chỉnh trước khi có số đo).

## 3. Luật vai trò (`app.gateway.role-rules`)

Thay `role-rules: []` bằng:

```yaml
role-rules:
  - pattern: /api/restaurant-service/restaurants/me
    roles: [MERCHANT]
  - pattern: /api/restaurant-service/restaurants/me/**
    roles: [MERCHANT]
  - pattern: /api/restaurant-service/admin/**
    roles: [ADMIN]
```

- `methods` bỏ trống nghĩa là mọi phương thức. Liệt kê cả `/restaurants/me` lẫn `/restaurants/me/**` để không phụ thuộc việc mẫu `/**` có khớp phần không còn đoạn nào hay không (test `RestaurantRoutesTest` kiểm cả hai).
- Người có vai trò khác (ví dụ `CUSTOMER` hoặc `ADMIN` gọi đường Merchant; `MERCHANT` gọi đường Admin) nhận `403 FORBIDDEN` theo lỗi chuẩn của Gateway. Không token: `401 UNAUTHENTICATED`. Đường công khai (mục 1) là chuỗi riêng nên không bị luật này chặn.
- Mọi đường còn lại của restaurant-service (nếu có) chỉ cần đăng nhập (hành vi mặc định). restaurant-service **tự kiểm lại** vai trò (`research.md` D13), nên luật ở Gateway là lớp kiểm sớm, không phải lớp duy nhất.

## 4. Test của api-gateway

| Test | Kiểm |
|------|------|
| `RestaurantRoutesTest` (mới, trong `security` hoặc `routing`) | Công khai: `GET /api/restaurant-service/cuisine-types` không token → 200; token hết hạn hoặc rác → vẫn 200; không có `X-User-Id`, `X-User-Roles`; vẫn có `X-RateLimit-Remaining`. Luật vai trò: `MERCHANT` vào được `/restaurants/me` và `/restaurants/me/**` (cả hai đường trong mục 3), `CUSTOMER` và `ADMIN` bị 403; `ADMIN` vào được `/admin/**`, `MERCHANT` và `CUSTOMER` bị 403; không token → 401. Header giả: gửi `X-User-Roles: ADMIN` và `X-User-Id: 999` cùng token `MERCHANT` → service giả nhận `X-User-Roles: MERCHANT` và `X-User-Id` của token (không phải giá trị giả); đường Admin vẫn 403 |
| `RequestSizeTest` (mở rộng hoặc test mới `RestaurantUploadRouteTest`) | Mọi mức kích thước là bội số của `1024 * 1024` byte (`21MB` trong cấu hình là kiểu `DataSize`, `MB` = 1024 × 1024 byte, tức 21 MiB = 22 020 096 byte). `POST` có `Content-Length` 20 MiB tới `/api/restaurant-service/restaurants/me` và `/restaurants/me/documents/BUSINESS_LICENSE` → tới service (200 từ service giả); ca sát biên cho cả hai đường: đúng 21 MiB → qua (200), 21 MiB + 1 byte → 413 `PAYLOAD_TOO_LARGE`; 22 MiB → 413; 2 MiB tới `/restaurants/me/resubmit` → 413 (route chung 1 MiB); `PUT` 2 MiB tới `/restaurants/me` → 413; `GET` tới `/restaurants/me` đi route chung |
| `JwtAuthenticationTest` (hiện có) | Thêm một ca: token có `roles` bị sửa (payload đổi, chữ ký giữ nguyên) → 401 |
| Test hiện có | Chạy lại toàn bộ `mvnw -pl api-gateway test`; `RoutingIntegrationTest` gọi `/ping` của từng service không trùng luật mới. `RoleRuleTest` dùng `@TestPropertySource` thay cả danh sách luật nên không bị ảnh hưởng |

Service giả của test (`MockDownstreamController`) cần thêm: các đường `/cuisine-types`, `/restaurants/**`, `/admin/**` (trả như `/echo`: phương thức, đường dẫn, mọi header) và một đường nhận thân `POST` tại `/restaurants/me` và `/restaurants/me/documents/**` đếm số byte như đường `/upload` hiện có, để kiểm tra giới hạn kích thước theo route.

## 5. Không thuộc thay đổi này

Đổi mã Java của Gateway, đổi giới hạn tần suất, đổi `denied-paths`, đổi route của service khác, đổi CORS, thêm header danh tính mới, đo thân chunked ở Gateway (việc của Nginx ở tuần 11 theo 001).
