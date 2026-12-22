# API Merchant của flashsale-service (013)

Vai trò `MERCHANT`. Hình dạng và mã lỗi: [common.md](common.md). Mỗi Merchant sở hữu đúng một quán (QĐ4). Nguồn: FR-201–FR-208, FR-213, research D187, D190, D193.

## 1. `GET /merchant/sessions?page=&size=`

Chỉ phiên `SCHEDULED` (mở đăng ký), sắp theo `start_at` tăng dần. `200`: `PageResponse<SessionView>` (bản Merchant: không `cancelReason`, `version`).

## 2. `POST /merchant/items`

```json
{ "sessionId": 7, "dishId": 901, "salePrice": 29000, "totalQuantity": 100, "maxPerCustomer": 2 }
```

`maxPerCustomer` tùy chọn (mặc định 1). **Thứ tự xử lý** (dừng ở lỗi đầu tiên):
1. Kiểm dạng: `sessionId`, `dishId` số nguyên dương; `salePrice` > 0; `totalQuantity` ≥ 1; `maxPerCustomer` 1–99 và ≤ `totalQuantity`; thiếu trường bắt buộc → `400 VALIDATION_ERROR` theo trường.
2. Phiên có và `SCHEDULED` → `404 SESSION_NOT_FOUND`, `409 SESSION_NOT_SCHEDULED`.
3. Món chưa đăng ký trong phiên (mọi trạng thái) → `409 ITEM_ALREADY_REGISTERED`.
4. `order-lookup` (một mã): quán `APPROVED`, `ownerId == X-User-Id`, món thuộc quán đó, `APPROVED`, chưa xóa. Trượt bất kỳ điều nào → **`404 DISH_NOT_FOUND`** (một thông điệp chung). **Không xét** `available` và trạng thái mở cửa (FR-213). restaurant-service lỗi → `503 RESTAURANT_SERVICE_UNAVAILABLE`, **không lưu**.
5. `salePrice` < giá gốc lấy từ restaurant-service → `400 VALIDATION_ERROR` tại `salePrice`.
6. Giao dịch ngắn: đọc phiên `FOR SHARE`, kiểm lại `SCHEDULED`, `INSERT` `PENDING` (bản chụp tên quán, tên món, ảnh, giá gốc; `merchant_id`, `restaurant_id` từ bước 4). Vi phạm `uq_flash_sale_items_session_dish` do đua → `409 ITEM_ALREADY_REGISTERED`.

`201` `ItemView` (`status = PENDING`). Sau khi lưu không có đường sửa giá, số suất, hạn mức (FR-207).

## 3. `GET /merchant/items?sessionId=&page=&size=`

Chỉ đăng ký của **chính người gọi** (`merchant_id = X-User-Id`); `sessionId` (tùy chọn) lọc theo phiên. Sắp theo `created_at` giảm dần. Mỗi dòng là `ItemView` kèm `sessionStatus` (phiên `ACTIVE`, `ENDED`, `CANCELLED` vẫn hiện; đăng ký `PENDING` giữ nguyên, FR-214), `reviewNote` khi `REJECTED`. `200`: `PageResponse<ItemView>`. Đăng ký của Merchant khác không bao giờ xuất hiện (không phải `403`).

## 4. Không có ở 013

Sửa hay xóa đăng ký, đăng ký lại sau từ chối, xem đăng ký của người khác, xem số suất đã bán.
