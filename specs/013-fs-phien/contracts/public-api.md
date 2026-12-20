# API công khai của flashsale-service (013)

Khách không cần đăng nhập. Hình dạng lỗi: [common.md](common.md). Nguồn: FR-004, FR-308–FR-310, research D187, D200. Chỉ đọc; **không** ghi Redis.

## `GET /sessions`

Ngoài: `GET /api/flashsale-service/sessions`. Không tham số. Đường **chính xác** duy nhất công khai của service (Gateway: [gateway-delta.md](gateway-delta.md)); mọi phương thức khác ngoài `GET`/`HEAD` trả `405 METHOD_NOT_ALLOWED`. Phản hồi có `Cache-Control: no-store`.

`200`:

```json
{
  "serverTime": "2026-12-20T04:59:58Z",
  "sessions": [
    {
      "sessionId": 7, "name": "Flash Sale trưa 12h",
      "startAt": "2026-12-20T05:00:00Z", "endAt": "2026-12-20T06:00:00Z",
      "status": "ACTIVE",
      "itemsAvailable": true,
      "items": [
        { "itemId": 31, "restaurantId": 144, "restaurantName": "Bún Chả Hàng Mành",
          "dishId": 901, "dishName": "Bún chả", "imageUrl": "/api/restaurant-service/dishes/901/image",
          "originalPrice": 45000, "salePrice": 29000, "discountPercent": 35,
          "maxPerCustomer": 2, "remaining": 87 }
      ]
    },
    {
      "sessionId": 8, "name": "Flash Sale tối", "startAt": "2026-12-20T11:00:00Z", "endAt": "2026-12-20T12:00:00Z",
      "status": "SCHEDULED", "itemsAvailable": true,
      "items": [
        { "itemId": 35, "restaurantId": 150, "restaurantName": "Cơm Niêu Ngon", "dishId": 910, "dishName": "Cơm niêu cá kho",
          "imageUrl": null, "originalPrice": 80000, "salePrice": 59000, "discountPercent": 26, "maxPerCustomer": 1 }
      ]
    }
  ]
}
```

### Quy tắc

| Điều | Nội dung |
|---|---|
| Phiên trả về | `ACTIVE` (mọi phiên) rồi `SCHEDULED` (gần nhất, tối đa `app.flashsale.public.scheduled-limit`, mặc định 10); sắp theo `startAt` tăng dần trong mỗi nhóm; không có `ENDED`, `CANCELLED` |
| Món trả về | chỉ đăng ký `APPROVED`; sắp theo `itemId` tăng dần; không có `PENDING`, `REJECTED`, `REMOVED` |
| Phiên `SCHEDULED` | liệt kê **mọi** đăng ký `APPROVED` từ database; **không có** `remaining` |
| Phiên `ACTIVE` | chỉ liệt kê món **đã nạp vào Redis** (có `fs:stock:{itemId}`); món bị bỏ qua lúc nạp bị ẩn; `remaining` = số suất còn lại (≥ 0), `0` nghĩa là hết (vẫn liệt kê) |
| `itemsAvailable` | `true` bình thường. `false` chỉ ở phiên `ACTIVE` khi **Redis lỗi hoặc quá hạn chờ**: khi đó `items` là `[]`, các phần còn lại (phiên `SCHEDULED` đầy đủ, thông tin phiên `ACTIVE`) vẫn trả `200` |
| `discountPercent` | `floor((originalPrice − salePrice) × 100 / originalPrice)` |
| `imageUrl` | đường ảnh công khai tương đối hoặc `null` |
| `serverTime` | giờ của service lúc trả lời, để giao diện căn đồng hồ đếm ngược |
| `remaining` | chỉ để tham khảo (FR-310); kết quả mua chính thức thuộc spec 014 |

### Không bao giờ có trong phản hồi

`merchantId`, `createdBy`, `reviewedBy`, `reviewNote`, `cancelReason`, `version`, `soldQuantity`, `status` của đăng ký, `createdAt`/`updatedAt`. Có `sessionId`, `itemId`, `restaurantId`, `dishId` (mã công khai, 014 và 016 cần để mua).

### Lỗi

Không có lỗi nghiệp vụ. Database lỗi → `500 INTERNAL_ERROR` (thông báo chung). Redis lỗi **không** là lỗi (xem `itemsAvailable`).
