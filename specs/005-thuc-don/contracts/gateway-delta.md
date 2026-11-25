# Thay đổi ở api-gateway (tính năng 005)

Mô tả phần **thêm** vào hợp đồng của `specs/001-nen-tang-he-thong/contracts/gateway-http.md` (đoạn "Bổ sung ở tính năng 004" đã có; thêm đoạn 005 cạnh nó) và vào `specs/004-nha-hang/contracts/gateway-delta.md`. Mọi mục khác giữ nguyên. **Không đổi mã Java của Gateway**: chỉ đổi cấu hình `application.yml`, `application-test.yml` và thêm test. Các thay đổi theo quyết định D22 trong `research.md` (đang chờ bạn duyệt; điểm 4 của D22 cần bạn chọn).

## 0. Hiện trạng đã đọc trong repo (2026-11-25)

Đã đọc nguyên văn `api-gateway/src/main/resources/application.yml`:

- Route `restaurant-service-upload` (`POST` `/api/restaurant-service/restaurants/me` và `/api/restaurant-service/restaurants/me/documents/*`, `RequestSize` `21MB`, `*limit`) và route chung `restaurant-service` (`Path=/api/restaurant-service/**`, `StripPrefix=2`, `RequestSize` `1MB` neo `&size`, `RequestRateLimiter` neo `&limit`: 10 yêu cầu/giây, dồn tối đa 20, khóa theo người dùng hoặc địa chỉ). Route khớp **đầu tiên** trong danh sách thắng.
- `app.gateway.public-paths` có sáu đường, trong đó `/api/restaurant-service/cuisine-types`; khớp bằng `ServerWebExchangeMatchers.pathMatchers(...)` (`PathPattern`, mọi phương thức). `application-test.yml` **thay cả danh sách** nên phải chép đủ.
- `app.gateway.role-rules` có ba luật: `/api/restaurant-service/restaurants/me` và `/api/restaurant-service/restaurants/me/**` → `MERCHANT`; `/api/restaurant-service/admin/**` → `ADMIN`.
- `IdentityHeaderGlobalFilter` luôn xóa `X-User-Id`, `X-User-Roles`, `X-Token-*`, `Authorization` do người gọi gửi.
- `response-timeout: 10s` của `httpclient`.

## 1. Luật vai trò: không đổi

Các đường mới đã nằm trong luật có sẵn:

| Đường mới | Luật phủ |
|-----------|----------|
| `/api/restaurant-service/restaurants/me/menu-categories`, `.../menu-categories/**` | `/restaurants/me/**` → `MERCHANT` |
| `/api/restaurant-service/restaurants/me/dishes`, `.../dishes/**` (kể cả `/image`) | `/restaurants/me/**` → `MERCHANT` |
| `/api/restaurant-service/admin/dishes/**` (hàng chờ, chi tiết, ảnh, duyệt, từ chối, gỡ) | `/admin/**` → `ADMIN` |
| `/api/restaurant-service/admin/restaurants/{id}/dishes` | `/admin/**` → `ADMIN` |

Người có vai trò khác nhận `403 FORBIDDEN`; không token nhận `401 UNAUTHENTICATED` (hành vi của 004). restaurant-service tự kiểm lại vai trò.

## 2. Route tải ảnh món (hai đường, `POST` và `PUT`)

Thêm **trước** route `restaurant-service` (route khớp đầu tiên thắng; không giao với `restaurant-service-upload`):

```yaml
- id: restaurant-service-dish-upload
  uri: lb://restaurant-service
  predicates:
    - Path=/api/restaurant-service/restaurants/me/dishes,/api/restaurant-service/restaurants/me/dishes/*
    - Method=POST,PUT
  filters:
    - StripPrefix=2
    - name: RequestSize
      args:
        maxSize: 6MB
    - *limit
```

- `6MB` là kiểu `DataSize` (MB = 1024 × 1024 byte, tức 6 MiB = 6 291 456 byte): ảnh tối đa 5 MiB cộng khoảng 1 MiB dư cho phần biểu mẫu (thực tế phần biểu mẫu dưới 10 KB). Service tự giới hạn 5 MiB mỗi ảnh.
- Khớp **hai đường**: `POST /restaurants/me/dishes` (thêm món) và `PUT /restaurants/me/dishes/{dishId}` (sửa món). `/restaurants/me/dishes/*` chỉ khớp **một đoạn** sau `dishes`, nên `PUT .../dishes/{id}/price`, `/category`, `/availability` và `GET .../dishes/{id}/image` **không khớp** và giữ `1MB` ở route chung. `GET`, `DELETE` tới `/restaurants/me/dishes` hoặc `/dishes/{id}` cũng rơi vào route chung (`1MB`).
- Vẫn có `RequestRateLimiter` (`*limit`): một lần tải ảnh tính một lượt.
- Hạn chế đã biết giữ từ 001: thân chunked không bị `RequestSize` đo; restaurant-service tự chặn (đếm byte khi ghi, 5 MiB mỗi ảnh; vòng ngoài multipart 21 MiB dùng chung với 004).
- `response-timeout: 10s` giữ nguyên; một ảnh 5 MiB qua máy dev nằm trong ngưỡng. Chỉ chỉnh nếu smoke ghi nhận `504`.

## 3. Đường ảnh công khai

### 3.1. `public-paths`

Thêm vào `app.gateway.public-paths` ở **cả** `application.yml` và `src/test/resources/application-test.yml`:

```yaml
public-paths:
  # ... (giữ nguyên các đường hiện có)
  - /api/restaurant-service/dishes/{dishId:[0-9]+}/image
```

- Đường **chính xác theo mẫu một món**, không ký tự đại diện (`*`, `**`): một biến một đoạn kèm biểu thức chính quy chỉ nhận chữ số. Khớp `/api/restaurant-service/dishes/31/image`; **không** khớp `/dishes/31/image/x`, `/dishes/abc/image`, `/dishes/31`, `/dishes/31/images`, `/dishes//image`.
- **Cần xác nhận bằng test của Gateway** (`DishRoutesTest`, mục 5) rằng `PathPattern` hiểu biểu thức chính quy `{dishId:[0-9]+}` trong `pathMatchers`. Nếu không, lui về `{dishId}` (biến một đoạn không ràng buộc chữ số): service trả `404 DISH_NOT_FOUND` cho mã không phải số nguyên 64 bit, nên an toàn như nhau, chỉ khác ở chỗ cổng không loại trước.
- Mẫu công khai khớp mọi phương thức: `POST`, `PUT`, `DELETE` tới đường này vẫn qua Gateway không cần token, restaurant-service chỉ có `GET` nên trả `405`.
- Không token, token sai hoặc hết hạn đều vẫn `200` khi món đủ điều kiện (chuỗi công khai bỏ qua `Authorization`); không có `X-User-Id`, `X-User-Roles` xuống service.

### 3.2. Route riêng, **không có giới hạn tần suất** (cần bạn duyệt, D22 điểm 4)

Thêm **trước** route chung `restaurant-service`:

```yaml
- id: restaurant-service-dish-image
  uri: lb://restaurant-service
  predicates:
    - Path=/api/restaurant-service/dishes/{dishId:[0-9]+}/image
    - Method=GET
  filters:
    - StripPrefix=2
    - *size
```

Không có `*limit`. Lý do: một trang thực đơn có hơn 20 ảnh công khai sẽ nhận `429` ở các ảnh vượt `burstCapacity: 20` ngay lần tải đầu. Tiền lệ trong repo: hai route VNPay cũng bỏ `RequestRateLimiter`. Rủi ro: tải lặp ảnh ≤ 5 MiB không bị giới hạn ở Gateway; giảm nhờ `Cache-Control: public, max-age=60` và `ETag`, và Nginx ở tuần 11 theo 001 sẽ giới hạn. Vẫn giữ `RequestSize` (`1MB`, đường chỉ có `GET`). **Nếu bạn chọn giữ giới hạn tần suất thì bỏ route này**; `public-paths` ở 3.1 vẫn cần; ảnh công khai khi đó đi route chung và chịu `429` khi tải hơn 20 ảnh dồn.

Thứ tự trong `routes` (khớp đầu tiên thắng): `identity-service`, `restaurant-service-upload`, **`restaurant-service-dish-upload`**, **`restaurant-service-dish-image`**, `restaurant-service`, ... (hai route mới nằm giữa `restaurant-service-upload` và `restaurant-service`; không giao nhau với hai route kia).

## 4. Hợp đồng 001 cần cập nhật khi xong 005

Chép các mục sau vào `specs/001-nen-tang-he-thong/contracts/gateway-http.md` (cạnh đoạn "Bổ sung ở tính năng 004", cả hai đoạn có sẵn: đường công khai và giới hạn kích thước): (1) đường công khai `/api/restaurant-service/dishes/{dishId:[0-9]+}/image`; (2) route `restaurant-service-dish-upload` (`POST,PUT`, `6MB`); (3) route `restaurant-service-dish-image` (không `RequestRateLimiter`) nếu được duyệt; (4) ghi rõ luật vai trò không đổi. Cập nhật câu cuối của đoạn giới hạn kích thước hiện ghi "`application.yml` chỉ khai báo hai giá trị `RequestSize`: `1MB` và `21MB`" thành ba giá trị (`1MB`, `6MB`, `21MB`).

## 5. Test của api-gateway

| Test | Kiểm |
|------|------|
| `DishRoutesTest` (mới, trong `security`) | **Công khai**: `GET /api/restaurant-service/dishes/31/image` không token → tới service giả (`200`); token rác → vẫn `200`; không có `X-User-Id`, `X-User-Roles`; `/dishes/31/image/x`, `/dishes/abc/image`, `/dishes/31` → **không** công khai (`401` không token); `POST /dishes/31/image` không token → tới service giả (khớp mọi phương thức; service giả trả theo đường dẫn). **Luật vai trò**: `MERCHANT` vào được `/restaurants/me/menu-categories`, `/restaurants/me/dishes`, `/restaurants/me/dishes/31/image`, `CUSTOMER` và `ADMIN` bị `403`; `ADMIN` vào được `/admin/dishes/pending`, `/admin/dishes/31`, `/admin/dishes/31/approve`, `/admin/restaurants/7/dishes`, `MERCHANT` và `CUSTOMER` bị `403`; không token → `401`. **Header giả**: token `MERCHANT` kèm `X-User-Roles: ADMIN`, `X-User-Id: 999` gọi `/admin/dishes/pending` → `403`; gọi `/restaurants/me/dishes` → service giả nhận `X-User-Id`, `X-User-Roles` từ JWT, không phải giá trị giả |
| `DishUploadRouteTest` (mới, trong `ratelimit`, cùng cách `RestaurantUploadRouteTest`) | Mọi mức là bội của `1024 * 1024` byte. `POST /restaurants/me/dishes` và `PUT /restaurants/me/dishes/31` với `Content-Length` 5 MiB, đúng 6 MiB → qua (`200` từ service giả); 6 MiB + 1 byte → `413 PAYLOAD_TOO_LARGE`; 22 MiB → `413`. `PUT /restaurants/me/dishes/31/price` với 2 MiB → `413` (route chung `1MB`); `GET /restaurants/me/dishes/31/image` đi route chung; `POST /restaurants/me` (hồ sơ của 004) vẫn nhận 21 MiB (không hồi quy) |
| `DishImageRouteRateLimitTest` (mới, nếu duyệt phương án A của D22 điểm 4) | 30 yêu cầu `GET /dishes/31/image` liên tiếp từ một địa chỉ đều `200`, không `429`; `GET /cuisine-types` (đường công khai khác, còn `*limit`) vẫn có `X-RateLimit-Remaining` |
| `RestaurantRoutesTest`, `RestaurantUploadRouteTest` (của 004) | Chạy lại, không đổi: hai route mới không làm đổi hành vi của hai đường tải của 004 |
| Test hiện có | Chạy lại toàn bộ `.\mvnw -pl api-gateway test`. `MockDownstreamController` thêm các đường `GET /dishes/*/image`, `/restaurants/me/menu-categories/**`, `/restaurants/me/dishes/**`, `/admin/dishes/**`, `/admin/restaurants/*/dishes` (trả như `/echo`) và nhận `POST`/`PUT` đếm byte cho `/restaurants/me/dishes` và `/restaurants/me/dishes/*` |

## 6. Không thuộc thay đổi này

Đổi mã Java của Gateway, đổi `denied-paths`, đổi `role-rules`, đổi giới hạn tần suất của các route khác, đổi route của service khác, đổi CORS, thêm header danh tính mới, đo thân chunked ở Gateway, tăng `response-timeout`.
