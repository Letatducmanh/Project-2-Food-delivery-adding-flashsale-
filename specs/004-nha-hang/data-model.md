# Data Model: Nhà hàng đối tác (hồ sơ và kiểm duyệt)

Nguồn chuẩn là SQL: `database/restaurant-service/V1__init_schema.sql` và `V2__seed_cuisine_types.sql` (đã đọc nguyên văn ngày 2026-11-22). **Không migration mới, không `V3`.** Khi tài liệu và SQL lệch nhau thì theo SQL. Không khóa ngoại sang database khác; `owner_id`, `reviewed_by` là `Long` tham chiếu logic tới `identity_db.users.id`.

## 1. Bảng dùng và không dùng

| Bảng | Dùng ở 004 | Ghi chú |
|------|-----------|---------|
| `cuisine_types` | Đọc | 12 dòng nạp ở `V2`; chỉ lấy `is_active = true`, sắp theo `display_order` (FR-001, FR-002) |
| `restaurants` | Đọc và ghi | Một dòng mỗi chủ (`uq_restaurants_owner`) |
| `restaurant_cuisines` | Đọc và ghi | 1–2 dòng mỗi quán, `position` 1 là chính |
| `restaurant_documents` | Đọc và ghi | Nhiều dòng theo thời gian mỗi loại giấy (xem mục 4) |
| `outbox_events` | Chỉ ghi | `RestaurantApproved`, `RestaurantRejected` (`PENDING`) |
| `processed_events` | Không | Chưa có consumer ở 004 |
| `menu_categories`, `dishes`, `dish_documents`, `completed_orders`, `completed_order_items`, `reviews`, `review_items` | Không | Ngoài phạm vi |

Các cột của `restaurants` **không ánh xạ** ở 004 (Hibernate `validate` chỉ kiểm cột đã ánh xạ, nên bỏ qua được): `description`, `logo_url`, `cover_image_url`, `open_time`, `close_time`, `rating_avg`, `rating_count`, `search_text`. Lý do: ngoài phạm vi theo clarify, hoặc do DB tự điền (`search_text` do trigger `trg_restaurants_search_text` điền khi `INSERT` và khi đổi `name`; hai cột rating có `DEFAULT 0`). Cột trống `description`, `logo_url`, `cover_image_url`, `open_time`, `close_time` đều cho phép NULL hoặc có mặc định nên `INSERT` không ánh xạ chúng vẫn hợp lệ.

## 2. Đối chiếu yêu cầu của spec với cấu trúc thật

| Yêu cầu spec | Cấu trúc SQL | Kết quả đối chiếu |
|---|---|---|
| Mỗi chủ đúng một nhà hàng (FR-006) | `uq_restaurants_owner UNIQUE (owner_id)` | Khớp. Mã kiểm "đã có nhà hàng" (409) trước khi ghi tệp để khỏi ghi tệp vô ích; ràng buộc duy nhất là lưới chốt khi hai yêu cầu nộp đồng thời: một cái vi phạm khóa duy nhất, bắt `DataIntegrityViolationException` (đúng ràng buộc `uq_restaurants_owner`) thành 409 `RESTAURANT_ALREADY_EXISTS` và xóa tệp đã ghi (D2) |
| Quán mới chờ duyệt, tạm ngưng (FR-005) | `approval_status DEFAULT 'PENDING'`, `operating_status DEFAULT 'PAUSED'` | Khớp (mã vẫn đặt tường minh) |
| Chỉ quán đã duyệt được nhận đơn (FR-024) | `ck_restaurants_open_only_approved: operating_status = 'PAUSED' OR approval_status = 'APPROVED'` | Khớp. Mã kiểm trước để trả lỗi nghiệp vụ; CHECK là lớp chặn cuối |
| Từ chối hồ sơ cần lý do (FR-034) | `ck_restaurants_reject: approval_status <> 'REJECTED' OR review_note IS NOT NULL`; `review_note VARCHAR(500)` | Khớp, tối đa 500 ký tự như spec. Gửi lại đặt `PENDING` và xóa `review_note`, `reviewed_by`, `reviewed_at` về NULL: CHECK cho phép |
| Từ chối giấy cần lý do (FR-030) | `ck_restaurant_documents_reject: status <> 'REJECTED' OR review_note IS NOT NULL`; `review_note VARCHAR(500)` | Khớp |
| Trạng thái giấy gồm "đã được thay" (FR-027, FR-031) | `ck_restaurant_documents_status IN ('PENDING','APPROVED','REJECTED','SUPERSEDED')` | Có `SUPERSEDED`. Comment của `V1` ghi `SUPERSEDED` chỉ khi Admin duyệt giấy mới; spec còn dùng nó khi giấy chờ hoặc giấy bị từ chối **bị chủ quán thay** (FR-017, FR-027). CHECK cho phép; chỉ khác ở nghĩa của comment, ghi vào `docs/tien-do-thiet-ke-csdl.md` khi xong 004 |
| Chỉ PDF, JPEG, PNG; tối đa 10 MiB (FR-009) | `ck_restaurant_documents_mime IN (…3 loại…)`; `ck_restaurant_documents_size BETWEEN 1 AND 10485760`; `file_size_bytes INTEGER` | Khớp: 10 MiB = 10 485 760 byte (spec ghi MiB), tệp rỗng bị chặn bởi `1` |
| Loại giấy bắt buộc (FR-003) | `ck_restaurant_documents_type IN ('BUSINESS_LICENSE','FOOD_SAFETY_CERTIFICATE','OTHER')` | Dùng hai loại đầu; `OTHER` không dùng |
| Tên tệp gốc để hiển thị, tên lưu do hệ thống sinh (FR-011) | `file_name VARCHAR(255)` (gốc), `file_url VARCHAR(500)` (comment: "đường dẫn file trong Docker volume") | `file_name` giữ tên gốc đã làm sạch (≤ 255). `file_url` lưu **khóa tương đối** `<UUID>.<pdf\|jpg\|png>`, **không** lưu đường dẫn tuyệt đối: thư mục gốc lấy từ cấu hình nên đổi volume không phải sửa dữ liệu |
| Loại hình 1–2, loại 1 là chính (FR-003, FR-007) | PK `(restaurant_id, cuisine_type_id)` (không trùng loại); `uq_restaurant_cuisines_position UNIQUE (restaurant_id, position)`; `ck … position IN (1,2)`; FK tới `cuisine_types` | Khớp. Chú ý khi **đổi** loại hình (FR-017, FR-022): Hibernate flush theo thứ tự INSERT → UPDATE → DELETE nên thay tập hợp sẽ vi phạm `uq_restaurant_cuisines_position`; cách làm: `DELETE` hàng loạt theo `restaurant_id` rồi `flush`, sau đó `INSERT` hai dòng mới (xem mục 5) |
| Thời điểm gửi hồ sơ = `created_at` (FR-028, câu 5 clarify) | `created_at TIMESTAMPTZ DEFAULT now()`; comment: "Thời điểm gửi hồ sơ"; `idx_restaurants_approval_created ON (approval_status, created_at)` | Khớp, không cần cột mới. Hàng chờ: `WHERE approval_status = 'PENDING' ORDER BY created_at, id` dùng đúng chỉ mục này. `created_at` đặt trong mã khi tạo (`Instant`) để không phụ thuộc giá trị mặc định |
| Danh sách quán đã duyệt có giấy mới chờ (FR-032) | `idx_restaurant_documents_pending ON (uploaded_at) WHERE status = 'PENDING'` | Chỉ mục một phần theo `uploaded_at` khớp truy vấn "giấy `PENDING` cũ nhất trước"; nối với `restaurants` lọc `approval_status = 'APPROVED'` |
| Khóa lạc quan (FR-042) | `restaurants.version INTEGER NOT NULL DEFAULT 0` | Có cho `restaurants`. **`restaurant_documents` không có cột `version`** → xử lý giấy tờ dùng khóa dòng của nhà hàng (mục 6, D9) |
| `updated_at` | `restaurants.updated_at DEFAULT now()`, **không có trigger** (trigger duy nhất là `search_text`) | Mã tự đặt `updated_at = Instant.now()` mỗi lần sửa (`@PreUpdate`) |
| Sự kiện chỉ ghi outbox cùng giao dịch (FR-037..039) | `outbox_events` (`id UUID`, `aggregate_type`, `aggregate_id VARCHAR(50)`, `event_type VARCHAR(50)`, `topic VARCHAR(50)`, `payload JSONB`, `status` CHECK `PENDING/SENT/FAILED`, `retry_count`, `last_error`, `created_at`, `sent_at`); `idx_outbox_events_pending` | Khớp. Không CHECK trên `event_type` nên `RestaurantRejected` ghi được |
| Địa chỉ ba ô chữ tự do (câu 4 clarify) | `street VARCHAR(255)`, `ward VARCHAR(100)`, `province VARCHAR(100)`, đều `NOT NULL` | Khớp với giới hạn FR-007 |
| Số điện thoại 10 chữ số (FR-007) | `phone VARCHAR(15) NOT NULL` | Đủ chỗ cho 10 chữ số đã chuẩn hóa |
| Tên quán ≤ 150 | `name VARCHAR(150) NOT NULL` | Khớp |
| Phí giao ≥ 0, ≤ 1 000 000 (FR-023) | `delivery_fee BIGINT NOT NULL DEFAULT 0`, `ck_restaurants_fee CHECK (delivery_fee >= 0)` | CHECK chỉ chặn số âm; **trần 1 000 000 chỉ ở mã** (đổi sau không cần migration) |
| "Hai bất biến về giấy" (một giấy `PENDING`, một giấy `APPROVED` mỗi loại) | Không có ràng buộc DB tương ứng | **Không mâu thuẫn**, chỉ là điều DB không tự bảo đảm; bảo đảm bằng khóa dòng nhà hàng (mục 6), không `V3` |

Kết luận đối chiếu: **không có mâu thuẫn giữa spec và `V1`/`V2`**; không cần `V3`. Chỉ ghi nhận hai điểm nghĩa (SUPERSEDED rộng hơn comment; `updated_at` không trigger).

## 3. Thực thể và ánh xạ JPA

Quy ước theo `docs/tien-do-thiet-ke-csdl.md` mục 5: khóa không tự sinh khi nguồn là UUID; `Long` cho khóa tham chiếu sang database khác; không `@ManyToOne`/`@OneToMany` sang service khác; `@Version` cho cột `version`; trạng thái `@Enumerated(EnumType.STRING)`; thời gian `Instant`. Gói `vn.giaodoan.restaurant`.

### CuisineType (`cuisine_types`) — gói `cuisine`

| Cột | Java | Ghi chú |
|-----|------|---------|
| `id` SMALLINT identity | `Short` (`IDENTITY`) | `Integer` sẽ lỗi `validate` |
| `name`, `slug`, `icon` | `String` | |
| `display_order` SMALLINT | `Short` | |
| `is_active` BOOLEAN | `boolean active` | |

Chỉ đọc (repo `findByActiveTrueOrderByDisplayOrderAsc`, `findAllByIdInAndActiveTrue`).

### Restaurant (`restaurants`) — gói `restaurant`

| Cột | Java | Ghi chú |
|-----|------|---------|
| `id` BIGINT identity | `Long` (`IDENTITY`) | |
| `owner_id` BIGINT | `Long ownerId` | Tham chiếu logic sang identity_db, không `@ManyToOne` |
| `name`, `phone`, `street`, `ward`, `province` | `String` | `name` đã bỏ khoảng trắng hai đầu; `phone` dạng 10 chữ số |
| `delivery_fee` BIGINT | `long deliveryFee` | |
| `approval_status` | `ApprovalStatus` enum `PENDING, APPROVED, REJECTED` | `@Enumerated(STRING)` |
| `review_note` VARCHAR(500) | `String` | Lý do từ chối hồ sơ |
| `reviewed_by` BIGINT | `Long` | Admin |
| `reviewed_at` | `Instant` | |
| `operating_status` | `OperatingStatus` enum `OPEN, PAUSED` | |
| `created_at`, `updated_at` | `Instant` | `updated_at` đặt trong `@PreUpdate` |
| `version` INTEGER | `@Version Integer version` | Gửi ra client và nhận lại ở sửa và gửi lại |
| (không ánh xạ) | | `description`, `logo_url`, `cover_image_url`, `open_time`, `close_time`, `rating_*`, `search_text` |

### RestaurantCuisine (`restaurant_cuisines`)

Khóa ghép `(restaurant_id, cuisine_type_id)` → `@IdClass`/`@EmbeddedId`; cột `position` `Short` (1 hoặc 2). Không `@ManyToOne` tới `Restaurant`: dùng hai `Long`/`Short` khóa và truy vấn theo `restaurantId` (đơn giản hóa việc xóa hàng loạt rồi thêm mới).

### RestaurantDocument (`restaurant_documents`) — gói `document`

| Cột | Java | Ghi chú |
|-----|------|---------|
| `id` BIGINT identity | `Long` | |
| `restaurant_id` BIGINT | `Long restaurantId` | Cùng database nên có FK trong DB, nhưng giữ `Long` để đơn giản |
| `doc_type` | `DocumentType` enum `BUSINESS_LICENSE, FOOD_SAFETY_CERTIFICATE` (+ `OTHER` có trong CHECK nhưng không dùng) | enum khai đủ ba để đọc không lỗi |
| `file_name` VARCHAR(255) | `String originalName` | Đã làm sạch |
| `file_url` VARCHAR(500) | `String storageKey` | `<UUID>.<đuôi>`, không đường dẫn tuyệt đối |
| `content_type` VARCHAR(50) | `String` | `application/pdf`, `image/jpeg`, `image/png` |
| `file_size_bytes` INTEGER | `Integer` | |
| `expiry_date` DATE | (không ánh xạ) | Không nhập ở 004 |
| `status` | `DocumentStatus` enum `PENDING, APPROVED, REJECTED, SUPERSEDED` | |
| `review_note` VARCHAR(500), `reviewed_by` BIGINT, `reviewed_at` | `String`, `Long`, `Instant` | |
| `uploaded_at` | `Instant` | |

Không có cột `version`: không dùng `@Version`.

### OutboxEvent (`outbox_events`) — gói `outbox`

Cùng cách với `vn.giaodoan.identity.outbox.OutboxEvent`: `UUID id` do ứng dụng sinh, `implements Persistable<UUID>` (`isNew`), `@JdbcTypeCode(SqlTypes.JSON)` cho `payload`, `short retryCount`, `OutboxStatus` enum `PENDING, SENT, FAILED`. Một hàm tạo tĩnh `pending(UUID id, String aggregateId, String eventType, String payloadJson, Instant now)` (T023); `RestaurantEventWriter` (T056) dựng payload riêng cho `RestaurantApproved` và `RestaurantRejected`. Nội dung payload: `contracts/restaurant-events.md`.

## 4. Giấy tờ: giấy hiện hành và bất biến

Một nhà hàng có nhiều dòng `restaurant_documents` theo thời gian. Với mỗi loại giấy (`BUSINESS_LICENSE`, `FOOD_SAFETY_CERTIFICATE`):

- **Giấy hiện hành** của loại đó (FR-014a của spec) = dòng `APPROVED` nếu có; nếu không thì dòng duy nhất còn lại ở `PENDING` hoặc `REJECTED`; nếu không có dòng nào như vậy thì loại đó đang thiếu giấy.
- **Bất biến** (FR-014b của spec; do mã giữ dưới khóa dòng, D9): mỗi loại có tối đa **một dòng `APPROVED`** và tối đa **một dòng thuộc `PENDING` hoặc `REJECTED`**; mọi dòng còn lại là `SUPERSEDED`.
- Hiển thị cho chủ quán và Admin: mọi dòng **trừ `SUPERSEDED`**.

### Chuyển trạng thái giấy

| Sự kiện | Điều kiện | Kết quả |
|---------|-----------|---------|
| Nộp hồ sơ lần đầu | Chưa có quán | Hai dòng `PENDING` (mỗi loại một) |
| Chủ quán tải giấy cho loại X | Quán `REJECTED` và giấy hiện hành của X là `PENDING` hoặc `REJECTED` (FR-017) | Dòng `PENDING`/`REJECTED` cũ → `SUPERSEDED`; dòng mới `PENDING` |
| Chủ quán tải giấy cho loại X | Quán `REJECTED` và giấy hiện hành của X là `APPROVED` | Từ chối 409 `DOCUMENT_LOCKED` |
| Chủ quán tải giấy cho loại X | Quán `APPROVED` (FR-026, FR-027) | Mọi dòng `PENDING`/`REJECTED` cũ của X → `SUPERSEDED`; dòng mới `PENDING`; dòng `APPROVED` giữ nguyên |
| Chủ quán tải giấy | Quán `PENDING` (FR-025) | Từ chối 409 `RESTAURANT_LOCKED` |
| Admin duyệt giấy | Dòng `PENDING`, quán `PENDING` hoặc `APPROVED` (FR-030) | `APPROVED`; nếu có dòng `APPROVED` khác cùng loại → `SUPERSEDED` (FR-031) |
| Admin từ chối giấy | Dòng `PENDING`, quán `PENDING` hoặc `APPROVED` | `REJECTED` kèm `review_note` |
| Admin xử lý giấy | Dòng không `PENDING` | Từ chối 409 `ALREADY_PROCESSED` |
| Admin xử lý giấy | Quán `REJECTED` | Từ chối 409 `RESTAURANT_STATE_INVALID` (giấy `PENDING` của quán này xử lý sau khi gửi lại) |

### Điều kiện theo giấy ở thao tác hồ sơ

- **Gửi lại** (FR-018, FR-019): quán phải `REJECTED`; từ chối 409 `DOCUMENTS_REJECTED` nếu giấy hiện hành của một loại là `REJECTED` (kèm danh sách loại cần tải lại trong `errors`); giấy hiện hành `PENDING` hoặc `APPROVED` thì cho qua.
- **Duyệt hồ sơ** (FR-033): quán phải `PENDING`; giấy hiện hành của **cả hai** loại phải là `APPROVED`, nếu không 409 `DOCUMENTS_NOT_APPROVED` (kèm loại chưa đạt).
- **Từ chối hồ sơ** (FR-034): quán phải `PENDING`; không xét giấy.

## 5. Vòng đời nhà hàng

```text
                (nộp hồ sơ)             (Admin duyệt, FR-033)
  [không có]  ───────────────►  PENDING ───────────────────► APPROVED
                                  │  ▲                         │ ▲
                (Admin từ chối)   │  │ (gửi lại, FR-018)       │ │ operating_status: PAUSED ⇄ OPEN
                                  ▼  │                         │ │ (chỉ khi APPROVED, FR-024)
                                REJECTED ◄─────────────────────┘ (không có đường APPROVED → REJECTED ở 004)
```

- `PENDING` và `REJECTED` luôn `operating_status = PAUSED` (CHECK `ck_restaurants_open_only_approved`). Duyệt giữ `PAUSED` (chủ quán tự bật, FR-024).
- Thao tác theo trạng thái:

| Thao tác | `PENDING` | `REJECTED` | `APPROVED` |
|----------|-----------|------------|------------|
| Sửa thông tin, loại hình (PUT) | khóa (FR-025) | được (FR-017) | được, hiệu lực ngay, không sự kiện (FR-022) |
| Tải giấy | khóa | giấy hiện hành không `APPROVED` | được (FR-026) |
| Gửi lại | không | được | không |
| Bật `OPEN` | không | không | được |
| Tạm ngưng `PAUSED` | được (không đổi) | được (không đổi) | được |
| Admin duyệt hồ sơ | được | không (`ALREADY_PROCESSED`) | không (`ALREADY_PROCESSED`) |
| Admin từ chối hồ sơ | được | không | không |

- Khi duyệt: `approval_status = APPROVED`, `reviewed_by = adminId`, `reviewed_at = now`, `review_note = NULL`. Khi từ chối: `REJECTED`, `review_note = lý do`, `reviewed_by`, `reviewed_at`. Gửi lại: `PENDING`, ba cột trên về `NULL`. Mỗi thao tác làm đổi dữ liệu tăng `version` (Hibernate), đặt `updated_at`. Bật hoặc tạm ngưng nhận đơn làm tăng `version` khi trạng thái thật sự đổi (đặt đúng trạng thái đang có thì `version` không đổi).

### Đổi loại hình (vi phạm `uq_restaurant_cuisines_position` nếu làm ngây thơ)

Thứ tự trong cùng giao dịch: kiểm mã loại hình (tồn tại, `is_active`, không trùng, 1–2 mã) → `DELETE FROM restaurant_cuisines WHERE restaurant_id = ?` (truy vấn xóa hàng loạt) → `flush` → `INSERT` các dòng mới theo thứ tự (mã đầu `position = 1`). Không dùng `orphanRemoval` hay thay phần tử trong tập hợp.

## 6. Khóa và đồng thời (D9)

- Mọi thao tác ghi liên quan một nhà hàng (nộp giấy, gửi lại, sửa, duyệt/từ chối hồ sơ, duyệt/từ chối giấy, đặt trạng thái nhận đơn) mở một giao dịch và **lấy khóa dòng** của `restaurants` (`@Lock(PESSIMISTIC_WRITE)` trên truy vấn theo `id`) trước khi đọc trạng thái giấy. Thứ tự khóa cố định: nhà hàng trước, giấy tờ sau (không có thao tác nào cần hai nhà hàng nên không có chờ vòng).
- `@Version` (cột `version`) + số `version` do client gửi (sửa, gửi lại): nếu khác giá trị đang lưu thì 409 `STALE_VERSION` ngay, trước cả khi kiểm trạng thái. Đây là cách phát hiện "hai tab mở cùng phiên bản cũ" mà khóa dòng đơn thuần không phát hiện (khóa chỉ tuần tự hóa các giao dịch chồng nhau).
- Admin duyệt hoặc từ chối hồ sơ hoặc giấy: người đến sau, sau khi lấy được khóa, đọc trạng thái mới (không còn `PENDING`) và nhận 409 `ALREADY_PROCESSED`; không ghi, không sự kiện (SC-005).
- Nộp hồ sơ lần đầu chưa có dòng để khóa: kiểm "đã có nhà hàng" trước khi ghi tệp là đường nhanh, còn `uq_restaurants_owner` là lưới chốt khi đồng thời; bên thua nhận vi phạm khóa duy nhất → 409 `RESTAURANT_ALREADY_EXISTS`.

## 7. Truy vấn chính

| Mục đích | Cách làm | Chỉ mục |
|----------|----------|---------|
| Hàng chờ hồ sơ (FR-028) | `restaurants WHERE approval_status = 'PENDING' ORDER BY created_at, id` + phân trang (mặc định 20, tối đa 100) | `idx_restaurants_approval_created` |
| Quán đã duyệt có giấy mới chờ (FR-032) | `restaurants r JOIN restaurant_documents d ON d.restaurant_id = r.id WHERE r.approval_status = 'APPROVED' AND d.status = 'PENDING'`, nhóm theo quán, sắp theo `min(d.uploaded_at)` | `idx_restaurant_documents_pending` |
| Hồ sơ của tôi (FR-015) | `restaurants WHERE owner_id = ?` | `uq_restaurants_owner` |
| Giấy hiển thị của một quán | `restaurant_documents WHERE restaurant_id = ? AND status <> 'SUPERSEDED' ORDER BY doc_type, uploaded_at DESC` | `idx_restaurant_documents_restaurant` |
| Danh sách loại hình (FR-001) | `cuisine_types WHERE is_active ORDER BY display_order` | (12 dòng) |

## 8. Dữ liệu trong kho tệp

Thư mục gốc `app.documents.dir`. Tên tệp cuối `<UUID>.<pdf|jpg|png>`; đuôi suy ra **chỉ** từ loại nội dung đã xác định bằng nội dung thật (`application/pdf` → `pdf`, `image/jpeg` → `jpg`, `image/png` → `png`), không bao giờ từ tên hay đuôi tệp người dùng đặt (FR-011), nằm phẳng trong thư mục gốc. Tệp đang ghi dở có đuôi `.part` cùng thư mục rồi đổi tên nguyên tử (D2). Tên gốc chỉ nằm trong cột `file_name`. Khi tải về, mã ghép `thư mục gốc` với `file_url`, chuẩn hóa đường dẫn và kiểm kết quả vẫn nằm trong thư mục gốc (phòng thủ nhiều lớp; `file_url` vốn do hệ thống sinh).
