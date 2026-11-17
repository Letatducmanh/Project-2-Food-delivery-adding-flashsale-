# Tiến độ và bàn giao: Thiết kế cơ sở dữ liệu – Đồ án 2

> **Cập nhật 2026-11-18:** tính năng `002-tai-khoan` (identity-service) đã làm xong; kết quả, quyết định mới và hạn chế đã biết ở **mục 11**.
> **Cập nhật 2026-11-07:** tính năng `001-nen-tang-he-thong` đã làm xong (Maven nhiều module, `discovery-server`, `api-gateway`, Docker Compose); quyết định và hạn chế đã biết ở **mục 10**.
> **Cập nhật:** 2026-10-28 (tối: đã kiểm tra lại toàn bộ file CSDL sinh viên gửi, sửa theo hướng B + 3C, chạy lại đầy đủ `chay-thu.sh` đạt 39 dòng `OK:` trên máy sinh viên, đồng bộ `thiet-ke-csdl.md`, `use-case-tong-hop.md`, `csdl-erd.drawio`, `use-case-phan-ra.drawio`, `ke-hoach-do-an-2.md`, thêm `ma-sql-tao-database.md`).
> **Claude / Claude Code:** đọc file này **sau** `ke-hoach-do-an-2.md` (phạm vi, use case, quy ước chung, nhật ký quyết định) và **trước** khi viết code liên quan đến database, entity JPA, Flyway, Kafka consumer/producer hoặc Docker Compose.
> - Kế hoạch `ke-hoach-do-an-2.md` đã đồng bộ ngày 2026-10-28; nếu vẫn thấy lệch giữa hai file thì theo file này.
> - Điểm còn mở nằm ở `docs/quyet-dinh-con-treo.md` (hiện không còn điểm nào): **không tự chọn thay sinh viên**, gặp thì dừng và hỏi.
> - Cấu trúc bảng chính xác: **file SQL trong `database/`** (bản sao nguyên văn ở `docs/ma-sql-tao-database.md`). Giải thích, quan hệ, từ điển dữ liệu: `docs/thiet-ke-csdl.md`. Use case: `docs/use-case-tong-hop.md`.
> - **Thứ tự ưu tiên khi lệch nhau:** file SQL > file này > `thiet-ke-csdl.md` > `ke-hoach-do-an-2.md`.
> - Không tự sửa thiết kế đã chốt; nếu yêu cầu mới mâu thuẫn với file này, hỏi lại sinh viên trước.

## 0. Tóm tắt nhanh

| Hạng mục | Giá trị |
| --- | --- |
| Giai đoạn | Thiết kế CSDL và use case **xong**; chuẩn bị bước vào code tuần 3 (còn API spec, sequence diagram, Kafka topic chi tiết, wireframe: làm sát tuần cần dùng) |
| Hệ quản trị | PostgreSQL **16** (bắt buộc ≥ 15 vì dùng `ON DELETE SET NULL (category_id)`) |
| Mô hình | Database per Service: 1 container PostgreSQL, 6 database, 6 tài khoản riêng |
| Quy mô | 42 bảng (32 nghiệp vụ + 10 kỹ thuật), 422 cột, 28 khóa ngoại (6/14/3/2/3/0 theo identity/restaurant/order/payment/flashsale/notification), 0 khóa ngoại giữa hai database |
| Tạo bảng | Flyway (`V1__init_schema.sql`, `V2__seed_*.sql`), Hibernate `ddl-auto=validate` |
| Kiểm thử | `database/test/kiem-thu-rang-buoc.sql`: **39 dòng `OK:`** (29 ban đầu + 10 mới cho hạn mức, số lượng, gỡ món), **0 dòng `SAI:`**. Đã chạy đầy đủ `chay-thu.sh` (6 database) trên PostgreSQL 16 ngày 2026-10-28, cả trên máy sinh viên: đạt, không lỗi. (Con số "30/37/40" ghi trước đó trong chat sai vì đếm nhầm một dòng chú thích; 39 là số đúng) |
| Phiên bản Spring | **Spring Boot 4.x + Spring Cloud 2025.1.x** (đã chốt 2026-10-28, thay cho "3.x" trong kế hoạch cũ) |
| Công cụ điều khiển AI | **Spec Kit** cho Claude Code (đã chốt 2026-10-28; sinh viên báo đã tải về, chưa rõ đã `specify init`) |
| Môi trường dev | Container Docker `pg-csdl`, cổng máy `127.0.0.1:15432`, user `postgres` / mật khẩu `postgres`, đã tạo lại bằng schema mới ngày 2026-10-28 (mục 6) |

## 1. Tiến độ

### 1.1 Đã hoàn thành

| Hạng mục | Sản phẩm | Ghi chú |
| --- | --- | --- |
| Thiết kế ERD | `csdl-erd.drawio` (12 trang) | **Đã cập nhật hướng B + 3C ngày 2026-10-28** ở Hình 7 (ERD flashsale_db), Hình 10 (Redis) và Hình 12d/12e (máy trạng thái lượt giữ, suất bán) |
| Thiết kế CSDL | `database/<service>/V1__init_schema.sql` cho 6 service | Bảng, ràng buộc CHECK/UNIQUE/EXCLUDE, chỉ mục, COMMENT tiếng Việt |
| Hướng B + 3C (flashsale) | `flashsale-service/V1__init_schema.sql`, `kiem-thu-rang-buoc.sql` | Thêm `flash_sale_items.max_per_customer`, `flash_sale_reservations.quantity`, đối soát theo tổng `quantity`, trạng thái `REMOVED` cho `flash_sale_items` (ràng buộc `ck_flash_sale_items_reason`), thêm 10 phép thử. `order-service/V1`: chỉ sửa COMMENT của `order_items.quantity` ("Flash Sale luôn 1" → bằng `quantity` của lượt giữ). Sinh viên đã chép vào `database/` và chạy đạt 39 `OK:` |
| Quan hệ giữa các bảng | 28 khóa ngoại trong từng database + bảng tham chiếu logic giữa các database | Mục 4 của `thiet-ke-csdl.md` |
| Dữ liệu nạp sẵn | `V2__seed_roles_admin.sql` (3 vai trò + Admin), `V2__seed_cuisine_types.sql` (12 loại hình quán) | |
| Script khởi tạo | `database/postgres-init/00-create-databases.sql` | 6 role, 6 database, chặn kết nối chéo, extension `unaccent`, `pg_trgm` |
| Từ điển dữ liệu | `docs/thiet-ke-csdl.md` mục 9 | **Sinh tự động từ catalog PostgreSQL** sau khi chạy script (không gõ tay), đã đồng bộ hướng B + 3C |
| Mã SQL dạng văn bản | `docs/ma-sql-tao-database.md` | Bản sao nguyên văn các file SQL mới nhất (trừ file kiểm thử) |
| Use case (văn bản) | `docs/use-case-tong-hop.md` | Đã thêm UC35.3 «extend» UC35 (gỡ món khỏi phiên), đổi UC27.2 (hạn mức mỗi khách) |
| Use case (hình phân rã) | `use-case-phan-ra.drawio` (6 trang) | **Đã sửa 2026-10-28:** trang 5 (Quản trị) thêm "Gỡ món khỏi phiên Flash Sale" «extend» UC35; trang 3 (Nhà hàng) UC27.2 đổi thành "Khai báo giá sale, số suất, hạn mức mỗi khách". Chưa xuất lại `use-case-hinh-ve.pdf` |
| Kế hoạch tổng | `ke-hoach-do-an-2.md` | **Đã đồng bộ 2026-10-28:** nhật ký quyết định đến 2026-10-28, Spring Boot 4 + Spec Kit, hướng B + 3C, X/Y/H, bảng tiến độ và trạng thái các tuần |
| Quyết định | `docs/quyet-dinh-con-treo.md` | Tất cả đã chốt (mục 2.1) |
| Hướng dẫn Spec Kit | `docs/huong-dan-spec-kit-claude-code.md`, `CLAUDE.md`, bản nháp constitution | Sinh viên đặt vào repo |

### 1.2 Đang dở / còn lại

- **PDF/PNG chưa xuất lại:** `csdl-hinh-ve.pdf`, `png/` (ERD) và `use-case-hinh-ve.pdf` (use case). Sinh viên mở draw.io với các file `.drawio` đã sửa rồi xuất lại.
- Kết nối công cụ giao diện (pgAdmin / DBeaver) tới container: đã có cách sửa lỗi cổng và múi giờ (mục 7). Chưa rõ sinh viên đã kết nối được chưa.
- Repo mã nguồn đã có, Spec Kit đã cài, tính năng 001 (mục 10) và 002 (mục 11) đã xong. Còn lại: `003-giao-dien-xac-thuc`.

### 1.3 Thời gian biểu

Trạng thái các tuần ghi trong mục 7 của `ke-hoach-do-an-2.md` (T1 gần xong, T2 đang làm, T3 sắp bắt đầu). `config-server` là mục Should nhưng nằm trong T3; làm cuối tuần hoặc dời sau.

## 2. Quyết định

### 2.1 Đã chốt (đã chép sang "Nhật ký quyết định" của kế hoạch)

| Ngày ghi nhận | Quyết định | Lý do |
| --- | --- | --- |
| 2026-10-20 | Một container PostgreSQL 16 chứa 6 database (`identity_db`, `restaurant_db`, `order_db`, `payment_db`, `flashsale_db`, `notification_db`), mỗi database thuộc một role riêng (`<service>_svc`), `REVOKE CONNECT … FROM PUBLIC`. | Đúng Database per Service nhưng tiết kiệm RAM. |
| 2026-10-20 | Không có khóa ngoại vật lý giữa hai database. Cột trỏ sang service khác là **tham chiếu logic (LR)**, giữ nhất quán bằng header `X-User-Id`, snapshot qua Feign lúc ghi, hoặc bản sao cập nhật qua sự kiện Kafka. | Ranh giới service; mỗi service triển khai và thay đổi độc lập. |
| 2026-10-20 | Bảng do Flyway tạo; Hibernate chỉ `validate`. | Lịch sử thay đổi schema rõ ràng, tránh Hibernate tự sửa bảng. |
| 2026-10-20 | Tiền lưu `BIGINT` (đồng), thời gian `TIMESTAMPTZ` (UTC), trạng thái `VARCHAR + CHECK`, khóa chính `BIGINT IDENTITY`, mã sự kiện `UUID`. | VND không có phần lẻ; map Enum dạng STRING; thêm trạng thái chỉ cần migration sửa CHECK. |
| 2026-10-20 | **Không** thêm `flashsale_reviews` bằng MongoDB. | Đánh giá đã nằm trong `restaurant_db` (`reviews`, `review_items`); kế hoạch đã loại MongoDB; thêm một loại CSDL tốn RAM và công. |
| 2026-10-20 | **Không** thêm `analytics_db` lúc này. Dashboard (UC28, UC38) dùng truy vấn trên database của từng service + API Composition; đưa analytics_db vào hướng phát triển. | Dữ liệu đồ án nhỏ; đã có chỉ mục covering cho doanh thu (`idx_orders_revenue`). |
| 2026-10-20 | Môi trường dev xem dữ liệu: Docker container `pg-csdl` ở cổng `15432` (không dùng 5432 vì nhiều khả năng máy sinh viên đã cài PostgreSQL riêng chiếm cổng này). | Tránh nhầm server khi kết nối. |
| 2026-10-28 | **Flash Sale hướng B:** mỗi khách có tối đa **một lượt giữ cho mỗi món**; lượt giữ gồm `quantity` suất (1–99), không vượt `max_per_customer` của món (quán đặt khi đăng ký món, mặc định 1, 1–99 và ≤ `total_quantity`). Thay cho quy tắc "mỗi khách tối đa 1 suất". Việc so `quantity` với `max_per_customer` do Lua script và service kiểm tra (CHECK không so được giữa hai bảng). Cột `db_active_count` của bảng đối soát giữ tên nhưng nay là **tổng `quantity`** của các lượt giữ chưa hoàn kho. | Cho khách mua nhiều suất một món nhưng vẫn chặn vét hàng; ít thay đổi nhất so với thiết kế cũ. Đặt `max_per_customer = 1` cho hành vi y hệt thiết kế cũ. |
| 2026-10-28 | Đơn Flash Sale vẫn **chỉ chứa một món** (một lượt giữ = một đơn), không gộp hóa đơn với món khác. Đơn Flash Sale nhiều món cùng quán đưa vào hướng phát triển. | Giữ Saga gọn; thời gian không còn nhiều. |
| 2026-10-28 | **Spring Boot 4.x + Spring Cloud 2025.1.x** thay cho "Spring Boot 3.x". | Mọi nhánh 3.x đã hết hỗ trợ mã nguồn mở từ 30/6/2026. |
| 2026-10-28 | Dùng **Spec Kit** (specify → plan → tasks → implement → converge) để kiểm soát Claude Code. Đánh giá lại sau tuần 3 (tiêu chí ở mục 9 của hướng dẫn). | Dễ kiểm soát AI; spec, plan, tasks nằm trong repo để duyệt. |
| 2026-10-28 | **Giá trị thời hạn: X = 10 phút** (thanh toán VNPay đơn thường, `orders.payment_deadline`), **Y = 7 phút** (quán xác nhận, `orders.confirm_deadline`), **H = 5 phút** (giữ chỗ Flash Sale, `flash_sale_reservations.expires_at`). Nằm trong cấu hình, đổi được; khi demo có thể đặt 1–2 phút. Dữ liệu mẫu trong `kiem-thu-rang-buoc.sql` vẫn dùng 15, 10, 10 phút, chỉ là dữ liệu thử. | Sinh viên đề xuất, hợp khoảng Claude gợi ý (X 10–15, Y 5–10, H 5–10). |
| 2026-10-28 | Sinh viên đồng tình các đề xuất trong `docs/quyet-dinh-con-treo.md` → **chốt theo đề xuất**: **QĐ2** các phiên Flash Sale không chồng khung giờ; **QĐ3** món bị gỡ (`REMOVED`) là trạng thái cuối; **QĐ4** mỗi Merchant một nhà hàng; **QĐ5** phí giao cố định do quán đặt; **QĐ6** khóa tài khoản thu hồi token ngay (`auth:user-revoked:{userId}`; access token 15 phút, refresh token 7 ngày); **QĐ7** thời hạn X, Y, H nằm trong cấu hình (`application.yml`, sau đó Config Server), giá trị ở dòng ngay trên; **QĐ8** đăng ký đối tác do frontend điều phối hai bước (tài khoản trước, hồ sơ quán sau; tuần 3 chỉ làm phần tài khoản); **3A** tạo tài khoản `ACTIVE` ngay, xác thực email để tuần 7 nếu còn thời gian; **3B** đơn Flash Sale tính phí giao như đơn thường. | Sinh viên thấy các đề xuất hợp lý. Ghi nhận theo câu "đồng tình" của sinh viên; nếu muốn đổi quyết định nào thì sửa dòng này. |
| 2026-10-28 | **3C, gỡ món khỏi phiên Flash Sale:** gỡ = chặn lượt giữ mới, **lượt đã giữ trước thời điểm gỡ vẫn được tôn trọng** (khách vẫn thanh toán, hết hạn giữ chỗ thì hoàn kho như thường). Thêm trạng thái `REMOVED` cho `flash_sale_items` (lý do bắt buộc qua `ck_flash_sale_items_reason`, dùng chung `reviewed_by`/`reviewed_at` như bảng `dishes`); chỉ gỡ được khi phiên `SCHEDULED` hoặc `ACTIVE` (service kiểm tra). Use case con mới UC35.3 «extend» UC35. Redis: `fs:item:{itemId}.status = REMOVED`, Lua kiểm tra trước tiên; khi gỡ ghi Redis trước rồi mới ghi DB, DB lỗi thì hoàn tác Redis. Hủy luôn lượt giữ chưa thanh toán (cần lý do hủy mới) **không làm** trong nhóm Must; tự động gỡ khi món bị gỡ toàn nền tảng (sự kiện `DishRemoved`) là Could. | Công bằng với khách đã bấm mua trước, không cần luồng hủy hay hoàn tiền mới. SQL đã sửa và chạy thử. |

### 2.2 Còn chờ sinh viên

Không còn quyết định thiết kế nào chờ (tính đến 2026-10-28 tối). Quyết định mới phát sinh thì ghi vào đây, vào `docs/quyet-dinh-con-treo.md` và vào "Nhật ký quyết định" của `ke-hoach-do-an-2.md`.

### 2.3 Đồng bộ tài liệu: xong

`ke-hoach-do-an-2.md` (đồng bộ 2026-10-28), `thiet-ke-csdl.md`, `use-case-tong-hop.md`, `ma-sql-tao-database.md` đều khớp mục 2.1.

## 3. Thiết kế CSDL tóm tắt

| Database | Service | Bảng nghiệp vụ | Bảng kỹ thuật | FK | Redis |
| --- | --- | --- | --- | --- | --- |
| identity_db | identity-service | roles, users, user_roles, verification_tokens, refresh_tokens, addresses | outbox_events | 6 | thu hồi token |
| restaurant_db | restaurant-service | cuisine_types, restaurants, restaurant_cuisines, restaurant_documents, menu_categories, dishes, dish_documents, completed_orders, completed_order_items, reviews, review_items | outbox_events, processed_events | 14 | cache thực đơn |
| order_db | order-service | vouchers, orders, order_items, order_status_history | outbox_events, processed_events | 3 | giỏ hàng |
| payment_db | payment-service | payments, payment_transactions, vnpay_ipn_logs, refunds | outbox_events, processed_events | 2 | – |
| flashsale_db | flashsale-service | flash_sale_sessions, flash_sale_items, flash_sale_reservations, flash_sale_reconciliations | outbox_events, processed_events | 3 | tồn kho, người mua |
| notification_db | notification-service | user_contacts, notifications, email_logs | processed_events | 0 | – |

**Các kỹ thuật chính trong thiết kế**

- **Snapshot:** đơn hàng, thanh toán, suất Flash Sale chép lại tên quán, tên món, giá, địa chỉ tại thời điểm ghi.
- **Khóa lạc quan** (`version INTEGER`, `@Version`): `users`, `restaurants`, `dishes`, `orders`, `payments`, `vouchers`, `flash_sale_sessions`, `flash_sale_items`, `flash_sale_reservations`.
- **Xóa mềm:** chỉ `dishes.deleted_at`; bảng khác đổi trạng thái, không xóa bản ghi nghiệp vụ.
- **Khóa ngoại ghép** `dishes(category_id, restaurant_id)` → `menu_categories(id, restaurant_id)`: món chỉ thuộc danh mục của chính quán đó; xóa danh mục chỉ đặt `category_id = NULL`.
- **Tìm kiếm tiếng Việt không dấu:** `unaccent` + chỉ mục GIN trigram trong `restaurant_db`.
- **Toàn vẹn hai lớp:** quy tắc quan trọng chặn ở cả service lẫn database (CHECK, UNIQUE, unique có điều kiện, EXCLUDE).

**Trạng thái chính** (giá trị đúng như CHECK trong SQL)

- `orders.status`: `PENDING_PAYMENT` → `PENDING_CONFIRMATION` → `CONFIRMED` → `PREPARING` → `DELIVERING` → `COMPLETED`; hủy ở các bước đầu → `CANCELLED`. COD bỏ qua `PENDING_PAYMENT`.
- `orders.order_type`: `NORMAL`, `FLASH_SALE` (đơn Flash Sale bắt buộc `payment_method = 'VNPAY'` và có `flash_sale_reservation_id`).
- `payments.method`: `COD`, `VNPAY`; `payments.status`: `PENDING`, `PAID`, `FAILED`, `CANCELLED`, `REFUNDED`.
- `flash_sale_items.status`: `PENDING` → `APPROVED` hoặc `REJECTED`; `APPROVED` → `REMOVED` (Admin gỡ khỏi phiên).
- `flash_sale_reservations.status`: `RESERVED` → `ORDERED` → `COMPLETED`, hoặc `RELEASED` (kèm `release_reason`).

**Redis**

| Key | Kiểu | Service |
| --- | --- | --- |
| `auth:blacklist:{jti}`, `auth:user-revoked:{userId}` | STRING | identity ghi, api-gateway đọc |
| `request_rate_limiter.{key}.*` | STRING | api-gateway |
| `restaurant:menu::{restaurantId}`, `restaurant:detail::{id}`, `cuisine-types::all` | STRING (JSON) | restaurant (Cache-Aside) |
| `cart:{customerId}` | HASH, TTL 24 giờ | order |
| `fs:session:{sessionId}`, `fs:item:{itemId}` (có `maxPerCustomer`, `status`), `fs:stock:{itemId}`, `fs:buyers:{itemId}` | HASH / STRING / SET | flashsale (Lua giữ suất nguyên tử, trừ `quantity`) |

**Lua script giữ suất theo hướng B** (một lần gọi, nguyên tử): kiểm `status` trong `fs:item:{itemId}` (món đã `REMOVED` thì từ chối) → kiểm `quantity ≤ maxPerCustomer` → `SISMEMBER fs:buyers` nếu có thì từ chối → `GET fs:stock` nếu nhỏ hơn `quantity` thì từ chối → `DECRBY fs:stock quantity` + `SADD fs:buyers`. Hoàn kho: `INCRBY fs:stock quantity` + `SREM fs:buyers`. Thành công mới ghi PostgreSQL (`sold_quantity += quantity`).

Bảng "sự kiện Kafka nào ghi vào bảng nào" nằm ở mục 4.5 của `thiet-ke-csdl.md`.

## 4. Cấu trúc file và nơi đặt trong mã nguồn

```text
csdl-do-an-2/
├── database/
│   ├── postgres-init/00-create-databases.sql   → mount vào /docker-entrypoint-initdb.d (chạy 1 lần khi tạo container)
│   ├── identity-service/V1__init_schema.sql, V2__seed_roles_admin.sql
│   ├── restaurant-service/V1__init_schema.sql, V2__seed_cuisine_types.sql
│   ├── order-service/V1__init_schema.sql       (chỉ sửa COMMENT order_items.quantity)
│   ├── payment-service/V1__init_schema.sql
│   ├── flashsale-service/V1__init_schema.sql   (bản hướng B + 3C)
│   ├── notification-service/V1__init_schema.sql
│   └── test/kiem-thu-rang-buoc.sql, chay-thu.sh → chỉ để kiểm thử, KHÔNG đưa vào service
├── thiet-ke-csdl.md
├── csdl-hinh-ve.pdf, csdl-erd.drawio, png/
```

Khi tạo service (tuần 3 trở đi), chép file migration vào đúng service:

```text
<service>/src/main/resources/db/migration/V1__init_schema.sql
<service>/src/main/resources/db/migration/V2__seed_*.sql
```

Repo mã nguồn dự kiến có thêm `docs/` (các tài liệu này), `CLAUDE.md` ở gốc, `.specify/`, `.claude/skills/speckit-*`, `specs/`.

## 5. Quy ước khi viết code (dành cho Claude Code)

### 5.1 Flyway và migration

- Dependency (Spring Boot 4): dùng `spring-boot-starter-flyway`; kiểm tra xem có cần thêm `org.flywaydb:flyway-database-postgresql` khi dựng project (Flyway 10 trở lên tách riêng module PostgreSQL). Không chỉ khai báo `flyway-core` như thời Boot 3.
- **Không sửa** file `V1`/`V2` đã chạy trên một database có dữ liệu thật. Thay đổi schema = file mới `V3__mo_ta.sql`, `V4__…`. (Riêng `flashsale-service/V1` đã sửa ngày 2026-10-28 vì chưa service nào chạy Flyway và chưa có database thật.)
- Flyway kết nối bằng tài khoản của service (`order_svc`…), không dùng `postgres`.
- Extension `unaccent`, `pg_trgm` được tạo trong `00-create-databases.sql`; `V1` của restaurant chỉ `CREATE EXTENSION IF NOT EXISTS`.
- Không dùng `baseline-on-migrate` để lách lỗi "non-empty schema without schema history table". Nếu gặp lỗi này, database đã có bảng tạo tay: dùng database sạch.

### 5.2 Map entity JPA (Hibernate `validate` kiểm tra kiểu rất chặt)

> **Lưu ý:** bảng dưới viết khi chưa chọn Spring Boot 4. Hibernate đi kèm Boot 4 có thể khác; soát lại khi `validate` báo lỗi kiểu, đừng tin mù.

| Kiểu cột | Kiểu Java | Lưu ý |
| --- | --- | --- |
| `BIGINT GENERATED BY DEFAULT AS IDENTITY` | `Long` | `@GeneratedValue(strategy = GenerationType.IDENTITY)` |
| `BIGINT` (tiền) | `long` / `Long` | Không dùng `BigDecimal`, `double` |
| `INTEGER` | `Integer` | Cột `version` → `@Version Integer version` |
| `SMALLINT` | `Short` | Dùng `Integer` sẽ lỗi validate |
| `UUID` | `java.util.UUID` | Sinh ở ứng dụng trước khi ghi |
| `TIMESTAMPTZ` | `Instant` hoặc `OffsetDateTime` | Không dùng `LocalDateTime` |
| `DATE` / `TIME` | `LocalDate` / `LocalTime` | |
| `NUMERIC(3,2)` | `BigDecimal` | Điểm đánh giá trung bình |
| `VARCHAR` + `CHECK (… IN …)` | `enum` + `@Enumerated(EnumType.STRING)` | Tên hằng enum đúng như trong CHECK |
| `CHAR(64)` (`token_hash`) | `String` | Thêm `@JdbcTypeCode(SqlTypes.CHAR)` hoặc `columnDefinition = "char(64)"` |
| `JSONB` | `String` / `Map` / record | `@JdbcTypeCode(SqlTypes.JSON)` |
| Cột GENERATED (`flash_sale_reconciliations.difference`) | | `@Column(insertable = false, updatable = false)` |

- Bảng nối có khóa chính ghép (`user_roles`, `restaurant_cuisines`, `completed_order_items`, `review_items`): dùng `@EmbeddedId` / `@IdClass`, hoặc `@ManyToMany` cho `user_roles`.
- Bảng có khóa chính **không tự sinh**, không dùng `@GeneratedValue`: `roles.id` (`SMALLINT`, giá trị cố định nạp sẵn trong V2), `flash_sale_reservations.id` (UUID sinh ở ứng dụng, dùng làm mã giữ suất), `completed_orders.order_id` và `user_contacts.user_id` (lấy từ sự kiện Kafka), `processed_events.event_id`, `outbox_events.id` (UUID).
- `dishes.category_id` thuộc khóa ngoại ghép: map đơn giản là `Long categoryId`, hoặc `@ManyToOne` với `@JoinColumns` mà cột `restaurant_id` đặt `insertable = false, updatable = false`.
- `flash_sale_items.max_per_customer` và `flash_sale_reservations.quantity` là `INTEGER` → `Integer`.

### 5.3 Tham chiếu sang service khác

- **Không** tạo `@ManyToOne` / `@OneToMany` tới entity của service khác. Cột LR (`customer_id`, `restaurant_id`, `dish_id`, `order_id`… ở database khác) chỉ là `Long`.
- ID người dùng hiện tại lấy từ header `X-User-Id` (Gateway gắn), vai trò từ `X-User-Roles`. Service không tự giải mã JWT.
- Khi tạo đơn: gọi Feign sang restaurant-service lấy tên/giá món và quán, identity-service lấy địa chỉ, rồi **chép snapshot** vào `orders`, `order_items`.
- Danh sách cột LR đầy đủ: mục 4.4 của `thiet-ke-csdl.md`.

### 5.4 Outbox và Idempotent Consumer

- **Phát sự kiện:** trong **cùng giao dịch** với thay đổi nghiệp vụ, ghi một dòng `outbox_events` (`status = 'PENDING'`, `topic`, `event_type`, `aggregate_id` làm key message, `payload` JSONB). Job định kỳ đọc PENDING (chỉ mục `idx_outbox_events_pending`), gửi Kafka, đổi thành `SENT` (hoặc tăng `retry_count`, quá số lần thì `FAILED`). `outbox_events.id` là `eventId` gửi kèm message.
- **Nhận sự kiện:** trong cùng giao dịch với thay đổi nghiệp vụ, `INSERT` vào `processed_events(event_id, topic, event_type)`. Trùng khóa chính → sự kiện đã xử lý → bỏ qua.

### 5.5 Cấu hình datasource (ví dụ order-service)

```yaml
spring:
  datasource:
    url: jdbc:postgresql://postgres:5432/order_db      # trong mạng Docker Compose
    username: order_svc
    password: ${ORDER_DB_PASSWORD:order_dev_pwd}
  jpa:
    hibernate:
      ddl-auto: validate
    open-in-view: false
    properties:
      hibernate.jdbc.time_zone: UTC
  flyway:
    enabled: true
```

Mật khẩu dev theo mẫu `<service>_dev_pwd`; khi demo/triển khai phải đổi và truyền qua biến môi trường. Tài khoản Admin seed: `admin@giaodoan.local` / `Admin@123` (BCrypt), cũng phải đổi.

### 5.6 Múi giờ: lỗi sẽ gặp lại khi chạy service từ IDE trên Windows

Java trên Windows của sinh viên báo múi giờ là `Asia/Saigon`. Driver JDBC gửi tên này lên server, và PostgreSQL 16 trong Docker từ chối: `FATAL: invalid value for parameter "TimeZone": "Asia/Saigon"` (đã gặp với DBeaver). Spring Boot chạy từ IDE trên Windows nhiều khả năng gặp đúng lỗi này. Cách xử lý đề xuất (chưa chốt):

- Thêm VM option `-Duser.timezone=UTC` (hoặc `Asia/Ho_Chi_Minh`) cho cấu hình chạy của từng service, **hoặc**
- Gọi `TimeZone.setDefault(TimeZone.getTimeZone("UTC"))` ở đầu `main()` trước `SpringApplication.run(...)`.

Dữ liệu lưu UTC (`TIMESTAMPTZ`); hiển thị theo `Asia/Ho_Chi_Minh` ở tầng API hoặc frontend. Container dùng image Linux thường mặc định UTC nên không bị lỗi này.

### 5.7 Spring Boot 4 (chốt 2026-10-28)

Đã kiểm chứng từ hướng dẫn nâng cấp Spring Boot 4.0: Java tối thiểu 17 (dự án dùng 21); đổi tên starter (`spring-boot-starter-webmvc` thay `starter-web`, `spring-boot-starter-flyway`, `-data-jpa`, `-data-redis`, `-kafka`, `-validation`, `-actuator`, `-zipkin`, `-security`); Jackson 3 mặc định (groupId `tools.jackson`, `@JsonComponent` → `@JacksonComponent`, thay mapper cần bean `JsonMapper`); Spring Cloud không do Boot quản lý phiên bản, dùng 2025.1.x.

**Đã kiểm chứng ở tính năng 001** (phiên bản thật ở `docs/phien-ban-cong-nghe.md`): Spring Cloud Gateway (`spring-cloud-starter-gateway-server-webflux`, 5.0.4), Eureka (5.0.3), Spring Security 7.1.2, Testcontainers 2.0.5. **Chưa kiểm chứng, không được đoán:** artifact OpenFeign của 2025.1.x, Resilience4j, springdoc, MapStruct, Lombok, phiên bản Hibernate đi kèm. Tra start.spring.io hoặc tài liệu chính thức rồi ghi phiên bản đã dùng vào repo.

### 5.8 Spec Kit

Quy trình, bản nháp constitution và prompt cho tính năng đầu tiên nằm trong `docs/huong-dan-spec-kit-claude-code.md`. Tuần 3 dự kiến 3 tính năng: `001-nen-tang-he-thong`, `002-tai-khoan`, `003-giao-dien-xac-thuc`. Bước plan **không được tự thiết kế lại data model**: phải khớp file SQL.

### 5.9 Thời hạn X, Y, H (chốt 2026-10-28)

X = 10 phút, Y = 7 phút, H = 5 phút. Đặt trong cấu hình của từng service, đọc bằng `@ConfigurationProperties`; tên khóa gợi ý (chưa chốt): `app.timeouts.payment-minutes`, `app.timeouts.confirm-minutes`, `app.timeouts.flash-sale-hold-minutes`. Hạn chót tính lúc ghi và lưu trên từng bản ghi, nên đổi cấu hình không ảnh hưởng đơn cũ. Khi demo có thể đặt 1–2 phút để thấy hủy đơn và hoàn kho tự động.

## 6. Môi trường dev cục bộ (Windows + Docker Desktop, PowerShell)

**Tạo container lần đầu** (chạy trong thư mục `csdl-do-an-2`):

```powershell
docker run -d --name pg-csdl -e POSTGRES_PASSWORD=postgres -p 127.0.0.1:15432:5432 -v "${PWD}\database:/database" postgres:16
# đợi ~10 giây
docker exec pg-csdl bash /database/test/chay-thu.sh      # tạo 6 DB, chạy V1/V2, các phép thử
docker update --restart unless-stopped pg-csdl             # (tùy chọn) tự bật cùng Docker Desktop
```

**Sau khi đổi file SQL:** container cũ chứa schema cũ, phải tạo lại: `docker rm -f pg-csdl`, rồi chạy lại các lệnh trên. Nếu gặp lỗi `\r: command not found` thì dùng lệnh `sed` ở mục 7. Kết quả đúng: không có dòng `SAI:` và có **39** dòng `OK:`. Các dòng `NOTICE: database ... does not exist, skipping` ở đầu là bình thường (lệnh `DROP ... IF EXISTS` trên container mới).

**Mỗi lần mở lại máy:** mở Docker Desktop, đợi "Engine running", rồi `docker start pg-csdl`. Dữ liệu vẫn còn. **Không** chạy lại `docker run`.

| Lệnh | Tác dụng | Dữ liệu |
| --- | --- | --- |
| `docker start pg-csdl` / `docker stop pg-csdl` | Bật / tắt | Giữ nguyên |
| `docker rm -f pg-csdl` | Xóa container | Mất hết (tạo lại bằng các lệnh trên) |

**Kết nối công cụ giao diện:** Host `127.0.0.1`, Port `15432`, Database `postgres`, User `postgres`, Password `postgres`. DBeaver: tích "Show all databases". Sau khi tạo lại container, làm mới (Refresh) kết nối.

**Xem nhanh bằng dòng lệnh:**

```powershell
docker exec pg-csdl psql -U postgres -c "\l"
docker exec pg-csdl psql -U postgres -d order_db -c "\dt"
docker exec pg-csdl psql -U postgres -d order_db -c "\d orders"
```

**Lưu ý:** `pg-csdl` chứa dữ liệu mẫu từ `kiem-thu-rang-buoc.sql` và **không có** bảng lịch sử Flyway. Chỉ dùng để xem thiết kế, chụp hình báo cáo. Khi chạy hệ thống bằng Docker Compose + Flyway (tuần 3), xóa `pg-csdl` trước (`docker rm -f pg-csdl`) và dùng container PostgreSQL trong Compose có volume riêng (mẫu ở mục 10 của `thiet-ke-csdl.md`).

## 7. Lỗi đã gặp và cách sửa

| Lỗi | Nguyên nhân | Cách sửa |
| --- | --- | --- |
| `failed to connect to the docker API at npipe:////./pipe/dockerDesktopLinuxEngine` | Docker Desktop chưa chạy | Mở Docker Desktop, đợi "Engine running"; nếu báo lỗi WSL thì `wsl --update` |
| `%!c(string=is not a valid Windows path)…` | Dùng `%cd%` (cú pháp CMD) trong PowerShell | Dùng `${PWD}` |
| `password authentication failed for user "postgres"` ở cổng 5432 | Nhiều khả năng máy đã cài PostgreSQL riêng chiếm cổng 5432, công cụ kết nối nhầm server | Map container sang cổng khác (`15432`) |
| `TcpTestSucceeded : False` ở cổng 5433 / `Socket is not connected (10057)` | Container vẫn map cổng cũ, chưa tạo lại | `docker rm -f pg-csdl` rồi `docker run` lại với `-p 127.0.0.1:15432:5432` |
| `\r: command not found` khi chạy `chay-thu.sh` | File bị đổi xuống dòng CRLF khi giải nén trên Windows | `docker exec pg-csdl bash -c "sed -i 's/\r$//' /database/test/chay-thu.sh && bash /database/test/chay-thu.sh"` |
| Chạy `chay-thu.sh` ra thiếu dòng `OK:` (36 thay vì 39) | Đang đọc file SQL/kiểm thử bản cũ trong `database/` (chép đè chưa đúng chỗ) | Chép đúng 3 file mới (flashsale V1, order V1, kiem-thu) vào đúng thư mục, tạo lại container; kiểm bằng `docker exec pg-csdl grep -c "REMOVED" /database/flashsale-service/V1__init_schema.sql` (phải > 0) |
| `FATAL: invalid value for parameter "TimeZone": "Asia/Saigon"` (DBeaver) | Java gửi tên múi giờ cũ `Asia/Saigon` | Thêm `-Duser.timezone=Asia/Ho_Chi_Minh` bên dưới dòng `-vmargs` trong `dbeaver.ini`, rồi mở lại DBeaver |
| `00-create-databases.sql` lỗi trong Query Tool của pgAdmin | File dùng lệnh `\connect` của psql | Chạy bằng `psql` hoặc dùng `chay-thu.sh` trong container |
| Flyway: "non-empty schema without schema history table" | Database đã có bảng tạo tay | Dùng database/container sạch cho Flyway |
| Gateway chạy từ `mvnw -pl api-gateway` không đọc được khóa công khai | `file:./secrets/...` tính từ thư mục module `api-gateway/`, không phải gốc kho mã | Đặt `JWT_PUBLIC_KEY_LOCATION` là đường dẫn tuyệt đối (README, mục "Chạy nhanh") |
| Sửa script khởi tạo database nhưng database không đổi | Script chỉ chạy ở lần khởi tạo đầu của volume | `docker compose --profile gateway down -v` rồi `up -d --build` (chỉ project `food-delivery`) |
| Token thiếu `iat` vẫn lọt qua | Spring Security tự điền `iat = exp - 1s` khi thiếu | Kiểm claim bắt buộc trên claim thô bằng Nimbus `DefaultJWTClaimsVerifier` (`JwtDecoderConfig`) |
| Test WebSocket/Upgrade chập chờn "Connection prematurely closed" | Reactor Netty đóng kết nối sau khi từ chối yêu cầu `Upgrade: websocket`, client test dùng lại kết nối trong pool | Client test dùng `HttpClient.newConnection()` |

## 8. Việc tiếp theo

1. **Sinh viên:** mở `csdl-erd.drawio` và `use-case-phan-ra.drawio` bản đã sửa, xuất lại `csdl-hinh-ve.pdf`, `png/` và `use-case-hinh-ve.pdf`.
2. ~~Tạo repo, đặt `CLAUDE.md`, cài Spec Kit~~ **Xong** (repo đã đẩy lên GitHub).
3. **Tuần 3:** `001-nen-tang-he-thong` (mục 10) và `002-tai-khoan` (mục 11) **đã xong**; còn `003-giao-dien-xac-thuc` (nội dung ở hướng dẫn, mục 5). Mô tả gốc của cả ba: Docker Compose (PostgreSQL 16 mount `database/postgres-init` vào `/docker-entrypoint-initdb.d`), `discovery-server`, `api-gateway`, `identity-service` (migration vào `db/migration/`, datasource như mục 5.5, múi giờ như mục 5.6), frontend. `config-server` làm cuối hoặc dời. Đích: `docker compose up` chạy toàn bộ hạ tầng và đăng nhập được qua Gateway.
4. Hoàn tất các phần còn lại của tuần 2 sát tuần cần dùng: API spec (OpenAPI), sequence diagram (đặt hàng, kiểm duyệt món, Flash Sale), danh sách Kafka topic chi tiết, wireframe.
5. Sau tuần 3: đánh giá có giữ Spec Kit không (tiêu chí ở hướng dẫn, mục 9).
6. Trước khi demo: đổi mật khẩu dev của 6 role và mật khẩu Admin seed, truyền qua biến môi trường.

## 9. Các file tài liệu trong `docs/`

| File | Nội dung |
| --- | --- |
| `docs/ke-hoach-do-an-2.md` | Kế hoạch tổng: phạm vi, tác nhân, 42 use case, quy tắc nghiệp vụ, kiến trúc, lịch 12 tuần, nhật ký quyết định |
| `docs/tien-do-thiet-ke-csdl.md` | File này: tiến độ, quyết định đã chốt, quy ước code, môi trường dev |
| `docs/quyet-dinh-con-treo.md` | Các quyết định từng treo, nay đã chốt hết (giữ làm lịch sử lý do) |
| `docs/use-case-tong-hop.md` | Danh sách use case và use case con (đã có UC35.3, UC27.2 mới) |
| `docs/thiet-ke-csdl.md` | Thiết kế CSDL: nguyên tắc, thiết kế từng database, quan hệ, Redis, chỉ mục, từ điển dữ liệu |
| `docs/ma-sql-tao-database.md` | Mã SQL nguyên văn (bản sao của các file trong `database/`, trừ file kiểm thử) |
| `docs/huong-dan-spec-kit-claude-code.md` | Cách dùng Spec Kit với Claude Code, bản nháp constitution |

## 10. Tính năng 001-nen-tang-he-thong: đã xong (2026-11-07)

Đặc tả, kế hoạch, hợp đồng và kết quả kiểm chứng nằm ở `specs/001-nen-tang-he-thong/` (đối chiếu từng yêu cầu: `doi-chieu.md`). Phiên bản đã dùng: `docs/phien-ban-cong-nghe.md`. Cách chạy: `README.md` và `quickstart.md`.

### 10.1 Đã làm

| Hạng mục | Sản phẩm |
| --- | --- |
| Khung Maven | `pom.xml` cha (Spring Boot 4.1.2, Spring Cloud 2025.1.4, Java 21), Maven Wrapper, đúng hai module `discovery-server`, `api-gateway` |
| Hạ tầng | `docker-compose.yml` (project `food-delivery`): PostgreSQL 16, Redis 8, Kafka 4.3.1 (KRaft), Kafka UI, `discovery-server`, `api-gateway` (profile `gateway`); `.env.example`; `scripts/gen-dev-keys.ps1`, `scripts/verify-infra.ps1` |
| `discovery-server` | Eureka server, health ở cổng quản trị |
| `api-gateway` | Định tuyến 6 service theo tên, xác thực JWT RS256, thu hồi token qua Redis, chuyển danh tính, vai trò theo route, rate limit, giới hạn kích thước, CORS, WebSocket, lỗi chuẩn, mã truy vết |
| Kiểm thử | 106 test của gateway và 2 test của discovery-server, Redis thật qua Testcontainers; `mvnw verify` xanh liên tiếp 3 lần (T081) |

### 10.2 Quyết định mới

| Chủ đề | Quyết định |
| --- | --- |
| Hai chế độ chạy | Mặc định: Compose dựng 5 dịch vụ (PostgreSQL, Redis, Kafka, Kafka UI, `discovery-server`), gateway chạy từ máy host (`mvnw` hoặc IDE). Profile `gateway` (`docker compose --profile gateway up -d --build`): thêm `api-gateway` trong container, dùng cho demo và kiểm thử tích hợp |
| Nền tảng gateway | WebFlux (`spring-cloud-starter-gateway-server-webflux`) |
| Cổng ngoài (chỉ `127.0.0.1`) | 8080 gateway, 8761 Eureka, 5434 PostgreSQL, 6380 Redis, 9094 Kafka, 8089 Kafka UI. Cổng quản trị `8081` (health cho Docker) không bao giờ publish. Tránh 5432, 15432 (`pg-csdl`), 5433, 6379, 9092, 8088 (bộ `exp-*`) |
| Đường dẫn | `/api/<tên-service>/<đường-dẫn>`; gateway cắt hai đoạn đầu (`StripPrefix=2`); tìm service qua Eureka theo `lb://<tên-service>` |
| Token | Chỉ nhận `RS256`, chỉ có khóa công khai ở gateway; claim bắt buộc `sub`, `jti`, `iat`, `exp`; vai trò ở claim `roles` |
| Header danh tính | `X-User-Id` = `sub`; `X-User-Roles` = vai trò viết hoa cách nhau dấu phẩy (`CUSTOMER,MERCHANT`), **rỗng nghĩa là không có vai trò**; gateway xóa mọi giá trị do người gọi gửi, kể cả ở route công khai |
| Thu hồi token | Đọc `auth:blacklist:{jti}` và `auth:user-revoked:{sub}` trong một lệnh MGET, thời hạn 500 ms; Redis lỗi thì **503** ở route cần đăng nhập, không cho qua |
| Xóa thông tin xác thực | Gateway xóa `Authorization` trước khi chuyển xuống service, ở mọi route; gỡ tham số `access_token` khỏi URL ở mọi route |
| WebSocket | Token qua `?access_token=<JWT>`, chỉ đọc ở đường `/api/*/ws/**` và phương thức GET; gửi cả header lẫn tham số thì 401; không dùng SockJS; chỉ kiểm tra lúc bắt tay; bắt tay chịu rate limit như yêu cầu thường |
| Chuỗi bảo mật | Nhiều `SecurityWebFilterChain` theo thứ tự: quản trị (health ở cổng 8081) → đường bị chặn (`/api/*/actuator/**`, luôn 403 kể cả không token) → route công khai → WebSocket → còn lại. Mã truy vết chạy trước CORS, CORS chạy trước bảo mật (preflight không bao giờ 401) |
| Mã trạng thái | Chưa xác thực tới đường không tồn tại: 401 (không dò được đường); đã xác thực: 404. Service chưa đăng ký: 503. Chậm: 504. Lỗi chuẩn gồm `code`, `message`, `timestamp`, `traceId` |
| Rate limit | 10 yêu cầu/giây, dồn tối đa 20, khóa `user:<sub>` (đã xác thực) hoặc `ip:<địa chỉ>`, **không bao giờ** lấy từ `X-User-Id`; tính **mỗi người dùng trên mỗi route**; route VNPay miễn |
| Kích thước | `RequestSize` 1 MB mặc định theo route, đo bằng `Content-Length`; thân chunked do Nginx giới hạn ở tuần 11 |
| VNPay tạm | `/api/payment-service/vnpay/ipn`, `/api/payment-service/vnpay/return`; nằm ở **hai nơi** (route `payment-service-vnpay` và `app.gateway.public-paths`), đổi cả hai khi tính năng thanh toán chốt đường dẫn |
| Bí mật | `.env` và `secrets/` bị Git loại; container gateway chỉ nhận `jwt-public.pem`; mật khẩu dev chỉ theo mẫu `<tên>_dev_pwd` (ngoại lệ FR-008) |

### 10.3 Hạn chế đã biết

- **Thân chunked** không bị gateway giới hạn (đã chấp nhận). Nginx tuần 11: `client_max_body_size 1m` cho `/api`, `10m` cho đường tải giấy tờ; mỗi service về sau đặt giới hạn riêng của framework.
- **Bộ đếm theo từng route**: Gateway ghép mã route vào khóa Redis nên 10/20 tính riêng mỗi (người dùng, route). Đã chấp nhận.
- **Burst thực tế tới khoảng 30**: script Lua của Gateway tính theo giây nguyên, token hồi từng bước 10 mỗi lần qua ranh giới giây.
- **Redis dừng**: route cần đăng nhập 503; route công khai có giới hạn chạy tiếp nhưng chậm thêm khoảng 0,5 giây và không có giới hạn tần suất.
- **Lệch đồng hồ khi kiểm `exp`**: gateway chấp nhận độ lệch 60 giây (đo thực nghiệm: hết hạn 55 giây trước vẫn qua, 65 giây trước bị 401).
- **WebSocket đang mở** không bị ngắt khi token hết hạn hoặc bị thu hồi (chỉ kiểm tra lúc bắt tay).
- **Địa chỉ nguồn qua Docker Desktop**: khóa `ip:` có thể chung cho mọi yêu cầu chưa đăng nhập từ máy dev.
- **Phản hồi bị cắt giữa chừng** không đổi được sang 502 sau khi đã gửi đầu phản hồi.
- **Route upload giấy tờ 10 MB** chưa có route thật (chỉ route mẫu trong test); tạo ở tính năng cần nó.

### 10.4 Việc kế tiếp cho các tính năng sau

- ~~`002-tai-khoan` (identity-service)~~ **Xong** (mục 11): cấp token đúng hợp đồng `contracts/auth-token.md`, ghi `auth:blacklist:{jti}`. Phần chưa làm của dòng này: ghi `auth:user-revoked:{userId}` (cần UC30 khóa tài khoản) và `role-rules` thật cho gateway (002 không có đường nào theo vai trò).
- Mỗi service mới: thêm route trong `application.yml` của gateway (chỉ cấu hình), thêm dòng `COPY <module>/pom.xml` vào Dockerfile của các module khác.
- Tuần 11: Nginx đứng trước gateway; chỉ tin `X-Forwarded-For` do Nginx đặt.
- Trước khi demo: đổi mật khẩu dev (`POSTGRES_PASSWORD`, sáu mật khẩu role, Admin seed).


## 11. Tính năng 002-tai-khoan: đã xong (2026-11-18)

Đặc tả, kế hoạch, hợp đồng và quickstart nằm ở `specs/002-tai-khoan/` (kết quả chạy đầu-cuối ghi ở cuối `tasks.md`). Hợp đồng HTTP: `specs/002-tai-khoan/contracts/identity-api.md`. Phiên bản đã dùng: `docs/phien-ban-cong-nghe.md` mục 5.

### 11.1 Đã làm

| Hạng mục | Sản phẩm |
| --- | --- |
| `identity-service` (module Maven thứ ba) | Cổng 8082, quản trị 8083, gói `vn.giaodoan.identity`. Đăng ký khách hàng và đối tác (chỉ bước tài khoản), đăng nhập, làm mới, đăng xuất. Flyway chạy `V1`, `V2` có sẵn (nguồn ở `database/identity-service`, Maven chép vào `db/migration` lúc build) |
| Token | JWT RS256 đúng năm claim `sub`, `roles`, `jti`, `iat`, `exp` (hạn 15 phút), chỉ ký bằng khóa bí mật; refresh token 32 byte ngẫu nhiên Base64URL, DB chỉ lưu SHA-256 (hạn 7 ngày, không xoay vòng) |
| Outbox | `UserRegistered` (`PENDING`, topic `user-events`) ghi cùng giao dịch với `users` và `user_roles` |
| `api-gateway` | Thêm bốn đường công khai và hai header `X-Token-Id`, `X-Token-Expires-At`; cập nhật `application-test.yml` và test của cổng |
| Docker | `identity-service/Dockerfile`; service `identity-service` trong profile `gateway` của `docker-compose.yml` (không publish cổng); biến identity trong `.env.example` |
| Kiểm thử | **308 test, 0 lỗi, 0 bỏ qua** (`.\mvnw test`, 2026-11-18): `identity-service` 174, `api-gateway` 132 (106 của 001 cộng 26 của 002), `discovery-server` 2. PostgreSQL 16 và Redis 8 thật qua Testcontainers. Kịch bản đầu-cuối `scripts/smoke-002.ps1` qua Gateway thật: 70 kịch bản, 70 đạt |
| Đo hiệu năng (SC-008) | Qua Gateway thật, mỗi loại 10 lần: đăng ký tb 230 ms / lớn nhất 294 ms, đăng nhập tb 284 / 346 ms, làm mới tb 62 / 89 ms (đều dưới 1 giây). Đăng ký rồi đăng nhập xong (SC-001, thời gian máy): 0,49 giây |
| Tài liệu | Sơ đồ tuần tự `docs/so-do-tuan-tu-tai-khoan-va-gateway.md` và hợp đồng 001 (`gateway-http.md`, `auth-token.md`) đã cập nhật cho khớp; `docs/phien-ban-cong-nghe.md` mục 5 |

### 11.2 Quyết định mới

| Chủ đề | Quyết định |
| --- | --- |
| Truyền refresh token | Thân JSON `{"refreshToken": "..."}` ở làm mới và đăng xuất. Không đổi claim JWT của 001 |
| Hai header mới của Gateway | `X-Token-Id` (= `jti`) và `X-Token-Expires-At` (= `exp`, giây epoch); Gateway xóa mọi giá trị do người gọi gửi. identity-service cần chúng để blacklist đúng access token đang dùng |
| Thứ tự đăng xuất | Kiểm tra refresh token thuộc đúng `X-User-Id` → thu hồi ở DB (giao dịch riêng, commit) → ghi blacklist ở Redis. Redis không bao giờ nằm trong giao dịch DB. Redis lỗi sau khi DB đã commit: 503 và gọi lại là an toàn (refresh token đúng chủ đã thu hồi hoặc hết hạn vẫn được chấp nhận) |
| Đăng xuất bằng refresh token của người khác | 400 `INVALID_REFRESH_TOKEN`, cùng mã, thông điệp và cấu trúc với "refresh token không tồn tại" (không lộ thông tin), không ghi gì. Refresh token của **thiết bị khác cùng tài khoản** thì hợp lệ (204), vì access token không mang mã phiên |
| TTL khóa blacklist | `max(exp − now, 0) + 60` giây (`exp − now` làm tròn lên), luôn ghi kể cả khi `exp ≤ now`. 60 giây là thuộc tính `app.security.blacklist-clock-skew`, khớp độ lệch `exp` mà Gateway chấp nhận; đổi một bên thì đổi bên kia |
| Bốn đường công khai | `/api/identity-service/auth/register/customer`, `/register/merchant`, `/login`, `/refresh`: khớp chính xác, không `/auth/**` (sẽ mở luôn đăng xuất) |
| Cổng | identity-service 8082, quản trị 8083 (không publish). `eureka.instance.prefer-ip-address=true` |
| Không có `V3` | `V1` và `V2` của identity không bị sửa; `status` đặt `ACTIVE` tường minh trong mã (mặc định cột là `UNVERIFIED`) |
| Không dùng `spring-boot-starter-security` | identity-service chỉ có `spring-security-crypto` (BCrypt) và `spring-security-oauth2-jose` (ký). Không giải mã JWT: việc đó chỉ Gateway làm |
| Mật khẩu và SĐT | Mật khẩu 8–64 ký tự ASCII in được (`0x21`–`0x7E`, không dấu cách), có chữ cái và chữ số. SĐT 10 chữ số bắt đầu bằng 0, chấp nhận khoảng trắng và dấu chấm rồi chuẩn hóa. Hai đường đăng ký riêng, không có trường vai trò do người gọi gửi |
| Không rò bí mật vào log | `toString()` của mọi record mang mật khẩu hoặc token che giá trị bằng `***` (Spring ghi log DEBUG các đối tượng yêu cầu và phản hồi bằng `toString()`); có test `NoSecretLeakTest` với `org.springframework.web` ở DEBUG |
| `ip_address` của phiên | Lấy phần tử cuối của `X-Forwarded-For` (do Gateway thêm), không tin giá trị client tự gửi; đã kiểm chứng qua Gateway thật với giá trị giả |

### 11.3 Hạn chế đã biết

- **Gateway trong container không tới được identity-service chạy ở host:** nếu `api-gateway` chạy trong container (profile `gateway`) còn identity-service chạy từ IDE hoặc `mvnw`, IP mà identity-service đăng ký với Eureka có thể không tới được từ container. Cách chạy hỗ trợ: gateway và identity-service cùng chạy từ `mvnw`/IDE, hoặc cả hai trong Compose.
- **Job phát outbox chưa làm:** `outbox_events` chỉ được ghi (`PENDING`); không có `@Scheduled`, không có `spring-kafka`. Việc phát lên Kafka dời sang tính năng có notification-service.
- **Mật khẩu Admin mặc định `Admin@123`** (từ `V2`) và mật khẩu dev của database phải đổi trước khi demo, truyền qua biến môi trường.
- **Chưa có `auth:user-revoked`:** cần UC30 (khóa tài khoản); đăng nhập và làm mới đã từ chối tài khoản `LOCKED`, kiểm thử bằng cách đặt trạng thái trực tiếp trong DB.
- **Đăng xuất chỉ thu hồi một thiết bị:** không có "đăng xuất mọi thiết bị" trong 002.
- **SC-001 đo bằng tay** (gồm thời gian người dùng gõ biểu mẫu) chưa đo; chỉ có thời gian máy (0,49 giây). Thuộc về giao diện (tính năng 003).
- **Dữ liệu thử của `scripts/smoke-002.ps1`** (tài khoản `smoke<hậu tố>...`) để lại trong `identity_db`; xóa theo quickstart mục 5.

### 11.4 Việc kế tiếp

- `003-giao-dien-xac-thuc`: giao diện đăng ký, đăng nhập, đăng xuất; nơi lưu token ở frontend (ĐM-08); phân biệt 401 `INVALID_CREDENTIALS` và 401 hết hạn bằng trường `code`.
- UC30 (khóa/mở khóa) sẽ ghi `auth:user-revoked:{userId}` (hợp đồng 001 đã có); khi có notification-service thì làm job phát outbox.
- Trước khi demo: đổi mật khẩu Admin seed và mật khẩu dev.
