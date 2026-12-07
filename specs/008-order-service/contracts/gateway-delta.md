# Thay đổi ở api-gateway (008)

Tệp sửa: `api-gateway/src/main/resources/application.yml`. Kiểm `api-gateway/src/test/resources/application-test.yml`: khóa nào tệp test ghi đè (danh sách thay thế nguyên khối) thì sửa cả ở đó.

## 1. Route

Route `order-service` (`/api/order-service/**`, `StripPrefix=2`, 1MB, `RequestRateLimiter`) **đã có từ 001, không đổi**. Không thêm route công khai cho order-service.

## 2. Chặn đường nội bộ (research.md D84)

```yaml
app:
  gateway:
    denied-paths:
      - /api/*/actuator
      - /api/*/actuator/**
      # 008: đường nội bộ giữa các service (restaurant-service /internal/order-lookup cho order-service).
      # Luôn 403, kiểm trước xác thực, mọi phương thức; route bắt-tất-cả /api/restaurant-service/** không chuyển tiếp được.
      - /api/*/internal
      - /api/*/internal/**
```

## 3. Luật vai trò (research.md D90)

```yaml
    role-rules:
      # (giữ ba luật của 004)
      - pattern: /api/order-service/cart
        roles: [CUSTOMER]
      - pattern: /api/order-service/cart/**
        roles: [CUSTOMER]
      - pattern: /api/order-service/orders
        roles: [CUSTOMER]
      - pattern: /api/order-service/orders/**
        roles: [CUSTOMER]
      - pattern: /api/order-service/merchant/orders
        roles: [MERCHANT]
      - pattern: /api/order-service/merchant/orders/**
        roles: [MERCHANT]
```

## 4. Test định tuyến mới (`api-gateway`, theo mẫu `SecurityChainOrderTest`, máy chủ giả `MockDownstreamApplication`)

| # | Yêu cầu | Kỳ vọng |
|---|---|---|
| G1 | `GET`, `POST`, `HEAD` `/api/restaurant-service/internal/order-lookup?dishIds=1`, không token | `403 FORBIDDEN`, máy chủ giả không nhận yêu cầu |
| G2 | Như G1 với token `CUSTOMER`, `MERCHANT`, `ADMIN` | `403 FORBIDDEN`, không chuyển tiếp |
| G3 | `/api/restaurant-service/internal`, `/api/order-service/internal/x/y` | `403 FORBIDDEN` |
| G4 | `/api/restaurant-service/restaurants` (công khai), `/api/restaurant-service/restaurants/me` (MERCHANT) | như trước (không hồi quy) |
| G5 | `/api/order-service/cart`, `/cart/items/x`, `/orders`, `/orders/1/cancel` với `CUSTOMER` | chuyển tiếp, `X-User-Roles: CUSTOMER` |
| G6 | Như G5 với `MERCHANT`, `ADMIN` | `403 FORBIDDEN` |
| G7 | `/api/order-service/merchant/orders/pending`, `/merchant/orders/1/confirm` với `MERCHANT` | chuyển tiếp; với `CUSTOMER` → `403` |
| G8 | Đường order-service bất kỳ không token | `401` |
| G9 | Biến dạng đường tới `/internal` (bổ sung khi lập task): `/api/restaurant-service//internal/order-lookup`, `/api/restaurant-service/./internal/order-lookup`, `/api/restaurant-service/restaurants/../internal/order-lookup`, `/api/restaurant-service/restaurants/%2e%2e/internal/order-lookup`, `/api/restaurant-service/%69nternal/order-lookup`, `/api/restaurant-service/INTERNAL/order-lookup`, `/api/restaurant-service/Internal/order-lookup`; có và không có token | bị chặn (`403` hoặc `400`), máy chủ giả **không** nhận yêu cầu. Ca nào trượt thì ghi rõ trong báo cáo, không tự sửa Gateway ngoài phạm vi task |

## 5. Ghi chú cảnh báo

Thêm vào chú thích của `public-paths`: không bao giờ đặt `/internal/**` vào `public-paths`; `denied-paths` được kiểm trước nên đằng nào cũng bị chặn.
