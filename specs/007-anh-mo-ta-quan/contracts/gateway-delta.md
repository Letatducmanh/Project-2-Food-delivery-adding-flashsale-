# Gateway: phần thêm cho tính năng 007

Chỉ đổi cấu hình `api-gateway` (không đổi mã Java, không đổi `role-rules`). Nối tiếp `specs/001-nen-tang-he-thong/contracts/gateway-http.md` (đoạn 004, 005, 006). Lý do: D70 ở [../research.md](../research.md).

## 1. Cấu hình

### 1.1 `app.gateway.public-paths` (**cả hai tệp**)

Thêm hai mẫu vào `api-gateway/src/main/resources/application.yml` **và** `api-gateway/src/test/resources/application-test.yml` (tệp test chép lại cả danh sách, không dùng chung):

| Mẫu | Phương thức service chấp nhận |
|-----|--------------------------------|
| `/api/restaurant-service/restaurants/{id:[0-9]+}/logo` | chỉ `GET` (và `HEAD`) |
| `/api/restaurant-service/restaurants/{id:[0-9]+}/cover` | chỉ `GET` (và `HEAD`) |

`{id}` chỉ nhận chữ số: `abc`, `1a`, `-1`, `me` không khớp. Hệ quả: `/restaurants/me/logo` và `/restaurants/me/cover` **không** khớp mẫu công khai, giữ luật `MERCHANT` của `/restaurants/me/**`.

### 1.2 Route ảnh công khai

`restaurant-service-restaurant-image`, đặt **cạnh** `restaurant-service-dish-image` và **trước** route chung `restaurant-service`:

| Mục | Giá trị |
|-----|---------|
| `Path` | `/api/restaurant-service/restaurants/{id:[0-9]+}/logo`, `/api/restaurant-service/restaurants/{id:[0-9]+}/cover` |
| `Method` | `GET` |
| Bộ lọc | `StripPrefix=2`, `RequestSize` 1MB, **không** `RequestRateLimiter` |

Không giới hạn tần suất vì một trang danh sách tải nhiều logo cùng lúc (như ảnh món, 005 D23). Phương thức khác tới hai đường này rơi xuống route chung (có giới hạn tần suất) và service trả `405`.

### 1.3 Route tải ảnh của chủ quán

`restaurant-service-restaurant-image-upload`, đặt **cạnh** `restaurant-service-dish-upload` và **trước** route chung:

| Mục | Giá trị |
|-----|---------|
| `Path` | `/api/restaurant-service/restaurants/me/logo`, `/api/restaurant-service/restaurants/me/cover` |
| `Method` | `PUT` |
| Bộ lọc | `StripPrefix=2`, `RequestSize` **6MB** (6 MiB = 6 291 456 byte: ảnh 5 MiB cộng khoảng 1 MiB phần biểu mẫu), giữ `RequestRateLimiter` |

`PUT /restaurants/me/description`, mọi `DELETE` và `GET` tới `/restaurants/me/...` giữ route chung 1MB.

Thứ tự route cuối cùng của restaurant-service: `restaurant-service-upload` (21MB) → `restaurant-service-dish-upload` (6MB) → `restaurant-service-restaurant-image-upload` (6MB) → `restaurant-service-dish-image` (công khai) → `restaurant-service-restaurant-image` (công khai) → `restaurant-service` (chung).

## 2. Kiểm thử Gateway

| Lớp | Kiểm |
|-----|------|
| `security/RestaurantImageRoutesTest` | không token → `200`; token sai hoặc hết hạn → `200`; `X-User-Id`, `X-User-Roles` giả bị xóa; `{id}` = `abc`, `1a`, `-1`, `me` → `401`; `/restaurants/me/logo` không token → `401`; có token `CUSTOMER` → `403`; `MERCHANT` qua tới service |
| `ratelimit/RestaurantImageRouteRateLimitTest` | 30 `GET` liên tiếp tới ảnh quán không có `429`; `POST`, `DELETE` tới cùng đường vẫn bị giới hạn (rơi route chung) |
| `ratelimit/RestaurantImageUploadRouteTest` | `PUT /restaurants/me/logo` và `/cover` với `Content-Length` đúng 6 MiB qua; 6 MiB + 1 byte → `413`; `PUT /restaurants/me/description` 2 MiB → `413`; `PUT` tới logo vẫn bị giới hạn tần suất; không hồi quy `DishUploadRouteTest`, `RestaurantUploadRouteTest` |

`RequestSize` chỉ đọc `Content-Length` (thân chunked không bị đo, hạn chế đã biết từ 001); restaurant-service tự giới hạn ảnh ở 5 MiB và multipart ở 21 MiB.

## 3. Đoạn thêm vào `specs/001-nen-tang-he-thong/contracts/gateway-http.md`

Thêm đoạn **"Bổ sung ở tính năng 007 (ảnh quán)"** sau đoạn 006, nội dung theo mục 1 trên (hai mẫu công khai, hai route, `RequestSize` 6MB mới, không đổi `role-rules`), và **sửa cảnh báo** ở đoạn 006: câu "hiện bốn đường trên chỉ có `GET`…" thành "hiện sáu đường công khai của restaurant-service (bốn của 006 và hai ảnh quán của 007) chỉ có `GET` và `HEAD` (phương thức khác nhận `405`), không có đường ghi nào trùng mẫu". Cảnh báo "mẫu công khai khớp mọi phương thức" giữ nguyên: đường ghi tới `/restaurants/{id}/logo` hay `/cover` (không tồn tại) nhận `405` từ service chứ không bị Gateway chặn.

Bảng giới hạn mục 5: ghi thêm giá trị `RequestSize` `6MB` được dùng bởi **hai** route (ảnh món 005 và ảnh quán 007).

## 4. Không đổi

`role-rules`, `RoleInterceptor`, danh sách `public-paths` của 001–006, route các service khác, giới hạn tần suất mặc định, `response-timeout`.
