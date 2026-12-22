# Hợp đồng đường đọc nội bộ của restaurant-service (008, research.md D83)

**Chỉ order-service và flashsale-service gọi** (flashsale-service từ tính năng 013), qua OpenFeign trong mạng Docker (`lb://restaurant-service`). Bị chặn từ ngoài ở Gateway (`denied-paths`, [gateway-delta.md](gateway-delta.md)). Không có `X-User-*`, không đòi vai trò.

## `GET /internal/order-lookup?dishIds={id},{id},...`

- `dishIds`: 1–31 số nguyên dương, ngăn bằng dấu phẩy (Spring cũng nhận lặp tham số); trùng được gộp. Thiếu, rỗng, không phải số, ≤ 0, quá 31 mã khác nhau → `400 VALIDATION_ERROR` tại `dishIds` (phong bì lỗi của restaurant-service).
- Đọc **thẳng database** (một truy vấn `dishes` nối `restaurants` theo `dishes.restaurant_id`), giao dịch chỉ đọc, **không** dùng đệm Redis của 006.
- Món xóa mềm vẫn được trả (`deleted = true`). Món không tồn tại thì vắng mặt.

`200`:

```json
{
  "dishes": [
    { "id": 901, "restaurantId": 144, "name": "Bún chả", "price": 45000,
      "approvalStatus": "APPROVED", "deleted": false, "available": true, "hasImage": true }
  ],
  "restaurants": [
    { "id": 144, "name": "Bún Chả Hàng Mành", "ownerId": 77, "approvalStatus": "APPROVED",
      "operatingStatus": "OPEN", "deliveryFee": 15000 }
  ]
}
```

- `restaurants` gồm mọi quán có ít nhất một món trong `dishes` (kể cả quán chưa duyệt), mỗi quán một lần.
- Không trả khóa tệp ảnh, số điện thoại, địa chỉ quán.
- Thứ tự phần tử không có ý nghĩa.
- Phương thức khác `GET` → `405`.

## Test ở restaurant-service

Trả đúng trạng thái thô cho: món `APPROVED`/`PENDING`/`REJECTED`/`REMOVED`, món xóa mềm, hết món, có và không có ảnh, quán `PENDING`/`APPROVED`/`REJECTED`, `OPEN`/`PAUSED`, món của hai quán trong một lần gọi, mã không tồn tại, trùng mã, 31 và 32 mã. Đọc không chạm Redis (Redis dừng vẫn trả đúng). Sửa giá món rồi gọi lại thấy giá mới ngay (không đệm).

## Bên gọi thứ hai: flashsale-service (013)

flashsale-service gọi cùng đường, **cùng hợp đồng, không đổi trường nào**, ở hai nơi:
- đăng ký món (Merchant): một mã món mỗi lời gọi, dùng `dishes[].{id, restaurantId, name, price, approvalStatus, deleted, hasImage}` và `restaurants[].{id, name, ownerId, approvalStatus}`; **không** dùng `available`, `operatingStatus`, `deliveryFee`;
- nạp suất vào Redis (bộ lập lịch): tối đa 31 mã mỗi lời gọi (giới hạn của đường này; flashsale-service chia lô), kiểm lại món còn `APPROVED`, chưa xóa mềm và quán còn `APPROVED`.
Gateway vẫn chặn đường này từ ngoài (`denied-paths`). Chi tiết: `specs/013-fs-phien/research.md` D193, D194.
