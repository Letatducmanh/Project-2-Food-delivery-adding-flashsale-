# Data model: Khách xem quán (006)

Nguồn chuẩn cấu trúc: `database/restaurant-service/V1`, `V2`, `V3`. **006 không thêm migration** (không `V4`, research D51, D52). Dấu `(Dnn)` chỉ quyết định đã duyệt ở [research.md](research.md).

## 1. Bảng được đọc

| Bảng | Cột dùng | Ghi chú |
|------|----------|---------|
| `restaurants` | `id`, `name`, `street`, `ward`, `province`, `delivery_fee`, `approval_status`, `operating_status`, `rating_avg`, `rating_count`, `search_text` | `phone`, `owner_id`, `review_*`, `version`, `open_time`, `close_time`, `description`, `logo_url`, `cover_image_url` **không đọc** ở đường công khai |
| `restaurant_cuisines` | `restaurant_id`, `cuisine_type_id`, `position` | |
| `cuisine_types` | `id`, `name`, `slug`, `icon`, `display_order`, `is_active` | `slug` dùng cho bộ lọc |
| `menu_categories` | `id`, `restaurant_id`, `name`, `display_order` | |
| `dishes` | `id`, `restaurant_id`, `category_id`, `name`, `description`, `price`, `approval_status`, `is_available`, `display_order`, `deleted_at`, `search_text` | `image_url` không đọc |

`Restaurant` và `Dish` (JPA) **không đổi**: đường công khai đọc bằng SQL (D49), nên không cần ánh xạ thêm `rating_*`, `display_order`.

## 2. Đối chiếu yêu cầu với SQL

| Yêu cầu | Cấu trúc | Kết luận |
|---------|----------|----------|
| FR-002, FR-003 quy tắc hiển thị | `approval_status`, `deleted_at` | Đủ |
| FR-007 thứ tự quán | `operating_status`, `rating_avg`, `rating_count`, `id` | Đủ; thứ tự viết tường minh bằng `CASE` |
| FR-010, FR-011 tìm kiếm | `search_text`, chỉ mục `*_search_trgm`, `fn_search_text` | Đủ; từ khóa 2 ký tự không dùng được trigram (research 0.3) |
| FR-012 loại hình | `slug` duy nhất, `is_active` | Đủ |
| FR-013 giá | `idx_dishes_price` | Đủ khi điều kiện không có `OR IS NULL` |
| FR-017 thứ tự thực đơn | `display_order` của danh mục và món | Đủ (`display_order` của món hiện đều 0) |

## 3. Redis

| Khóa | Giá trị | Thời gian sống | Ai ghi | Ai xóa |
|------|---------|----------------|--------|--------|
| `restaurant:detail::{id}` | JSON `{"v":1,"data":PublicRestaurantDetail}` (D39) | `app.public-cache.restaurant-ttl`, 10 phút | lượt đọc (script nạp) | script làm mất hiệu lực; script dọn |
| `restaurant:menu::{restaurantId}` | JSON `{"v":1,"data":PublicMenu}` | như trên | như trên | như trên |
| `restaurant:gen::{id}` | số nguyên dạng chữ; vắng = `0` | không đặt (D41) | script làm mất hiệu lực (`INCR`) | không ai |
| `cuisine-types::all` | JSON `{"v":1,"data":[CuisineTypeResponse]}` | `app.public-cache.cuisine-types-ttl`, 24 giờ | lượt đọc | hết hạn; script dọn; bản hỏng |

### 3.1. Hai script Lua

Làm mất hiệu lực, `KEYS = [gen, detail, menu]` (tăng **trước** khi xóa, một thao tác nguyên tử):

```lua
redis.call('INCR', KEYS[1])
for i = 2, #KEYS do redis.call('DEL', KEYS[i]) end
return 1
```

Nạp có điều kiện, `KEYS = [gen, data]`, `ARGV = [genĐãĐọc, giáTrị, ttlMili]`:

```lua
if (redis.call('GET', KEYS[1]) or '0') == ARGV[1] then
  redis.call('SET', KEYS[2], ARGV[2], 'PX', ARGV[3])
  return 1
end
return 0
```

### 3.2. Luồng đọc chi tiết và thực đơn

1. `MGET data gen` (một lượt đi về; số thế hệ được đọc **trước** database). Lỗi hoặc quá 500 ms → ghi `WARN`, đọc database, trả, **không đụng Redis nữa**.
2. Có `data` đọc được và đúng dạng → trả.
3. Có `data` hỏng → `DEL data`; xóa lỗi → đọc database, trả, dừng.
4. Đọc database. Không tìm thấy → `404`, không ghi đệm.
5. Chạy script nạp với số thế hệ ở bước 1. Lỗi → `WARN`, bỏ qua. Trả dữ liệu vừa đọc.

Mỗi lượt đọc chịu tối đa **một** lần chờ Redis lỗi, trừ ngoại lệ đã biết ở FR-022: service khởi động lúc Redis treo (chưa từng nối được) thì lượt đọc đồng thời chờ nối tiếp (D46).

Danh sách loại hình: cùng luồng, không có số thế hệ; nạp bằng `SET ... PX`.

### 3.3. Luồng ghi

Trong giao dịch: thao tác nghiệp vụ gọi `invalidateAfterCommit(restaurantId)` → commit → `afterCommit` chạy script làm mất hiệu lực → phương thức trả → phản hồi. Rollback → không chạy. Script lỗi → `WARN`, phản hồi không đổi (D44, FR-021).

### 3.4. Vì sao lượt đọc đồng thời không nạp bản cũ

| Thứ tự | Số thế hệ lượt đọc thấy | Kết quả |
|--------|------------------------|---------|
| Đọc số → đọc DB cũ → commit → tăng số → nạp | cũ | nạp bị từ chối |
| Đọc số → commit → đọc DB mới → tăng số → nạp | cũ | nạp bị từ chối (bỏ một lần đệm, không sai) |
| Commit → đọc số cũ → đọc DB mới → nạp → tăng số và xóa | cũ | bản mới bị xóa, lượt sau nạp lại |
| Tăng số → đọc số mới → đọc DB (đã commit) → nạp | mới | nạp bản mới |

Bất biến cần giữ: số chỉ tăng **sau** commit; lượt đọc đọc số **trước** database. Khi script làm mất hiệu lực lỗi thì không còn bảo đảm này (hạn chế đã nêu ở spec).

## 4. Bảng điểm xóa đệm (FR-020)

Đường dẫn tính từ `restaurant-service/src/main/java/vn/giaodoan/restaurant/`; số dòng là dòng khai báo phương thức ngày 2026-12-01. Test ở `CacheInvalidationTest`, mỗi dòng một phương thức test: nạp đệm chi tiết và thực đơn → gọi đường HTTP → khẳng định số thế hệ tăng đúng 1, hai khóa đã xóa, lần đọc kế tiếp phản ánh thay đổi.

Bước "nạp đệm" **không áp dụng cho W16, W17**: quán đang chờ duyệt trả `404` và không được đệm. Cách kiểm hai dòng này (đặt sẵn khóa) ở task T058 của [tasks.md](tasks.md).

| # | Thao tác (HTTP của service) | Vị trí gọi | Không gọi khi | Test | Lần đọc kế tiếp phải thấy |
|---|----------------------------|-----------|---------------|------|--------------------------|
| W01 | Thêm món `POST /restaurants/me/dishes` | `menu/DishWriter.create` (59) | lỗi | `w01CreateDish` | thực đơn không đổi (món chờ duyệt) nhưng đệm bị xóa |
| W02 | Sửa món `PUT /restaurants/me/dishes/{id}` | `menu/DishWriter.edit` (86) | `UNCHANGED`, lỗi | `w02EditDish` | món biến khỏi thực đơn |
| W03 | Đổi danh mục món `PUT .../{id}/category` | `menu/DishWriter.changeCategory` (124) | `UNCHANGED`, lỗi | `w03ChangeDishCategory` | món ở nhóm mới |
| W04 | Đổi giá `PUT .../{id}/price` | `menu/DishWriter.changePrice` (147) | `UNCHANGED`, lỗi | `w04ChangePrice` | giá mới (hoặc món ẩn khi gửi lại) |
| W05 | Còn, hết món `PUT .../{id}/availability` | `menu/DishWriter.setAvailability` (170) | `UNCHANGED`, lỗi | `w05SetAvailability` | trạng thái mới |
| W06 | Xóa món `DELETE .../{id}` | `menu/DishWriter.softDelete` (188) | lỗi | `w06DeleteDish` | món biến mất |
| W07 | Tạo danh mục `POST /restaurants/me/menu-categories` | `menu/MerchantMenuCategoryService.create` (48) | lỗi | `w07CreateCategory` | thực đơn không đổi (danh mục rỗng ẩn), đệm bị xóa |
| W08 | Đổi tên danh mục `PUT .../{categoryId}` | `menu/MerchantMenuCategoryService.rename` (62) | lỗi | `w08RenameCategory` | tên mới |
| W09 | Sắp xếp danh mục `PUT .../order` | `menu/MerchantMenuCategoryService.reorder` (79) | lỗi | `w09ReorderCategories` | thứ tự mới |
| W10 | Xóa danh mục `DELETE .../{categoryId}` | `menu/MerchantMenuCategoryService.delete` (97) | lỗi | `w10DeleteCategory` | món sang nhóm không tên |
| W11 | Sửa thông tin quán `PUT /restaurants/me` | `restaurant/MerchantRestaurantService.update` (199) | lỗi | `w11UpdateRestaurant` | chi tiết mới |
| W12 | Bật, tạm ngưng `PUT /restaurants/me/operating-status` | `restaurant/MerchantRestaurantService.setOperatingStatus` (311) | cùng trạng thái, lỗi | `w12SetOperatingStatus` | trạng thái mới |
| W13 | Admin duyệt món | `admin/AdminDishService.decide` (148), qua `approve` (113) | lỗi | `w13ApproveDish` | món xuất hiện |
| W14 | Admin từ chối món | như trên, qua `reject` (126) | lỗi | `w14RejectDish` | đệm bị xóa |
| W15 | Admin gỡ món | như trên, qua `remove` (139) | lỗi | `w15RemoveDish` | món biến mất |
| W16 | Admin duyệt quán | `admin/AdminReviewService.approveRestaurant` (195) | lỗi | `w16ApproveRestaurant` | quán từ `404` thành thấy được |
| W17 | Admin từ chối quán | `admin/AdminReviewService.rejectRestaurant` (221) | lỗi | `w17RejectRestaurant` | vẫn `404`, số thế hệ tăng |

17 thao tác, 15 vị trí gọi (W13–W15 chung `decide`). Kèm `noInvalidationOnRejectedOrRolledBackWrite` (ví dụ `STALE_VERSION`, món bị khóa, lỗi ghi sự kiện) và `noInvalidationOnUnchangedWrite` (W02, W03, W04, W05, W12).

**Không gọi** (không đổi dữ liệu công khai): nộp hồ sơ lần đầu (`RestaurantSubmitWriter.write`, quán `PENDING`); gửi lại hồ sơ (`resubmit`, `REJECTED` → `PENDING`); nộp giấy tờ (`DocumentUploadWriter`); Admin duyệt, từ chối giấy (`approveDocument`, `rejectDocument`). Test `noInvalidationForNonPublicWrites` giữ điều này.

## 5. Truy vấn đọc công khai

Điều kiện hiển thị viết hằng: quán `r.approval_status = 'APPROVED'`; món `d.approval_status = 'APPROVED' AND d.deleted_at IS NULL`. `:min`, `:max` luôn được gắn **cả hai** khi có lọc giá (mặc định `0` và `Long.MAX_VALUE`); không lọc giá thì không có mệnh đề giá. `:key` = `fn_search_text(từ khóa)`; `:like`, `:prefix` = khóa đã thoát rồi bọc `%`.

### 5.1. Danh sách quán (`GET /restaurants`)

```sql
SELECT r.id, r.name, r.rating_avg, r.rating_count, r.delivery_fee, r.operating_status
FROM restaurants r
WHERE r.approval_status = 'APPROVED'
  -- cuisine
  AND EXISTS (SELECT 1 FROM restaurant_cuisines rc WHERE rc.restaurant_id = r.id AND rc.cuisine_type_id = :cuisineId)
  -- giá
  AND EXISTS (SELECT 1 FROM dishes d WHERE d.restaurant_id = r.id AND d.approval_status = 'APPROVED'
              AND d.deleted_at IS NULL AND d.price >= :min AND d.price <= :max)
  -- từ khóa
  AND r.search_text LIKE :like
ORDER BY
  CASE WHEN r.search_text = :key THEN 0 WHEN r.search_text LIKE :prefix THEN 1 ELSE 2 END,  -- chỉ khi có từ khóa
  CASE WHEN r.operating_status = 'OPEN' THEN 0 ELSE 1 END,
  r.rating_avg DESC, r.rating_count DESC, r.id
LIMIT :size OFFSET :offset
```

Cùng điều kiện cho câu đếm. Loại hình của các quán trong trang lấy bằng **một** câu lệnh theo danh sách mã (không N+1).

### 5.2. Tìm món (`GET /dishes`)

```sql
SELECT d.id, d.name, d.price, d.is_available, r.id, r.name, r.operating_status, r.delivery_fee
FROM dishes d JOIN restaurants r ON r.id = d.restaurant_id
WHERE r.approval_status = 'APPROVED' AND d.approval_status = 'APPROVED' AND d.deleted_at IS NULL
  AND d.search_text LIKE :like
  -- giá: AND d.price >= :min AND d.price <= :max
  -- cuisine: EXISTS như 5.1
ORDER BY CASE WHEN d.search_text = :key THEN 0 WHEN d.search_text LIKE :prefix THEN 1 ELSE 2 END,
         CASE WHEN r.operating_status = 'OPEN' THEN 0 ELSE 1 END, d.id
LIMIT :size OFFSET :offset
```

### 5.3. Chi tiết (`GET /restaurants/{id}`)

Một câu lệnh: `restaurants` (`id = :id`, `APPROVED`) **nối trái** `restaurant_cuisines`, `cuisine_types`, sắp theo `position`. Không có dòng → `404`.

### 5.4. Thực đơn (`GET /restaurants/{id}/menu`)

Hai câu lệnh: một câu kiểm quán `APPROVED` (không có → `404`; quán đã duyệt không quay lại trạng thái khác), rồi một câu lấy thực đơn:

```sql
SELECT c.id AS category_id, c.name AS category_name, d.id, d.name, d.description, d.price, d.is_available
FROM dishes d LEFT JOIN menu_categories c ON c.id = d.category_id
WHERE d.restaurant_id = :id AND d.approval_status = 'APPROVED' AND d.deleted_at IS NULL
ORDER BY (c.id IS NULL), c.display_order, c.id, d.display_order, d.id
```

Đi từ `dishes` nên danh mục không có món hiển thị **tự vắng** (FR-017), món không danh mục gom ở cuối (FR-017a). Danh mục và món lấy trong cùng một câu nên không thể lệch giữa hai phần khi có ghi đồng thời.

## 6. Đối tượng phản hồi

`PublicRestaurantItem`, `PublicRestaurantDetail`, `PublicMenu` (`MenuGroup`, `MenuDish`), `PublicDishItem` (`DishRestaurant`); hình dạng ở [contracts/public-api.md](contracts/public-api.md). Record riêng, **không** dùng lại `RestaurantView`, `DishView` (chứa trường không công khai). `CuisineView` được dùng lại.
