# Thay đổi ở api-gateway (013)

Tệp sửa: `api-gateway/src/main/resources/application.yml` và `api-gateway/src/test/resources/application-test.yml` (danh sách `public-paths` của tệp test **thay thế nguyên khối** danh sách của tệp chính nên phải chép thêm mẫu mới ở cả hai). Nguồn: research D187.

## 1. Route

Route `flashsale-service` (`lb://flashsale-service`, `Path=/api/flashsale-service/**`, `StripPrefix=2`, 1MB, `RequestRateLimiter`) **đã có từ 001, không đổi**. `GatewayIntegrationTest` đã có `flashsale-service` trong danh sách instance tĩnh.

## 2. Luật vai trò

```yaml
    role-rules:
      # (giữ mọi luật của 004, 008, 011)
      # Tính năng 013 (flashsale-service, D187): đường Admin chỉ ADMIN, đường chủ quán chỉ MERCHANT. Liệt kê cả đường gốc
      # lẫn /**. flashsale-service tự kiểm lại vai trò.
      - pattern: /api/flashsale-service/admin
        roles: [ADMIN]
      - pattern: /api/flashsale-service/admin/**
        roles: [ADMIN]
      - pattern: /api/flashsale-service/merchant
        roles: [MERCHANT]
      - pattern: /api/flashsale-service/merchant/**
        roles: [MERCHANT]
```

## 3. Đường công khai (một mẫu chính xác)

```yaml
    public-paths:
      # (giữ mọi đường hiện có)
      # Tính năng 013: khách xem phiên Flash Sale. Đường CHÍNH XÁC, không ký tự đại diện. Mẫu công khai khớp MỌI PHƯƠNG THỨC:
      # flashsale-service chỉ có GET/HEAD ở đường này (phương thức khác trả 405). KHÔNG BAO GIỜ đặt đường ghi dưới /sessions
      # (ví dụ giữ suất ở spec 014 phải ở đường khác, không bắt đầu bằng /sessions).
      - /api/flashsale-service/sessions
```

Mọi đường khác của flashsale-service (không `/admin`, `/merchant`, `/sessions`) **cần token** theo mặc định của Gateway (không có luật vai trò riêng; service trả `404`). `denied-paths` `/api/*/internal/**` đã chặn mọi đường nội bộ, không đổi.

## 4. Test định tuyến mới (`FlashSaleRoutesTest`, theo mẫu `OrderRoutesTest`, máy chủ giả `MockDownstreamApplication`)

| # | Yêu cầu | Kỳ vọng |
|---|---|---|
| F1 | `GET /api/flashsale-service/sessions` không token | chuyển tiếp tới service, không `X-User-*` giả mạo được (đã có `IdentityHeaderTest` chung) |
| F2 | `POST`, `PUT`, `DELETE`, `PATCH /api/flashsale-service/sessions` không token | **không** bị chặn bởi Gateway (mẫu khớp mọi phương thức): máy chủ giả nhận; test này **ghi rõ** hành vi để người đọc thấy vì sao service phải trả `405` (kiểm `405` ở test của service) |
| F3 | `/api/flashsale-service/admin/sessions` (GET, POST), `/admin/sessions/1`, `/admin/sessions/1/cancel`, `/admin/sessions/1/items`, `/admin/items/1/approve` với `ADMIN` | chuyển tiếp, `X-User-Roles: ADMIN` |
| F4 | Như F3 với `CUSTOMER`, `MERCHANT` | `403 FORBIDDEN`, máy chủ giả không nhận |
| F5 | `/api/flashsale-service/merchant/sessions`, `/merchant/items` (GET, POST) với `MERCHANT` | chuyển tiếp |
| F6 | Như F5 với `CUSTOMER`, `ADMIN` | `403 FORBIDDEN` |
| F7 | `/admin/**`, `/merchant/**` không token | `401` |
| F8 | `/api/flashsale-service/sessions/1`, `/api/flashsale-service/anything` không token | `401` (không công khai) |
| F9 | `/api/flashsale-service/internal/x` mọi vai trò và không token | `403 FORBIDDEN` (đã có, kiểm lại cho flashsale) |
| F10 | `/api/restaurant-service/restaurants`, `/api/order-service/cart` | như trước (không hồi quy) |
| F11 | Biến dạng `/api/flashsale-service//admin/sessions`, `/api/flashsale-service/./admin/sessions`, `/api/flashsale-service/sessions/../admin/sessions` không token và với `CUSTOMER` | không bao giờ tới máy chủ giả với vai trò `ADMIN`; ca nào lọt thì ghi rõ trong `tinh-nang-013-ket-qua.md`, không sửa Gateway ngoài phạm vi task |

## 5. Ghi chú

Giới hạn tần suất của route (`RequestRateLimiter`) áp cho cả đường công khai `/sessions`; đường mua có giới hạn chặt hơn là việc của 014.
