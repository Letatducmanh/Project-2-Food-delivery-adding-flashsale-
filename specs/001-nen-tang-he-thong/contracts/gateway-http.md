# Hợp đồng HTTP của API Gateway

Áp dụng cho frontend và mọi service về sau. Thay đổi mục này là thay đổi hợp đồng, phải cập nhật tính năng đang dùng.

## 1. Đường dẫn

| Loại | Dạng URL ngoài | Service nhận được | Ví dụ |
|------|---------------|-------------------|-------|
| API | `/api/<tên-service>/<đường-dẫn>` | `/<đường-dẫn>` (cổng cắt 2 đoạn đầu) | `GET /api/restaurant-service/restaurants` → `GET /restaurants` |
| WebSocket (STOMP) | `/api/notification-service/ws/**` | `/ws/**` | `ws://localhost:8080/api/notification-service/ws?access_token=<JWT>` |

`<tên-service>` là một trong: `identity-service`, `restaurant-service`, `order-service`, `payment-service`, `flashsale-service`, `notification-service`. Cổng tìm service qua Eureka theo đúng tên này.

Route trong 001 tồn tại cho cả 6 tên trên dù service chưa chạy: gọi tới service chưa đăng ký nhận `503 SERVICE_UNAVAILABLE`.

## 2. Route công khai, cần đăng nhập, theo vai trò

| Nhóm | Quy tắc |
|------|---------|
| Công khai | Khớp chính xác một mục của `app.gateway.public-paths` (không ký tự đại diện). Không cần token. Gồm: hai đường VNPay tạm `/api/payment-service/vnpay/ipn`, `/api/payment-service/vnpay/return`, và bốn đường của identity-service (tính năng 002) `/api/identity-service/auth/register/customer`, `/api/identity-service/auth/register/merchant`, `/api/identity-service/auth/login`, `/api/identity-service/auth/refresh`. Đăng xuất `/api/identity-service/auth/logout` **không** công khai. |
| Cần đăng nhập | Mọi đường còn lại. Token ở header `Authorization: Bearer <JWT>`. |
| Theo vai trò | Khớp một mục của `app.gateway.role-rules`. Thiếu vai trò ⇒ 403. |
| Bị chặn | Khớp `app.gateway.denied-paths` (đường quản trị nội bộ). Kiểm **trước xác thực**: luôn 403, có hay không có token. |

Thứ tự xử lý: mã truy vết → CORS (preflight) → đường bị chặn → đường công khai → đường WebSocket → các đường còn lại.

Chỉ đường kiểm tra sức khỏe cần cho Docker là công khai, và nó nằm ở cổng quản trị nội bộ `8081` không publish ra ngoài.

**Bổ sung ở tính năng 004 (restaurant-service; chi tiết ở `specs/004-nha-hang/contracts/gateway-delta.md`):**

- Đường công khai thêm vào `app.gateway.public-paths`: `/api/restaurant-service/cuisine-types`. Đường chính xác, không ký tự đại diện. Vì mẫu công khai khớp mọi phương thức, `POST` tới đường này vẫn qua Gateway và restaurant-service trả `405`. Không token, token sai hoặc hết hạn đều vẫn `200` (chuỗi công khai bỏ qua `Authorization`); không có `X-User-Id`, `X-User-Roles` xuống service; vẫn chịu `RequestRateLimiter` khóa theo địa chỉ và vẫn gắn `X-Correlation-Id`.
- Ba mục `app.gateway.role-rules` (`methods` bỏ trống là mọi phương thức): `/api/restaurant-service/restaurants/me` và `/api/restaurant-service/restaurants/me/**` chỉ `MERCHANT`; `/api/restaurant-service/admin/**` chỉ `ADMIN`. Người có vai trò khác (ví dụ `CUSTOMER` hoặc `ADMIN` gọi đường của chủ quán; `MERCHANT` gọi đường Admin) nhận `403 FORBIDDEN`; không token nhận `401 UNAUTHENTICATED`. Mọi đường còn lại của restaurant-service chỉ cần đăng nhập. restaurant-service tự kiểm lại vai trò từ `X-User-Roles`, nên luật ở Gateway là lớp kiểm sớm, không phải lớp duy nhất.

**Bổ sung ở tính năng 005 (thực đơn của restaurant-service; chi tiết ở `specs/005-thuc-don/contracts/gateway-delta.md`):**

- Đường công khai thêm vào `app.gateway.public-paths`: `/api/restaurant-service/dishes/{dishId:[0-9]+}/image` (ảnh món). Mẫu một món, biến một đoạn chỉ nhận chữ số, không ký tự đại diện: mã không phải số không khớp nên là đường cần đăng nhập (`401` khi không token). Vì mẫu công khai khớp mọi phương thức, `POST`, `PUT`, `DELETE` tới đường này vẫn qua Gateway không cần token và restaurant-service trả `405`. Không token, token sai hoặc hết hạn đều vẫn `200` khi món đủ điều kiện; không có `X-User-Id`, `X-User-Roles` xuống service. Chỉ món đã duyệt và chưa xóa mới có ảnh công khai (service tự kiểm, còn lại `404`).
- Luật vai trò **không đổi**: các đường mới của chủ quán nằm dưới `/api/restaurant-service/restaurants/me/**` (`MERCHANT`), các đường mới của Admin nằm dưới `/api/restaurant-service/admin/**` (`ADMIN`).

## 3. Header

| Header | Chiều | Quy tắc |
|--------|-------|---------|
| `Authorization` | vào | `Bearer <JWT>`; chỉ đường WebSocket còn nhận `access_token` trên URL. Route công khai bỏ qua hoàn toàn header này (token hết hạn hay sai không gây 401). Cổng **xóa** `Authorization` trước khi chuyển xuống service, và **gỡ tham số `access_token` khỏi URL ở mọi route** (kể cả route công khai và route thường, nơi tham số này không có tác dụng xác thực), các tham số khác giữ nguyên. |
| `X-User-Id` | cổng → service | Giá trị claim `sub`. Cổng xóa mọi giá trị do người gọi gửi, kể cả ở route công khai. Route công khai không có header này. |
| `X-User-Roles` | cổng → service | Mã vai trò viết hoa, cách nhau dấu phẩy, không khoảng trắng, không tiền tố. Ví dụ `CUSTOMER,MERCHANT`. **Giá trị rỗng nghĩa là người dùng đã đăng nhập nhưng không có vai trò nào** (token có `roles` rỗng); route công khai thì không có header này. Cổng cũng xóa giá trị do người gọi gửi. |
| `X-Token-Id` | cổng → service | Giá trị claim `jti` của access token (thêm ở tính năng 002). Chỉ có khi yêu cầu đã xác thực bằng JWT; route công khai không có. Cổng xóa mọi giá trị do người gọi gửi, kể cả ở route công khai. |
| `X-Token-Expires-At` | cổng → service | Giá trị claim `exp` của access token: số nguyên giây epoch dạng chuỗi (thêm ở tính năng 002). Chỉ có khi đã xác thực bằng JWT. Cổng xóa mọi giá trị do người gọi gửi. Hai header `X-Token-Id` và `X-Token-Expires-At` để service ghi blacklist của đúng access token đang dùng (identity-service đăng xuất). |
| `X-Correlation-Id` | vào / ra | UUID. Cổng tự sinh khi thiếu hoặc sai định dạng; luôn có trong phản hồi và chuyển cho service. |
| `X-RateLimit-Remaining`, `X-RateLimit-Replenish-Rate`, `X-RateLimit-Burst-Capacity`, `X-RateLimit-Requested-Tokens` | ra | Do `RequestRateLimiter` đặt trên route có rate limit. |

## 4. Định dạng lỗi

Mọi lỗi do cổng sinh ra có `Content-Type: application/json` và thân:

```json
{
  "code": "UNAUTHENTICATED",
  "message": "Chưa đăng nhập hoặc phiên đã hết hạn",
  "timestamp": "2026-10-29T03:15:42Z",
  "traceId": "0b1c6e0e-7f6d-4f0f-9a42-5f1a3c2e9a11"
}
```

| HTTP | `code` | Khi nào |
|------|--------|---------|
| 401 | `UNAUTHENTICATED` | Token thiếu, sai định dạng, sai chữ ký, hết hạn, đã đăng xuất, hoặc cấp trước thời điểm khóa tài khoản. |
| 403 | `FORBIDDEN` | Thiếu vai trò, hoặc đường dẫn bị chặn. |
| 404 | `NOT_FOUND` | Không route nào khớp, **chỉ với yêu cầu đã xác thực**. Yêu cầu chưa xác thực tới đường không tồn tại nhận 401 (đường không công khai đều cần đăng nhập), nên bên ngoài không dò được đường nào có thật. |
| 413 | `PAYLOAD_TOO_LARGE` | Nội dung vượt giới hạn route. |
| 429 | `TOO_MANY_REQUESTS` | Vượt ngưỡng tần suất. |
| 502 | `BAD_GATEWAY` | Service phía sau trả phản hồi không hợp lệ. |
| 503 | `SERVICE_UNAVAILABLE` | Service chưa đăng ký hoặc không kết nối được; Redis lỗi khi route cần đăng nhập. |
| 504 | `GATEWAY_TIMEOUT` | Service phía sau không trả lời đúng hạn. |
| 400 | `BAD_REQUEST` | Dự phòng: lỗi 4xx khác do cổng sinh ra (ví dụ yêu cầu sai cú pháp). |
| 500 | `INTERNAL_ERROR` | Dự phòng: lỗi không lường trước của cổng. |

**Hạn chế đã biết: phản hồi bị cắt giữa chừng.** Cổng chỉ đổi được mã trạng thái khi phản hồi chưa commit. Nếu service phía sau đã gửi đầu phản hồi (ví dụ `200`) rồi mới đóng kết nối, cổng đã chuyển đầu đó cho người gọi nên không đổi sang 502 được: người gọi nhận `200` kèm thân bị cắt. Chỉ trường hợp service đóng kết nối **trước khi gửi đầu phản hồi** mới ra `502 BAD_GATEWAY`. Tính năng này không xử lý trường hợp cắt giữa chừng; client cần kiểm `Content-Length`/độ đầy đủ của thân khi quan trọng.

Lỗi do chính service phía sau sinh ra (nghiệp vụ) được chuyển nguyên vẹn; định dạng của chúng do từng tính năng quy định và nên theo cùng bốn trường trên.

**Bổ sung ở tính năng 006 (khách xem quán; chi tiết ở `specs/006-khach-xem-quan/contracts/gateway-delta.md`):**

- Bốn đường công khai thêm vào `app.gateway.public-paths` (cả `api-gateway/src/main/resources/application.yml` và `api-gateway/src/test/resources/application-test.yml`): `/api/restaurant-service/restaurants`, `/api/restaurant-service/dishes`, `/api/restaurant-service/restaurants/{id:[0-9]+}`, `/api/restaurant-service/restaurants/{id:[0-9]+}/menu`. Biến `{id}` chỉ nhận chữ số: mã không phải số (`abc`, `1a`, `-1`) không khớp mẫu nên là đường cần đăng nhập và nhận `401` khi chưa đăng nhập; `/restaurants/me`, `/restaurants/me/menu`, `/restaurants/me/dishes` cũng không khớp (chỉ chữ số) nên vẫn theo luật `MERCHANT`. Không token, token sai hoặc hết hạn đều vẫn `200`; không có `X-User-Id`, `X-User-Roles` xuống service, header giả bị xóa.
- Luật vai trò **không đổi**. Không đổi mã Java của Gateway.
- **Cảnh báo:** mẫu trong `app.gateway.public-paths` khớp **mọi phương thức**. Đường **ghi** (`POST`, `PUT`, `PATCH`, `DELETE`) có đường dẫn trùng một mẫu công khai sẽ thành công khai, không cần token; hiện sáu đường công khai của restaurant-service (bốn đường trên của 006 và hai đường ảnh quán của 007, đoạn dưới) chỉ có `GET` và `HEAD` (phương thức khác nhận `405` từ service) và không có đường ghi nào trùng mẫu (`POST /restaurants/me`, `PUT /restaurants/me/logo` không khớp). Ai thêm một đường ghi hoặc một mẫu công khai phải kiểm điều này.

**Bổ sung ở tính năng 007 (ảnh quán; chi tiết ở `specs/007-anh-mo-ta-quan/contracts/gateway-delta.md`):**

- Hai đường công khai thêm vào `app.gateway.public-paths` (cả `api-gateway/src/main/resources/application.yml` và `api-gateway/src/test/resources/application-test.yml`): `/api/restaurant-service/restaurants/{id:[0-9]+}/logo` và `/api/restaurant-service/restaurants/{id:[0-9]+}/cover`. `{id}` chỉ nhận chữ số: `abc`, `1a`, `-1`, `me` không khớp, nên `/restaurants/me/logo` và `/restaurants/me/cover` vẫn theo luật `MERCHANT` của `/restaurants/me/**`. Không token, token sai hoặc hết hạn đều vẫn `200`; header `X-User-Id`, `X-User-Roles` giả bị xóa.
- Hai route mới (mục 5): `restaurant-service-restaurant-image` (công khai, `GET`, không giới hạn tần suất) và `restaurant-service-restaurant-image-upload` (`PUT` tải ảnh của chủ quán, `RequestSize` `6MB`).
- Luật vai trò (`role-rules`) **không đổi**. Không đổi mã Java của Gateway.
- **Cảnh báo ở trên vẫn đúng với hai đường này:** Gateway cho qua mọi phương thức tới `/restaurants/{id}/logo` và `/cover` mà không cần token; chỉ `GET` đi route ảnh công khai, phương thức khác rơi xuống route chung `restaurant-service` (có giới hạn tần suất) và restaurant-service trả `405`. Đây là lệch có chủ đích so với FR-016, SC-007 của spec 007 (ghi ở `docs/tien-do-thiet-ke-csdl.md` mục 17.2).

## 5. Giới hạn

| Mục | Giá trị | Ghi chú |
|-----|---------|---------|
| Kích thước nội dung | `1MB` mặc định theo route; route upload giấy tờ `10MB`; `6MB` cho hai route tải ảnh (ảnh món 005, ảnh quán 007) | Cấu hình `RequestSize.maxSize` từng route. Vượt ⇒ 413. **Hạn chế đã biết:** chỉ đo `Content-Length`; thân chunked (không có `Content-Length`) không bị cổng giới hạn. Nginx giới hạn chúng ở lớp ngoài ở tuần 11 (`client_max_body_size 1m` cho `/api`, `10m` cho đường tải giấy tờ); mỗi service về sau tự đặt giới hạn của framework. |
| Tần suất | `10` yêu cầu/giây, dồn tối đa `20`, mỗi người dùng (hoặc địa chỉ khi chưa đăng nhập) | Route VNPay không áp. Route Flash Sale sẽ đặt ngưỡng chặt hơn ở tính năng sau. Khóa đếm lấy từ người dùng đã xác thực, **không** từ header `X-User-Id`. Bộ đếm tính **riêng cho mỗi route** (Redis: `request_rate_limiter.{<mã-route>.user:<sub>}.*`). Khi Redis không trả lời: route công khai có giới hạn **cho qua** (không trả lỗi), route cần đăng nhập trả 503. **Hạn chế đã biết: burst thực tế có thể tới khoảng 30.** Script Lua của Gateway tính theo giây nguyên nên token hồi từng bước 10 mỗi lần qua ranh giới giây; một đợt dồn dưới 1 giây có thể qua tới `20 + 10 = 30` yêu cầu (tổng quát `20 + 10 × số ranh giới giây đi qua`), không phải đúng 20. Bước bắt tay WebSocket đếm như một yêu cầu (route `notification-service-ws`). **Hạn chế đã biết:** khi Redis dừng, route công khai có giới hạn chậm thêm khoảng 0,5 giây mỗi yêu cầu (chờ hết thời hạn 500 ms) và không còn giới hạn tần suất. |

**Bổ sung ở tính năng 004 (giới hạn kích thước):** route `restaurant-service-upload` đứng **trước** route chung `restaurant-service`, chỉ cho hai đường `POST`: `/api/restaurant-service/restaurants/me` (nộp hồ sơ) và `/api/restaurant-service/restaurants/me/documents/*` (nộp giấy tờ). `RequestSize` `21MB`, kiểu `DataSize` của Spring (`MB` = 1024 × 1024 byte, tức 21 MiB = 22 020 096 byte: hai tệp 10 MiB cộng khoảng 1 MiB phần biểu mẫu); vẫn có `RequestRateLimiter`. Mọi đường khác của restaurant-service (kể cả `GET` và `PUT /restaurants/me`, `POST /restaurants/me/resubmit`, tải tệp) giữ route chung `1MB`. `response-timeout: 10s` hiện có giữ nguyên. Hạn chế đã biết giữ từ 001: thân chunked không bị `RequestSize` đo; restaurant-service tự giới hạn multipart ở 21 MiB và từng tệp ở 10 MiB.

Route upload `10MB` ghi ở bảng trên là route mẫu của 001 (`/api/upload-test/**`, `RequestSize` `maxSize: 10MB`), chỉ có trong mã test của `api-gateway` (`TestRoutesConfig`) và không có trong `application.yml`; route tải giấy tờ thật của restaurant-service là `restaurant-service-upload` với `RequestSize` `21MB` (21 MiB) như đoạn trên, và `application.yml` khai báo ba giá trị `RequestSize`: `1MB` (route chung và các route ảnh công khai), `6MB` (hai route: tải ảnh món của 005 và tải ảnh quán của 007, các đoạn dưới) và `21MB` (route tải giấy tờ).

**Bổ sung ở tính năng 005 (route của restaurant-service):** hai route mới đứng **sau** `restaurant-service-upload` và **trước** route chung `restaurant-service`.

- `restaurant-service-dish-upload`: phương thức `POST,PUT` tới `/api/restaurant-service/restaurants/me/dishes` và `/api/restaurant-service/restaurants/me/dishes/*` (thêm món, sửa món). `RequestSize` `6MB` (6 MiB = 6 291 456 byte: ảnh tối đa 5 MiB cộng phần biểu mẫu); **có** `RequestRateLimiter`. `*` chỉ khớp một đoạn sau `dishes`, nên `.../price`, `.../category`, `.../availability`, `.../image` giữ route chung `1MB`. Thân chunked vẫn không bị `RequestSize` đo; restaurant-service tự giới hạn 5 MiB mỗi ảnh. `response-timeout: 10s` giữ nguyên.
- `restaurant-service-dish-image`: `GET /api/restaurant-service/dishes/{dishId:[0-9]+}/image`. `RequestSize` `1MB`; **không có** `RequestRateLimiter` (ngoại lệ so với dòng "Tần suất" ở bảng trên, cùng với hai route VNPay). Lý do: một trang thực đơn có hơn 20 ảnh sẽ nhận `429` ngay lần tải đầu (`burstCapacity: 20`). Rủi ro đã chấp nhận: tải lặp ảnh tối đa 5 MiB không bị giới hạn ở Gateway; giảm nhờ `Cache-Control: public, max-age=60` và `ETag`, và Nginx ở tuần 11 sẽ giới hạn. Route này chỉ nhận `GET`: `HEAD` tới cùng đường đi route chung và chịu `RequestRateLimiter`.

**Bổ sung ở tính năng 006 (route và tần suất):** không có route mới; bốn đường công khai của 006 đi route chung `restaurant-service` (`StripPrefix=2`, `RequestSize` `1MB`) và chịu `RequestRateLimiter` `10` yêu cầu/giây, dồn `20`, **khóa theo địa chỉ** (đường công khai không có danh tính, kể cả khi người gọi gửi token; mọi khách sau cùng một địa chỉ dùng chung hạn mức). Khi Redis dừng: bốn đường công khai vẫn chạy (chậm thêm khoảng 0,5 giây, không giới hạn tần suất), mọi đường cần đăng nhập trả `503`.

**Bổ sung ở tính năng 007 (route của restaurant-service):** hai route mới. Thứ tự route của restaurant-service: `restaurant-service-upload` (21MB) → `restaurant-service-dish-upload` (6MB) → `restaurant-service-restaurant-image-upload` (6MB) → `restaurant-service-dish-image` (công khai) → `restaurant-service-restaurant-image` (công khai) → `restaurant-service` (chung).

- `restaurant-service-restaurant-image-upload`: phương thức `PUT` tới `/api/restaurant-service/restaurants/me/logo` và `/api/restaurant-service/restaurants/me/cover` (đặt logo, ảnh bìa). `RequestSize` `6MB` (6 MiB = 6 291 456 byte: ảnh tối đa 5 MiB cộng phần biểu mẫu), như route tải ảnh món của 005; **có** `RequestRateLimiter`. `PUT /restaurants/me/description`, mọi `DELETE` và `GET` tới `/restaurants/me/...` giữ route chung `1MB`. Thân chunked vẫn không bị `RequestSize` đo; restaurant-service tự giới hạn 5 MiB mỗi ảnh.
- `restaurant-service-restaurant-image`: `GET /api/restaurant-service/restaurants/{id:[0-9]+}/logo` và `/cover`. `RequestSize` `1MB`; **không có** `RequestRateLimiter` (cùng ngoại lệ với ảnh món: một trang danh sách tải nhiều logo cùng lúc). Phương thức khác tới hai đường này đi route chung (có giới hạn tần suất) và service trả `405`.

**Đường dẫn VNPay nằm ở hai nơi** trong `api-gateway/src/main/resources/application.yml`: route `payment-service-vnpay` (không có `RequestRateLimiter`) và `app.gateway.public-paths` (không cần token). Khi tính năng thanh toán chốt đường dẫn thật, MUST sửa cả hai chỗ cùng lúc; sửa một chỗ thì route hoặc bị đòi token hoặc bị giới hạn tần suất nhầm.

Khi sau này có Nginx đứng trước cổng: chỉ tin `X-Forwarded-For` do Nginx đặt, không tin giá trị do bên ngoài gửi.

## 6. CORS

Cổng trả header CORS cho các nguồn gốc trong `app.gateway.cors.allowed-origins` (mặc định `http://localhost:5173`), cho phép các phương thức thông dụng và header `Authorization`, `Content-Type`, `X-Correlation-Id`, `Idempotency-Key` (thêm ở tính năng 009, research.md D127: đặt hàng từ trình duyệt gửi khóa chống trùng). CORS chạy **trước** xác thực nên preflight `OPTIONS` không bao giờ nhận 401; mã truy vết chạy trước CORS nên phản hồi preflight cũng có `X-Correlation-Id`. Header lộ cho trình duyệt (`Access-Control-Expose-Headers`): `X-Correlation-Id`, `X-RateLimit-Remaining`, `X-RateLimit-Replenish-Rate`, `X-RateLimit-Burst-Capacity`, `X-RateLimit-Requested-Tokens`.

## 7. WebSocket

- Frontend dùng WebSocket thuần với `@stomp/stompjs` (tùy chọn `brokerURL`), **không dùng SockJS**; service nhận không bật SockJS.
- Token gửi qua `?access_token=<JWT>` trên URL bắt tay, chỉ ở đường khớp `app.gateway.ws-token-paths`. Đường này có `SecurityWebFilterChain` riêng.
- **Gửi cả header `Authorization` lẫn tham số `access_token` trên đường WebSocket thì cổng trả 401** (hai token trong một yêu cầu là yêu cầu không hợp lệ). Tham số chỉ được đọc ở phương thức GET.
- Cổng xóa tham số `access_token` (ở mọi route) và header `Authorization` trước khi chuyển; không ghi chuỗi truy vấn vào log.
- Redis không trả lời lúc bắt tay (không kiểm được thu hồi) thì cổng trả 503, không chuyển tiếp bắt tay.
- Bước bắt tay chịu giới hạn tần suất như yêu cầu thường (mỗi lần bắt tay đếm một yêu cầu, khóa đếm là người dùng đã xác thực); khung STOMP sau bắt tay không bị đếm.
- Chỉ kiểm tra lúc bắt tay; kết nối đang mở khi token hết hạn không bị ngắt ở tính năng này.
