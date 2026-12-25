# Thay đổi ở API Gateway (014)

**Cấu hình**, test và một nhóm cấu hình có kiểm giá trị trong lớp đã có `GatewayProperties` (không thêm tệp Java mới ở mã chính). Căn cứ: [research.md](../research.md) D205, D217, D223. Nền: [013 contracts/gateway-delta.md](../../013-fs-phien/contracts/gateway-delta.md).

## 1. Route mới (đứng **trước** route `flashsale-service`)

```yaml
- id: flashsale-service-purchase
  uri: lb://flashsale-service
  predicates:
    - Path=/api/flashsale-service/reservations
    - Method=POST
  filters:
    - StripPrefix=2
    - name: RequestSize
      args:
        maxSize: 16KB
    - name: RequestRateLimiter
      args:
        redis-rate-limiter.replenishRate: ${app.gateway.purchase-limit.rate}
        redis-rate-limiter.burstCapacity: ${app.gateway.purchase-limit.burst}
        redis-rate-limiter.requestedTokens: 1
        key-resolver: "#{@principalOrIpKeyResolver}"
        status-code: TOO_MANY_REQUESTS
```

Hai ngưỡng nằm ở nhóm `app.gateway.purchase-limit` (D223):

```yaml
app:
  gateway:
    purchase-limit:
      rate: ${FLASHSALE_PURCHASE_RATE:2}
      burst: ${FLASHSALE_PURCHASE_BURST:5}
```

- Thứ tự route trong tệp là hợp đồng: route mua **trước** route chung `flashsale-service` (route chung vẫn 10/20).
- Bucket riêng: khóa Redis của bộ giới hạn gồm mã route (`request_rate_limiter.{flashsale-service-purchase.user:<id>}.tokens`), nên **không cần** resolver mới và bucket không chia với route chung (đã xác nhận bằng `RateLimitTest.counterLivesInRedisUnderRouteAndUserKey` và chuỗi trong jar 5.0.4).
- Giới hạn theo khách đã đăng nhập (`user:<id>`), theo địa chỉ khi chưa đăng nhập (không tới được vì bị `401` trước).
- Đúng `Path` chính xác (không `/**`): `GET /reservations/{id}` sau này không bị chặt nhầm.
- `429` mang phong bì lỗi chung của Gateway; yêu cầu bị chặn **không** tới service (kiểm bằng bộ đếm của `MockDownstreamController`).

## 2. Luật vai trò

Thêm vào danh sách luật vai trò (cùng chỗ với luật của 013):

| Mẫu đường | Vai trò |
|---|---|
| `/api/flashsale-service/reservations` | `CUSTOMER` |
| `/api/flashsale-service/reservations/**` | `CUSTOMER` |

Chuỗi bảo mật chạy **trước** bộ lọc route: yêu cầu `401`/`403` không tiêu token của bộ giới hạn.

## 3. Đường công khai

**Không đổi** `public-paths`. Đường mua không khớp mẫu công khai nào (013 chỉ có một: `/api/flashsale-service/sessions`). Test khẳng định: `GET`, `POST`, `HEAD` vào `/api/flashsale-service/reservations` không có JWT đều `401`.

## 4. Biến cấu hình

| Biến | Mặc định | Dùng ở |
|---|---|---|
| `FLASHSALE_PURCHASE_RATE` | `2` | `docker-compose.yml` khối `api-gateway` |
| `FLASHSALE_PURCHASE_BURST` | `5` | như trên |

Giá trị mặc định chốt theo quyết định (e). Ghi đè được bằng biến môi trường (FR-401); test dùng giá trị nhỏ hơn để chạy nhanh.

Cần `FLASHSALE_PURCHASE_RATE` ≥ 1 và `FLASHSALE_PURCHASE_BURST` ≥ `FLASHSALE_PURCHASE_RATE`. Sai thì Gateway **không khởi động**, lỗi nêu tên hai biến và giá trị nhận được; giá trị không phải số thì lỗi nêu khóa bị sai (D223).

## 5. Test của Gateway

| Test | Kiểm |
|---|---|
| `FlashSaleRoutesTest` (thêm) | `CUSTOMER` qua tới máy chủ giả; `ADMIN`, `MERCHANT` → 403; không JWT → 401; mọi phương thức khác `POST` vào đường mua → không dùng route chặt (rơi về route chung, kết quả `405` hoặc `404` từ máy chủ giả); đường mua không nằm trong `public-paths` |
| `PurchaseRateLimitTest` (mới) | 5 yêu cầu liên tiếp qua, yêu cầu thứ 6 trong cùng giây → `429`; yêu cầu `429` không tới máy chủ giả; khách B không bị ảnh hưởng bởi khách A; hết giây thì mua lại được; bucket của route chung của cùng khách **không** bị tiêu; khóa trong Redis có mã route `flashsale-service-purchase`. Vì script tính theo **giây nguyên**, ngưỡng khẳng định là "tối đa `burst + rate × (số ranh giới giây vượt qua + 1)`", không phải đúng 7 (ghi chú của `RateLimitTest`) |
| `PurchaseRateLimitConfigTest` (mới, D223) | đổi hai biến thành 1 và 3 thì ngưỡng đường mua đổi theo, đường khác vẫn 10/20; giá trị mặc định khởi động được; `0,5`, `-1,5`, `2,0`, `2,-1`, `5,4`, `5,2` không khởi động và lỗi nêu tên hai biến cùng giá trị; `abc,5`, `2,abc` không khởi động và lỗi nêu khóa bị sai |
| Biến dạng đường (`PurchasePathVariantsTest`, socket thô; phía service `ReservationPathVariantsTest`, cũng socket thô tới cổng thật, gồm **mọi** đường mà Gateway chuyển tiếp) | `//reservations`, `/./reservations`, `/sessions/../reservations`, `/sessions/%2e%2e/reservations`, `/%72eservations`, `/reservations/`, `/reservations;a=b`, `/reservations%2F`, `/Reservations`: mỗi ca hoặc bị chặn, hoặc đi qua route `flashsale-service-purchase`, hoặc tới service bằng một đường mà service trả `404`. **Ca nào tới được đường mua ngoài route chặt thì DỪNG và hỏi sinh viên** |

`application-test.yml` của Gateway **thay cả** danh sách `public-paths`; kiểm lại ở implement rằng test không dựa vào danh sách cũ.
