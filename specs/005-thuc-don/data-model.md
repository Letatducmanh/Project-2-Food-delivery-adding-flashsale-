# Data Model: Thực đơn và kiểm duyệt món

Nguồn chuẩn là SQL: `database/restaurant-service/V1__init_schema.sql`, `V2__seed_cuisine_types.sql` (đã đọc nguyên văn ngày 2026-11-25) và **`V3` mới** do 005 thêm (mục 3). Khi tài liệu và SQL lệch nhau thì theo SQL. Không sửa `V1`, `V2`. Không khóa ngoại sang database khác; `reviewed_by` là `Long` tham chiếu logic tới `identity_db.users.id`.

## 1. Bảng dùng và không dùng

| Bảng | Dùng ở 005 | Ghi chú |
|------|-----------|---------|
| `menu_categories` | Đọc và ghi | Danh mục món do quán tự đặt (FR-006 đến FR-010) |
| `dishes` | Đọc và ghi | Món ăn (mọi FR còn lại) |
| `restaurants` | Đọc; khóa dòng khi ghi danh mục | Kiểm quán đã duyệt (FR-001), lấy tên quán, chủ quán, địa chỉ cho Admin |
| `outbox_events` | Chỉ ghi | `DishApproved`, `DishRejected` (`PENDING`) |
| `dish_documents` | **Không** | Giấy tờ món hoãn (spec C3); bảng giữ trống |
| `cuisine_types`, `restaurant_cuisines`, `restaurant_documents`, `processed_events` | Không đụng | Của 004 hoặc chưa có consumer |
| `completed_orders`, `completed_order_items`, `reviews`, `review_items` | Không | Ngoài phạm vi (khóa ngoại `completed_order_items.dish_id → dishes.id` có sẵn, 005 không ghi) |

Cột `dishes` **không ánh xạ** ở 005 (Hibernate `validate` chỉ kiểm cột đã ánh xạ, `INSERT` bỏ qua chúng nên dùng giá trị mặc định): `display_order` (mặc định 0; không có thao tác sắp xếp món), `rating_avg`, `rating_count` (mặc định 0; của tính năng đánh giá), `search_text` (trigger `trg_dishes_search_text` tự điền khi `INSERT` và khi đổi `name`).

## 2. Đối chiếu yêu cầu của spec với cấu trúc thật

| Yêu cầu spec | Cấu trúc SQL | Kết quả đối chiếu |
|---|---|---|
| Tên danh mục ≤ 100, không trùng trong quán (FR-006) | `menu_categories.name VARCHAR(100)`, `uq_menu_categories_name UNIQUE (restaurant_id, name)` | `V1` chỉ chặn trùng **đúng từng ký tự**. Spec đòi không phân biệt hoa thường → **`V3` thêm chỉ mục `lower(name)`** (D19). `V1` giữ nguyên |
| Thứ tự danh mục (FR-008) | `menu_categories.display_order SMALLINT NOT NULL DEFAULT 0` | Khớp. Ghi chú: `SMALLINT` tối đa 32 767; spec chốt "không giới hạn số danh mục" nên lý thuyết có trần ở `display_order` (D31, plan mục "Điểm cần bạn xem") |
| Xóa danh mục chỉ làm món mất danh mục (FR-010) | `fk_dishes_category FOREIGN KEY (category_id, restaurant_id) REFERENCES menu_categories (id, restaurant_id) ON DELETE SET NULL (category_id)` | Khớp, và đồng thời bảo đảm "món chỉ thuộc danh mục của chính quán" (FR-011): khóa ghép buộc `restaurant_id` của món khớp danh mục |
| Tên món ≤ 150, mô tả ≤ 1000 (FR-012) | `dishes.name VARCHAR(150) NOT NULL`, `description VARCHAR(1000)` | Khớp |
| Giá nguyên đồng `> 0` (FR-012) | `price BIGINT NOT NULL`, `ck_dishes_price CHECK (price > 0)` | Khớp; **trần 10 000 000 chỉ ở mã** (đổi sau không cần migration), như phí giao ở 004 |
| Ảnh món (FR-012, FR-035) | `image_url VARCHAR(500)` (cho phép `NULL`) | Lưu **khóa tương đối** `<UUID>.<jpg\|png>`, không đường dẫn tuyệt đối. Cột cho phép `NULL` nhưng **mã luôn đặt** (ảnh bắt buộc khi tạo) |
| Trạng thái món (FR-041) | `approval_status VARCHAR(20) DEFAULT 'PENDING'`, `ck_dishes_approval IN ('PENDING','APPROVED','REJECTED','REMOVED')` | Khớp (map `@Enumerated(STRING)`) |
| Lý do bắt buộc khi từ chối hoặc gỡ (FR-029, FR-030, FR-041) | `review_note VARCHAR(500)`, `ck_dishes_reason: approval_status NOT IN ('REJECTED','REMOVED') OR review_note IS NOT NULL` | Khớp, tối đa 500 như spec. Gửi lại đặt `PENDING` và xóa `review_note` về `NULL`: CHECK cho phép |
| Người và thời điểm xử lý (FR-028 đến FR-030) | `reviewed_by BIGINT`, `reviewed_at TIMESTAMPTZ` | Khớp |
| Còn/hết món (FR-024) | `is_available BOOLEAN NOT NULL DEFAULT true` | Khớp; món mới còn món (FR-013) |
| Xóa mềm (FR-025) | `deleted_at TIMESTAMPTZ` | Khớp. Mọi truy vấn lọc `deleted_at IS NULL` |
| Khóa lạc quan (FR-021) | `dishes.version INTEGER NOT NULL DEFAULT 0` | Có cho `dishes`; `menu_categories` **không có** `version` (spec đã ghi nhận) |
| `updated_at` | `dishes.updated_at DEFAULT now()`, **không có trigger** | Mã tự đặt `updated_at = Instant.now()` mỗi lần sửa (`@PreUpdate`), như `Restaurant` |
| Thời điểm gửi của hàng chờ (FR-026) | Không có cột riêng; `idx_dishes_pending (updated_at)` | **`V3` thêm `submitted_at` và chỉ mục theo cột đó** (D21) |
| Phân biệt "món mới" và "món sửa lại" sau khi xóa thông tin người xử lý cũ (FR-018, FR-026) | Không có cột | **`V3` thêm `resubmitted`** (D20) |
| Sự kiện outbox (FR-033) | `outbox_events` của `V1`; không CHECK trên `event_type`; comment của `V1` đã liệt kê `DishApproved`, `DishRejected` | Khớp; `aggregate_type = 'Dish'` |
| Chỉ mục món công khai | `idx_dishes_public_menu (restaurant_id, category_id, display_order) WHERE APPROVED AND deleted_at IS NULL` | Giữ nguyên; dành cho 006. Truy vấn ảnh công khai theo khóa chính nên không cần chỉ mục |

Kết luận: không có mâu thuẫn giữa spec và `V1`; ba điều `V1` không có và spec cần được bù bằng `V3` (một chỉ mục duy nhất, hai cột kèm một chỉ mục).

## 3. Migration `V3`

Tệp `database/restaurant-service/V3__menu_categories_ci_and_dish_submission.sql` (Maven chép vào `db/migration` nhờ mẫu `V*.sql`). Nội dung tóm tắt (bản đầy đủ, kèm chú thích, nằm ở tệp `V3`):

```sql
-- 1) Tên danh mục không trùng trong một quán, không phân biệt chữ hoa chữ thường (FR-006).
--    Chữ có dấu và không dấu vẫn là hai tên khác nhau. Mã chuẩn hóa NFC trước khi ghi (D19).
CREATE UNIQUE INDEX uq_menu_categories_name_ci ON menu_categories (restaurant_id, lower(name));

-- 2) Thời điểm gửi duyệt gần nhất của món (FR-026). Chỉ mã tạo món và mã đưa món về chờ duyệt ghi cột này.
ALTER TABLE dishes ADD COLUMN submitted_at TIMESTAMPTZ NOT NULL DEFAULT now();
UPDATE dishes SET submitted_at = created_at;          -- hàng đã có (nếu có): lấy thời điểm tạo

-- 3) Món đã từng có quyết định của Admin rồi được gửi lại (FR-026, "món sửa lại"); không bao giờ về false.
ALTER TABLE dishes ADD COLUMN resubmitted BOOLEAN NOT NULL DEFAULT false;

-- 4) Hàng chờ theo thời điểm gửi: thay chỉ mục theo updated_at của V1 (không còn truy vấn nào dùng nó).
DROP INDEX idx_dishes_pending;
CREATE INDEX idx_dishes_pending_queue ON dishes (submitted_at, id)
    WHERE approval_status = 'PENDING' AND deleted_at IS NULL;

COMMENT ON COLUMN dishes.submitted_at IS '...';       -- ghi chú tiếng Việt như V1
COMMENT ON COLUMN dishes.resubmitted  IS '...';
COMMENT ON INDEX  uq_menu_categories_name_ci IS '...';
```

Ghi chú:

- Cột mới đều `NOT NULL` kèm `DEFAULT`, nên `INSERT` từ mã khác (nếu có) không vỡ. Mã 005 luôn đặt tường minh `submitted_at` (giá trị `Instant` cắt về micro giây).
- Nếu cơ sở dữ liệu dev đã có danh mục trùng tên chỉ khác hoa thường thì bước 1 báo lỗi vi phạm duy nhất; hiện chưa có tính năng nào ghi `menu_categories` nên bảng trống.
- Hibernate `validate` kiểm hai cột mới đã ánh xạ ở `Dish`.
- Không đụng `restaurants`, `dish_documents`, hay dữ liệu `V2`.

## 4. Thực thể và ánh xạ JPA

Quy ước theo `docs/tien-do-thiet-ke-csdl.md` mục 5 và mẫu của 004. Gói `vn.giaodoan.restaurant.menu` (mới) cho danh mục và món; `outbox` và `storage` dùng lại.

### MenuCategory (`menu_categories`) — gói `menu`

| Cột | Java | Ghi chú |
|-----|------|---------|
| `id` BIGINT identity | `Long` (`IDENTITY`) | |
| `restaurant_id` BIGINT | `Long restaurantId` | Cùng database, giữ `Long` như `RestaurantDocument` |
| `name` VARCHAR(100) | `String name` | Đã bỏ khoảng trắng hai đầu và chuẩn hóa NFC |
| `display_order` SMALLINT | `Short displayOrder` | `Integer` sẽ lỗi `validate` |
| `created_at`, `updated_at` | `Instant` | `updated_at` đặt trong `@PreUpdate` |

Không `@Version` (bảng không có cột). Xóa danh mục dùng truy vấn xóa hàng loạt `delete ... where id = :id and restaurantId = :rid` (để cơ sở dữ liệu tự chạy `ON DELETE SET NULL`, không để Hibernate nạp từng món).

### Dish (`dishes`) — gói `menu`

| Cột | Java | Ghi chú |
|-----|------|---------|
| `id` BIGINT identity | `Long` | |
| `restaurant_id` BIGINT | `Long restaurantId` | |
| `category_id` BIGINT (null) | `Long categoryId` | Khóa ngoại ghép ở cơ sở dữ liệu |
| `name`, `description` | `String` | |
| `image_url` | `String imageKey` | Khóa tương đối `<UUID>.<jpg\|png>` |
| `price` BIGINT | `long price` | |
| `approval_status` | `DishStatus` enum `PENDING, APPROVED, REJECTED, REMOVED` | `@Enumerated(STRING)`; **không** dùng lại `ApprovalStatus` của nhà hàng (thiếu `REMOVED`) |
| `review_note`, `reviewed_by`, `reviewed_at` | `String`, `Long`, `Instant` | |
| `is_available` | `boolean available` | |
| `deleted_at` | `Instant deletedAt` | |
| `submitted_at` (V3) | `Instant submittedAt` | |
| `resubmitted` (V3) | `boolean resubmitted` | |
| `created_at`, `updated_at` | `Instant` | |
| `version` INTEGER | `@Version Integer version` | Gửi ra client và nhận lại ở sửa, đổi giá, đổi danh mục |
| (không ánh xạ) | | `display_order`, `rating_avg`, `rating_count`, `search_text` |

Phương thức nghiệp vụ trên thực thể (kiểm quy tắc ở một nơi, `DishRules` thuần túy để test không cần cơ sở dữ liệu):

- `submitNew(now)`: `PENDING`, `submittedAt = now`, `resubmitted = false`, `available = true`.
- `resubmit(now)`: `PENDING`, `reviewNote/reviewedBy/reviewedAt = null`, `submittedAt = now`, `resubmitted = true`.
- `approve(adminId, now)`, `reject(adminId, reason, now)`, `remove(adminId, reason, now)`.
- `softDelete(now)`: đặt `deletedAt`.

### OutboxEvent (`outbox_events`) — gói `outbox` (đã có)

Thêm hàm tạo tĩnh nhận `aggregateType` (D26); `DishEventWriter` dựng payload `DishApprovedPayload`, `DishRejectedPayload` (hợp đồng ở `contracts/restaurant-events.md`).

## 5. Vòng đời món

```text
                      (tạo món, FR-013)            (Admin duyệt, FR-028)
      [không có]  ───────────────────►  PENDING ───────────────────────► APPROVED ──(Admin gỡ, FR-030)──► REMOVED (cuối)
                                          ▲  │                              │  │
                                          │  │ (Admin từ chối, FR-029)      │  │ sửa tên/mô tả/ảnh (FR-018)
                                          │  ▼                              │  │
        đổi giá (FR-023) hoặc sửa ───── REJECTED ◄───────────────────────────┘  │
        (FR-018) từ REJECTED              ▲                                       │
                                          └───────────────────────────────────────┘ (APPROVED → PENDING khi sửa)
```

Mọi trạng thái ngoại trừ đã xóa mềm đều có thể **xóa mềm** (FR-025). `REMOVED` không có đường ra nào ngoài xóa mềm.

### Thao tác của chủ quán theo trạng thái của món

| Thao tác | `PENDING` | `APPROVED` | `REJECTED` | `REMOVED` |
|----------|-----------|------------|------------|-----------|
| Sửa tên, mô tả, ảnh (FR-018) | `409 DISH_LOCKED` | → `PENDING` (`resubmitted = true`, lý do cũ xóa) | → `PENDING` (`resubmitted = true`, lý do cũ xóa) | `409 DISH_REMOVED` |
| Đổi giá (FR-023) | `409 DISH_LOCKED` | giá đổi ngay, vẫn `APPROVED`, không vào hàng chờ | → `PENDING` như sửa (gửi lại) | `409 DISH_REMOVED` |
| Đổi danh mục (FR-020) | `409 DISH_LOCKED` | đổi ngay, vẫn `APPROVED` | đổi ngay, vẫn `REJECTED` | `409 DISH_REMOVED` |
| Còn/hết món (FR-024) | `409 DISH_LOCKED` | đổi ngay, vẫn `APPROVED` | đổi ngay, vẫn `REJECTED` | `409 DISH_REMOVED` |
| Xóa món (FR-025) | được, rời hàng chờ | được | được | được |

Giá trị gửi lên **bằng** giá trị đang lưu (sửa nội dung không ảnh mới, đổi giá, đổi danh mục): `200` giữ nguyên, không đổi trạng thái, không tăng `version` (D32). Thứ tự kiểm khi gọi: quán tồn tại (404 `RESTAURANT_NOT_FOUND`) → quán `APPROVED` (409 `RESTAURANT_STATE_INVALID`) → món tồn tại, thuộc quán, chưa xóa (404 `DISH_NOT_FOUND`) → `version` (409 `STALE_VERSION`, nếu thao tác mang `version`) → trạng thái món (409 `DISH_LOCKED`, `DISH_REMOVED`) → không thay đổi (200). Dữ liệu sai (400) và ảnh sai (400, 413) kiểm trước mọi truy vấn. Riêng đổi danh mục, việc `categoryId` có thuộc quán hay không (400) được kiểm **sau** `version`, trạng thái và "không thay đổi", nên món `PENDING` gửi danh mục lạ nhận `409 DISH_LOCKED`.

### Thao tác của Admin theo trạng thái của món

| Thao tác | `PENDING` | `APPROVED` | `REJECTED` | `REMOVED` |
|----------|-----------|------------|------------|-----------|
| Duyệt (FR-028) | → `APPROVED`, ghi `DishApproved` | `409 ALREADY_PROCESSED` | `409 ALREADY_PROCESSED` | `409 ALREADY_PROCESSED` |
| Từ chối (FR-029) | → `REJECTED`, ghi `DishRejected` | `409 ALREADY_PROCESSED` | `409 ALREADY_PROCESSED` | `409 ALREADY_PROCESSED` |
| Gỡ (FR-030) | `409 DISH_STATE_INVALID` | → `REMOVED` (không sự kiện) | `409 DISH_STATE_INVALID` | `409 ALREADY_PROCESSED` |

Món đã xóa mềm: mọi thao tác của Admin trả `404 DISH_NOT_FOUND` (FR-031). Khi duyệt hoặc từ chối: `reviewed_by = adminId`, `reviewed_at = now`; duyệt đặt `review_note = NULL`; từ chối đặt `review_note = lý do đã bỏ khoảng trắng`; gỡ đặt `review_note` và giữ `resubmitted` nguyên (không còn ý nghĩa sau khi rời hàng chờ).

## 6. Khóa và đồng thời (D30)

- Ghi một món (mọi thao tác trong mục 5): giao dịch lấy khóa dòng `dishes` theo mã (`DishRepository.findByIdForUpdate`, `@Lock(PESSIMISTIC_WRITE)`), kiểm món thuộc quán của người gọi (chủ quán) rồi mới đọc trạng thái. Admin cũng khóa dòng món. Người đến sau, sau khi lấy được khóa, đọc trạng thái mới.
- `@Version` + `version` do client gửi (sửa, đổi giá, đổi danh mục): khác giá trị đang lưu → `409 STALE_VERSION`, kiểm sau khi khóa và **trước** kiểm trạng thái (như 004). Bật hoặc tắt còn/hết món làm tăng `version` khi giá trị thật sự đổi (đặt đúng giá trị đang có thì không).
- Ghi danh mục: khóa dòng `restaurants` của chủ quán (`findByOwnerIdForUpdate`) để `order` và `display_order = max + 1` nguyên tử; chỉ mục duy nhất `lower(name)` bắt tên trùng đồng thời.
- Thứ tự khóa cố định: nhà hàng (nếu cần) → danh mục → món; không thao tác nào cần hai món hoặc hai nhà hàng nên không có chờ vòng.
- Tạo món: kiểm quán và danh mục trước khi ghi tệp (đường nhanh); trong giao dịch kiểm lại quán `APPROVED`; khóa ngoại ghép là lưới chốt nếu danh mục vừa bị xóa.

## 7. Bất biến của `submitted_at` khi món chờ duyệt (D21; có test)

`submitted_at` chỉ được ghi ở ba nơi: `Dish.submitNew` (tạo món), `Dish.resubmit` (sửa nội dung hoặc đổi giá món bị từ chối; sửa nội dung món đã duyệt). Trong trạng thái `PENDING` mọi đường ghi khác bị chặn (`DISH_LOCKED`) và các tác động không qua mã (khóa ngoại `ON DELETE SET NULL`, tính năng sau cập nhật `rating_*`) không chạm cột này. Test `SubmittedAtStabilityTest` kiểm: (a) sau khi tạo, `submitted_at` bằng giá trị đã đặt; (b) xóa danh mục của món `PENDING`, rồi cập nhật trực tiếp `rating_avg`, `rating_count` bằng SQL, `submitted_at` không đổi và thứ tự hàng chờ không đổi; (c) các thao tác chủ quán bị khóa không làm đổi `submitted_at`; (d) sửa món đã duyệt rồi gửi lại làm `submitted_at` mới hơn và món xuống cuối hàng chờ.

## 8. Truy vấn chính

| Mục đích | Cách làm | Chỉ mục |
|----------|----------|---------|
| Danh sách món của chủ quán (FR-016) | `dishes WHERE restaurant_id = ? AND deleted_at IS NULL ORDER BY id` + phân trang | khóa ngoại `fk_dishes_restaurant` (không có chỉ mục riêng; quy mô vài trăm món mỗi quán đủ) |
| Hàng chờ món (FR-026) | `dishes d JOIN restaurants r ON r.id = d.restaurant_id WHERE d.approval_status = 'PENDING' AND d.deleted_at IS NULL ORDER BY d.submitted_at, d.id` + phân trang | `idx_dishes_pending_queue` (V3) |
| Món của một quán cho Admin (FR-027a) | `dishes WHERE restaurant_id = ? AND deleted_at IS NULL [AND approval_status = ?] ORDER BY id` | như trên |
| Chi tiết món cho Admin (FR-027) | `dishes d JOIN restaurants r ... WHERE d.id = ? AND d.deleted_at IS NULL` | khóa chính |
| Ảnh công khai (FR-037a) | `dishes WHERE id = ? AND approval_status = 'APPROVED' AND deleted_at IS NULL` | khóa chính |
| Danh sách danh mục (FR-009) | `menu_categories WHERE restaurant_id = ? ORDER BY display_order, id` | `uq_menu_categories_name` / khóa ngoại |
| Tên danh mục trùng (kiểm sớm) | `menu_categories WHERE restaurant_id = ? AND lower(name) = lower(?) [AND id <> ?]` | `uq_menu_categories_name_ci` (V3) |

Nối `dishes` với `restaurants` bằng `JOIN ... ON` trên hai khóa `Long` (cùng database, không `@ManyToOne`).

## 9. Dữ liệu trong kho tệp

Kho ảnh món: thư mục `app.dish-images.dir` (mặc định `./data/restaurant-images`; Docker `/data/restaurant-images`, volume `restaurant_images`), tách khỏi kho giấy tờ. Tên tệp cuối `<UUID>.<jpg|png>`, đuôi suy ra **chỉ** từ loại nội dung đã xác định bằng nội dung thật (`image/jpeg` → `jpg`, `image/png` → `png`); tệp đang ghi dở có đuôi `.part` rồi đổi tên nguyên tử. Tệp ảnh cũ bị xóa sau khi giao dịch sửa món commit; tệp của món xóa mềm giữ lại. Khi phục vụ, mã ghép thư mục gốc với khóa, chuẩn hóa đường dẫn và kiểm vẫn nằm trong thư mục gốc (`FileStore.resolve`).
