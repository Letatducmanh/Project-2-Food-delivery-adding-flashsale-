# Hợp đồng giỏ hàng (008, UC13)

Vai trò `CUSTOMER`. Chung: [common.md](common.md). Mọi thao tác ghi đặt lại hạn giỏ 24 giờ; đọc không gia hạn. Redis lỗi → `503 CART_STORE_UNAVAILABLE`. Lời gọi restaurant-service lỗi → `503 RESTAURANT_SERVICE_UNAVAILABLE`.

## 1. Dạng giỏ (`CartView`)

```json
{
  "restaurant": { "id": 144, "name": "Bún Chả Hàng Mành", "acceptingOrders": true, "deliveryFee": 15000 },
  "items": [
    { "lineId": "OTAxfGl0IGjDoG5o", "dishId": 901, "name": "Bún chả", "imageUrl": "/api/restaurant-service/dishes/901/image",
      "note": "ít hành", "quantity": 2, "unitPrice": 45000, "lineTotal": 90000, "available": true }
  ],
  "lineCount": 1,
  "subtotal": 90000,
  "shippingFee": 15000,
  "total": 105000,
  "expiresAt": "2026-12-08T08:00:00Z"
}
```

- Giá, tên, tình trạng lấy **mới** từ restaurant-service mỗi lần trả giỏ (FR-017); giỏ không lưu giá.
- Dòng không còn bán: `available = false`, `unitPrice` và `lineTotal` = `null`, `name` = `null` nếu món không còn tìm thấy; không tính vào `subtotal`.
- `subtotal` = Σ `lineTotal` của dòng còn bán; `shippingFee` = phí giao hiện tại; `total` = `subtotal + shippingFee`. **`total` là con số giao diện gửi lại làm `expectedTotal` khi đặt hàng.** Nếu không dòng nào còn bán: `subtotal` = 0, `total` = `shippingFee`.
- Giỏ trống: `{"restaurant": null, "items": [], "lineCount": 0, "subtotal": 0, "shippingFee": 0, "total": 0, "expiresAt": null}` và **không** gọi restaurant-service.
- `restaurant.acceptingOrders` = quán `APPROVED` và `OPEN`.

## 2. `GET /cart`

`200 CartView`.

## 3. `POST /cart/items` — thêm món

```json
{ "dishId": 901, "quantity": 2, "note": "  ít hành ", "replaceCart": false }
```

| Trường | Quy tắc |
|---|---|
| `dishId` | bắt buộc, số nguyên dương |
| `quantity` | bắt buộc, 1–99 |
| `note` | tùy chọn; bỏ khoảng trắng hai đầu, NFC, rỗng = không ghi chú; ≤ 200 ký tự; không ký tự điều khiển |
| `replaceCart` | tùy chọn, mặc định `false` |

Thứ tự kiểm: trường (`400`) → lời gọi `order-lookup` cho `dishId` → món không có/không `APPROVED`/đã xóa/quán không `APPROVED` (`404 DISH_NOT_FOUND`) → quán `PAUSED` (`409 RESTAURANT_NOT_ACCEPTING_ORDERS`) → hết món (`409 DISH_UNAVAILABLE`, không có `details`) → script Lua: khác quán và `replaceCart = false` (`409 CART_RESTAURANT_CONFLICT`, `details.currentRestaurant` lấy tên qua cùng lời gọi), gộp vượt 99 (`409 CART_QUANTITY_EXCEEDED`), dòng mới thứ 31 (`409 CART_FULL`). `replaceCart = true` và khác quán: xóa giỏ cũ rồi thêm, **trong cùng script**.

Thành công: `200 CartView`.

## 4. `PATCH /cart/items/{lineId}` — đổi số lượng hoặc ghi chú

```json
{ "quantity": 3, "note": "không hành" }
```

Ít nhất một trường. `quantity` 1–99. `note` như mục 3 (gửi `""` để bỏ ghi chú). Ghi chú mới trùng dòng khác **cùng món** → gộp; tổng > 99 → `409 CART_QUANTITY_EXCEEDED`, giỏ không đổi. `lineId` không có → `404 CART_LINE_NOT_FOUND`. Không gọi `order-lookup` để kiểm; trả `200 CartView` (có gọi để lấy giá).

## 5. `DELETE /cart/items/{lineId}` — xóa một dòng

`200 CartView`. Xóa dòng cuối → giỏ trống, không còn quán. `lineId` không có → `404 CART_LINE_NOT_FOUND`.

## 6. `DELETE /cart` — xóa cả giỏ

`204`, kể cả khi giỏ đã trống.
