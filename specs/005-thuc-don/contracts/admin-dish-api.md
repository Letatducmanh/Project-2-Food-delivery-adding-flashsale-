# Hợp đồng HTTP: kiểm duyệt món của Admin (tính năng 005)

Bổ sung vào hợp đồng của 004; định dạng lỗi và header Gateway giữ nguyên (mục 17 và 18 của `specs/004-nha-hang/contracts/restaurant-api.md`); bảng mã lỗi bổ sung ở `contracts/menu-api.md` mục 9. URL ngoài là `/api/restaurant-service/<đường-dẫn>`. Mọi đường đòi vai trò `ADMIN` (luật `/admin/**` ở Gateway của 004 đã phủ; service tự kiểm lại). `X-User-Id` của Admin được ghi vào `reviewed_by`.

| # | Thao tác | Phương thức, URL ngoài | Ghi |
|---|----------|------------------------|-----|
| 15 | Hàng chờ món | `GET /api/restaurant-service/admin/dishes/pending?page&size` | đọc |
| 16 | Chi tiết một món | `GET .../admin/dishes/{dishId}` | đọc |
| 17 | Ảnh một món (có đăng nhập) | `GET .../admin/dishes/{dishId}/image` | đọc; xem `dish-image.md` |
| 18 | Danh sách món của một quán | `GET .../admin/restaurants/{restaurantId}/dishes?status&page&size` | đọc |
| 19 | Duyệt món | `POST .../admin/dishes/{dishId}/approve` | đổi trạng thái; ghi `DishApproved` |
| 20 | Từ chối món | `POST .../admin/dishes/{dishId}/reject` | đổi trạng thái; ghi `DishRejected` |
| 21 | Gỡ món vi phạm | `POST .../admin/dishes/{dishId}/remove` | đổi trạng thái; **không** ghi sự kiện |

Số lần gọi từ hàng chờ tới quyết định cuối cho một món (SC-002) là 3: đường 15, 16, rồi 19 hoặc 20 (không kể đường 17 để xem ảnh).

Món đã xóa mềm hoặc không tồn tại → `404 DISH_NOT_FOUND` ở mọi đường có `{dishId}` (FR-031). `{restaurantId}` không tồn tại → `404 RESTAURANT_NOT_FOUND`. Đường 18 không trùng đường `GET /admin/restaurants/{id}` của 004 (thêm đoạn `/dishes`).

## 0. Hình dạng dữ liệu

### `PendingDishItem` (đường 15)

```json
{
  "id": 31,
  "name": "Bún bò Huế",
  "price": 55000,
  "restaurantId": 7,
  "restaurantName": "Quán Bún Bò Cô Ba",
  "submittedAt": "2026-11-25T08:00:00Z",
  "requestType": "RESUBMISSION"
}
```

`requestType` ∈ `NEW` (món chưa từng có quyết định của Admin) hoặc `RESUBMISSION` (món đã từng được duyệt hoặc bị từ chối rồi được chủ quán sửa và gửi lại) (FR-026). `submittedAt` là thời điểm gửi gần nhất.

### `AdminDishView` (đường 16)

`DishView` của `menu-api.md` mục 0 (đủ `version`, `approvalStatus`, `reviewNote`, `reviewedBy`, `reviewedAt`, `available`, `submittedAt`, `createdAt`, `updatedAt`, `categoryId`, `categoryName`) cộng:

```json
{
  "requestType": "NEW",
  "restaurant": {
    "id": 7, "name": "Quán Bún Bò Cô Ba", "ownerId": 42, "phone": "0901234567",
    "street": "12 Nguyễn Trãi", "ward": "Phường Bến Thành", "province": "TP. Hồ Chí Minh"
  }
}
```

`requestType` có ở mọi trạng thái (ý nghĩa: món đã từng được gửi lại hay chưa). Số điện thoại và địa chỉ quán có ở đây vì Admin cần thông tin quán để duyệt (FR-027); không có ở hàng chờ (đường 15) hay danh sách theo quán (đường 18).

### `AdminRestaurantDishItem` (đường 18)

```json
{ "id": 31, "name": "Bún bò Huế", "price": 55000, "approvalStatus": "APPROVED", "available": true, "updatedAt": "2026-11-25T03:15:42Z" }
```

### Trang kết quả

Như `menu-api.md` mục 0: `page` từ 0 (mặc định 0), `size` mặc định 20 tối đa 100; ngoài khoảng là `400 VALIDATION_ERROR` tại `page` hoặc `size`.

## 1. Hàng chờ món (đường 15, FR-026)

`200` trang `PendingDishItem`: chỉ món `PENDING` chưa xóa mềm, sắp theo `submittedAt` tăng dần rồi `id` tăng dần (món sửa lại hoặc gửi lại xếp theo lần gửi lại, tức vào cuối hàng). Món nằm trong hàng chờ đã khóa sửa, đổi giá, còn/hết, đổi danh mục, nên `submittedAt` và nội dung của dòng không đổi trong lúc chờ; món bị xóa mềm hoặc được xử lý rời hàng chờ.

## 2. Chi tiết món (đường 16, FR-027, UC32.1)

`200` + `AdminDishView`, ở **mọi trạng thái** (`PENDING`, `APPROVED`, `REJECTED`, `REMOVED`) miễn chưa xóa mềm. Ảnh lấy ở đường 17 (không có URL trong thân).

## 3. Danh sách món của một quán (đường 18, FR-027a)

`GET /admin/restaurants/{restaurantId}/dishes?status=APPROVED&page=0&size=20`:

- `status` tùy chọn, một trong `PENDING`, `APPROVED`, `REJECTED`, `REMOVED`; giá trị khác → `400 VALIDATION_ERROR` tại `status`; vắng = mọi trạng thái.
- `200` trang `AdminRestaurantDishItem` của món chưa xóa mềm, theo `id` tăng dần. Quán tồn tại nhưng chưa có món (kể cả quán chưa duyệt) → trang rỗng, không lỗi. `restaurantId` không tồn tại hoặc không phải số nguyên dương 64 bit → `404 RESTAURANT_NOT_FOUND`.
- Thứ tự kiểm: `page`, `size` (400) → `status` (400) → quán (404). Tham số sai được báo kể cả khi quán không tồn tại; khi `page` hoặc `size` và `status` cùng sai thì chỉ trả lỗi của `page`, `size`.
- Mã quán lấy từ đâu: từ `restaurantId` của hàng chờ món (đường 15) và chi tiết món (đường 16), từ hàng chờ hồ sơ và hàng chờ giấy mới của 004, hoặc do người khác báo. Không có đường liệt kê mọi quán (`research.md` D23).

## 4. Duyệt món (đường 19, FR-028)

`POST /admin/dishes/{dishId}/approve`, không thân. Món phải `PENDING`.

`200` + `AdminDishView`: `approvalStatus = APPROVED`, `reviewedBy`, `reviewedAt`, `reviewNote = null`; món rời hàng chờ; đúng một sự kiện `DishApproved` ghi **cùng giao dịch** (`restaurant-events.md`). Khách thấy món ở tính năng 006 (ảnh công khai xem được ngay, `dish-image.md`).

## 5. Từ chối món (đường 20, FR-029)

`POST /admin/dishes/{dishId}/reject`, JSON `{ "reason": "Ảnh món không rõ, mô tả sai" }`. `reason`: bắt buộc, bỏ khoảng trắng hai đầu, không rỗng, ≤ 500 ký tự (như 004). Món phải `PENDING`.

`200` + `AdminDishView`: `approvalStatus = REJECTED`, `reviewNote = reason`, `reviewedBy`, `reviewedAt`; đúng một sự kiện `DishRejected` (kèm `reason`) cùng giao dịch. Chủ quán thấy trạng thái và lý do khi mở danh sách món (đường 6, 8); không có thông báo chủ động.

## 6. Gỡ món vi phạm (đường 21, FR-030, UC32.3)

`POST /admin/dishes/{dishId}/remove`, JSON `{ "reason": "Món vi phạm quy định về nguồn gốc" }`; quy tắc `reason` như đường 20. Món phải `APPROVED`.

`200` + `AdminDishView`: `approvalStatus = REMOVED`, `reviewNote = reason`, `reviewedBy`, `reviewedAt`. `REMOVED` là **trạng thái cuối**: chủ quán không sửa, không gửi lại (`DISH_REMOVED`), chỉ xóa mềm được; muốn bán lại phải tạo món mới (mã mới, duyệt từ đầu). Ảnh công khai trả `404` ngay (đường công khai kiểm trạng thái mỗi lần, bộ nhớ đệm tối đa 60 giây, `research.md` D24). Gỡ món **không** tự hủy đăng ký Flash Sale và **không** ghi sự kiện (spec C6).

## 7. Lỗi chung của đường 19, 20, 21

| HTTP | `code` | Khi nào |
|------|--------|---------|
| 400 | `VALIDATION_ERROR` | Đường 20, 21: `reason` thiếu, rỗng sau khi bỏ khoảng trắng, hoặc quá 500 ký tự (`errors[].field = reason`) |
| 404 | `DISH_NOT_FOUND` | Món không tồn tại hoặc đã xóa mềm |
| 409 | `ALREADY_PROCESSED` | Đường 19, 20: món không còn `PENDING` (Admin khác vừa xử lý, hoặc đã duyệt, từ chối, gỡ). Đường 21: món đã `REMOVED`. Không đổi dữ liệu, không sự kiện (FR-031). Hai Admin xử lý đồng thời cùng một món: đúng một thành công, người sau nhận mã này (SC-006) |
| 409 | `DISH_STATE_INVALID` | Đường 21 khi món đang `PENDING` hoặc `REJECTED` (chỉ gỡ được món đã duyệt) |

Thứ tự kiểm đường 20, 21: `reason` (400) → món (404) → trạng thái (409). Lý do sai trả `400` kể cả khi món không tồn tại hoặc đã được xử lý.

Đường 15, 16, 18 là đọc nên chỉ có `400`, `404`, `401`/`403`. Đường 17 (ảnh) có thêm `304` và `500 IMAGE_FILE_MISSING` (`dish-image.md`).

## 8. Ma trận trạng thái của Admin (tóm tắt)

| Thao tác | `PENDING` | `APPROVED` | `REJECTED` | `REMOVED` |
|----------|-----------|------------|------------|-----------|
| Duyệt | → `APPROVED` (+ `DishApproved`) | `ALREADY_PROCESSED` | `ALREADY_PROCESSED` | `ALREADY_PROCESSED` |
| Từ chối | → `REJECTED` (+ `DishRejected`) | `ALREADY_PROCESSED` | `ALREADY_PROCESSED` | `ALREADY_PROCESSED` |
| Gỡ | `DISH_STATE_INVALID` | → `REMOVED` | `DISH_STATE_INVALID` | `ALREADY_PROCESSED` |
