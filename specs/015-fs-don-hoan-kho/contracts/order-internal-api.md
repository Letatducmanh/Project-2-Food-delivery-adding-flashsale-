# Hợp đồng nội bộ: `GET /internal/flash-sale-orders` (order-service)

Dùng cho job dự phòng của flashsale-service. Căn cứ: [research.md](../research.md) D236. Gateway chặn `/api/*/internal/**`; đường này không cần danh tính và không trả dữ liệu cá nhân.

## Yêu cầu

`GET /internal/flash-sale-orders?reservationIds=<uuid>&reservationIds=<uuid>`

Từ 1 đến 50 mã. Thiếu tham số, quá 50 mã hoặc mã sai dạng: `400 VALIDATION_ERROR`. Mã lặp được gộp.

## Phản hồi `200`

Một phần tử cho **mỗi** mã được hỏi:

```json
{
  "orders": [
    { "reservationId": "3f2b8c1e-5d9a-4c71-b0a4-2f6d8e9a1c33", "found": true,
      "orderId": 412, "status": "CANCELLED", "cancelReason": "PAYMENT_TIMEOUT" },
    { "reservationId": "9a7d4e10-1b2c-4d3e-8f50-6a7b8c9d0e1f", "found": false,
      "orderId": null, "status": null, "cancelReason": null }
  ]
}
```

`cancelReason` chỉ có khi `status = CANCELLED`.

## Bên gọi hiểu thế nào

| Nhận được | Kết luận |
|---|---|
| `found = true`, trạng thái chưa hủy và chưa hoàn tất | có đơn: lượt giữ thành `ORDERED` |
| `found = true`, `COMPLETED` | lượt giữ thành `COMPLETED` |
| `found = true`, `CANCELLED` | hoàn kho |
| `found = false` | không có đơn: hoàn kho `ORDER_NOT_CREATED` |
| mã vắng mặt, `found = true` mà thiếu mã đơn, trạng thái lạ, `CANCELLED` thiếu lý do | **không trả lời được**: không đổi lượt giữ đó |
| HTTP khác 200 (gồm **404** của bản cũ), hết giờ, mạch mở, JSON hỏng | **không trả lời được**: mọi mã của trang là `UNKNOWN`, không đổi lượt giữ nào; dừng lượt sau trang này |

Bên gọi dùng OpenFeign: nối 1 giây, đọc 2 giây, mạch riêng.
