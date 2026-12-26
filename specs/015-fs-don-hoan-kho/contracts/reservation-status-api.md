# Hợp đồng: `GET /reservations/{id}` (flashsale-service)

Khách theo dõi lượt giữ của chính mình; 016 dùng để chuyển sang trang thanh toán của 012. Căn cứ: [research.md](../research.md) D241.

Qua Gateway: `GET /api/flashsale-service/reservations/{id}`, vai trò `CUSTOMER`, giới hạn tốc độ chung. Danh tính lấy từ `X-User-Id`.

## Phản hồi `200`

Luôn có đủ năm khóa:

```json
{
  "reservationId": "3f2b8c1e-5d9a-4c71-b0a4-2f6d8e9a1c33",
  "status": "ORDERED",
  "expiresAt": "2026-12-25T10:05:00Z",
  "orderId": 412,
  "releaseReason": null
}
```

| `status` | Nghĩa với khách | `orderId` | `releaseReason` |
|---|---|---|---|
| `RESERVED` | đang tạo đơn | `null` | `null` |
| `ORDERED` | đã có đơn, vào trang thanh toán bằng `orderId` | có | `null` |
| `COMPLETED` | đơn đã hoàn tất | có | `null` |
| `RELEASED` | suất đã bị trả lại | có, hoặc `null` khi không có đơn | `PAYMENT_TIMEOUT`, `ORDER_CANCELLED`, `ORDER_NOT_CREATED` |

`ORDERED` không nói đơn đã trả tiền hay chưa; trạng thái thanh toán đọc từ order-service như 012.

## Lỗi

| HTTP | Mã | Khi |
|---|---|---|
| 401 | `UNAUTHENTICATED` | thiếu danh tính |
| 403 | `FORBIDDEN` | không phải `CUSTOMER` |
| 404 | `NOT_FOUND` | mã không tồn tại, của khách khác, hoặc sai dạng; ba trường hợp có cùng nội dung phản hồi (trừ `traceId` và thời gian) |

Không thêm mã lỗi mới. `GET /reservations` (không có mã) vẫn là `405`.
