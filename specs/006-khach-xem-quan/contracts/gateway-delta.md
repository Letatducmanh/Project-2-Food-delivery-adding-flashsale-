# Thay đổi ở api-gateway (tính năng 006)

Phần **thêm** vào `specs/001-nen-tang-he-thong/contracts/gateway-http.md`. **Chỉ đổi cấu hình và test**, không đổi mã Java của Gateway.

## 0. Hiện trạng đã đọc (2026-12-01)

Xem [../research.md](../research.md) mục 0.6.

## 1. `public-paths`

Thêm vào `app.gateway.public-paths` ở **cả** `api-gateway/src/main/resources/application.yml` và `api-gateway/src/test/resources/application-test.yml` (tệp test thay cả danh sách):

```yaml
      - /api/restaurant-service/restaurants
      - /api/restaurant-service/dishes
      - /api/restaurant-service/restaurants/{id:[0-9]+}
      - /api/restaurant-service/restaurants/{id:[0-9]+}/menu
```

| Yêu cầu | Khớp công khai? |
|---------|-----------------|
| `/api/restaurant-service/restaurants`, `?q=com&page=1` | có |
| `/api/restaurant-service/dishes?q=bun` | có |
| `/api/restaurant-service/restaurants/145`, `/145/menu`, `/007` | có |
| `/api/restaurant-service/restaurants/me`, `/me/menu`, `/me/dishes` | **không** (chỉ chữ số) → luật `MERCHANT` |
| `/api/restaurant-service/restaurants/abc`, `/1a`, `/-1` | không → cần đăng nhập |
| `/api/restaurant-service/restaurants/145/x`, `/145/menu/x`, `/145/`, `/restaurants/` | không |
| `/api/restaurant-service/dishes/31` | không |

- Mẫu công khai khớp **mọi phương thức**: `POST`, `PUT`, `DELETE` tới bốn đường này qua Gateway không cần token; `restaurant-service` chỉ có `GET` nên trả `405`. Không có đường ghi nào trùng bốn mẫu (`POST /restaurants/me` không khớp).
- Đường công khai: bỏ qua `Authorization`, không gắn `X-User-Id`, `X-User-Roles`; header giả bị xóa (hành vi có sẵn).

## 2. Không đổi

Route (bốn đường đi route chung `restaurant-service`: `StripPrefix=2`, `RequestSize` `1MB`, `RequestRateLimiter` 10/20), `role-rules`, `denied-paths`, CORS, `response-timeout`.

**Giới hạn tần suất** (FR-023a): khóa theo địa chỉ vì đường công khai không có danh tính, kể cả khi người gọi gửi token. Mọi khách sau cùng một địa chỉ (gồm mọi máy khách chạy từ máy host khi Gateway ở trong Docker) dùng chung hạn mức.

## 3. Hợp đồng 001 cần cập nhật khi xong 006

Thêm đoạn "**Bổ sung ở tính năng 006**" vào `gateway-http.md`:

1. Mục 2: bốn đường công khai trên; ghi rõ mã không phải số và chưa đăng nhập nhận `401`; luật vai trò không đổi.
2. Mục 5: không route mới; bốn đường chịu giới hạn tần suất chung theo địa chỉ.
3. Ví dụ `GET /api/restaurant-service/restaurants` ở mục 1 giờ là đường công khai thật; không cần sửa chữ.
4. Mục 2, **cảnh báo**: `public-paths` khớp **mọi phương thức**, nên đường ghi có đường dẫn trùng một mẫu công khai sẽ thành công khai, không cần token. Ai thêm đường ghi hoặc mẫu công khai phải kiểm điều này.

## 4. Test của api-gateway

| Test | Kiểm |
|------|------|
| `PublicRestaurantRoutesTest` (mới, `security`) | Bốn đường: không token, token rác, token hết hạn đều tới service giả (`200`), không có `X-User-Id`, `X-User-Roles` dù gửi header giả; token hợp lệ cũng không gắn danh tính. Mọi dòng "không" của bảng mục 1 nhận `401` khi không token. `/restaurants/me`: không token `401`, `CUSTOMER` và `ADMIN` `403`, `MERCHANT` tới service kèm danh tính từ JWT. `/restaurants/me/menu`: như trên. `/admin/**` không đổi. `POST /restaurants` không token tới service giả |
| `PublicRestaurantRateLimitTest` (mới, `ratelimit`) | Bốn đường có header `X-RateLimit-Remaining`; vượt dồn nhận `429`; có token vẫn đếm theo địa chỉ |
| `MockDownstreamController` | Không cần sửa, đã có `/restaurants/**` và `/dishes/**` |
| Test hiện có | Chạy lại toàn bộ; đặc biệt `RestaurantRoutesTest`, `DishRoutesTest`, `RestaurantUploadRouteTest`, `DishImageRouteRateLimitTest` |

**Đột biến**: đổi `{id:[0-9]+}` thành `{id}` ở tệp test → dòng `/restaurants/me` phải đỏ.

## 5. Redis dừng

Hành vi của 001 giữ nguyên: bốn đường công khai vẫn chạy (chậm thêm khoảng 0,5 giây, không giới hạn tần suất); mọi đường cần đăng nhập trả `503`, nên chủ quán và Admin không ghi được **qua Gateway** trong lúc Redis dừng.
