# Tiến độ và bàn giao: Thiết kế cơ sở dữ liệu – Đồ án 2

> **Cập nhật 2026-12-27:** tính năng `015-fs-don-hoan-kho` đã làm xong cài đặt P3 (đối soát tồn kho khi đóng phiên, migration `V2` của flashsale-service); đột biến D1 và smoke do sinh viên chạy đã đạt, đã commit `a6f7ae1`; xem **mục 26**.
> **Cập nhật 2026-12-26:** tính năng `015-fs-don-hoan-kho` (đơn Flash Sale từ lượt giữ, hoàn kho) đã làm xong P1 và P2; kết quả ở **mục 25**.
> **Cập nhật 2026-12-25:** tính năng `014-fs-giu-suat` (flashsale-service: khách giữ suất món Flash Sale nguyên tử bằng Lua, giới hạn tốc độ và Bulkhead cho đường mua, bộ phát outbox lên topic `flashsale-events`; chỉ backend) đã làm xong phần cài đặt, kiểm thử và smoke (toàn repo 5231 test, 0 lỗi; sau đó thêm test và chạy lại riêng `flashsale-service` 703 và `api-gateway` 679, 0 lỗi; smoke 31/31 đạt, chạy trước D223). Còn mở: `/speckit-converge`. Kết quả, quyết định D205–D223 và việc chuyển sang 015 ở **mục 24**.
> **Cập nhật 2026-12-22:** tính năng `013-fs-phien` (flashsale-service: quản lý phiên Flash Sale, đăng ký và duyệt món, nạp suất vào Redis, tự mở và đóng phiên, danh sách phiên công khai cho khách; chỉ backend) đã làm xong phần cài đặt, kiểm thử và tài liệu (432 test của `flashsale-service`, toàn repo 4936 test, 0 lỗi); các việc sinh viên chạy tay đã xong (đột biến M1 đến M8; smoke 34/34 đạt ngày 2026-12-23) và đã chạy một vòng hội tụ. Kết quả, quyết định D186–D204, quy ước cho 014 và hạn chế đã biết ở **mục 23**.
> **Cập nhật 2026-12-15:** tính năng `011-vnpay-hoan-tien-qua-han` (thanh toán VNPay và IPN, hoàn tiền kể cả nhánh `LATE_PAYMENT`, sự kiện `payment-events`, bên nhận ở order-service, bộ hủy đơn quá hạn; `payment_db` thêm `V2` và `V3`) đã làm xong phần cài đặt, kiểm thử và smoke hai chế độ (host và container, 85/85); chỉ còn thử VNPay sandbox thật (T126, do sinh viên làm) và hội tụ. Kết quả, quyết định D145–D160, hạn chế và việc để lại ở **mục 21**.
> **Cập nhật 2026-12-09:** tính năng `010-kafka-thanh-toan-nen` (phát outbox của order-service lên Kafka, thư viện Idempotent Consumer `event-consumer-common`, `payment-service` nền cho COD) đã làm xong phần cài đặt, kiểm thử, smoke và tài liệu (còn hội tụ và điểm dừng cuối); kết quả, quyết định D130–D144 và hạn chế đã biết ở **mục 20**.
> **Cập nhật 2026-12-08:** tính năng `009-giao-dien-dat-hang-cod` (giao diện khách: xem quán, giỏ hàng, đặt hàng COD, đơn của tôi) đã làm xong phần cài đặt, ảnh duyệt và tài liệu; kết quả, quyết định D98–D127 và hạn chế ở **mục 19**.
> **Cập nhật 2026-12-07:** tính năng `007-anh-mo-ta-quan` (ảnh quán và mô tả quán, restaurant-service) đã làm xong phần cài đặt, smoke và tài liệu (còn hội tụ và điểm dừng cuối); kết quả, quyết định mới, điều lệch so với plan và hạn chế đã biết ở **mục 17**.
> **Cập nhật 2026-12-04:** tính năng `006-khach-xem-quan` (khách xem quán, đọc công khai và đệm Redis của restaurant-service) đã làm xong phần cài đặt, smoke và tài liệu (còn chạy `/speckit-converge`); kết quả, quyết định mới và hạn chế đã biết ở **mục 16**.
> **Cập nhật 2026-12-01:** tính năng `005-thuc-don` (thực đơn và kiểm duyệt món, restaurant-service) đã làm xong phần cài đặt, smoke và tài liệu (còn chạy `/speckit-converge`); kết quả, quyết định mới và hạn chế đã biết ở **mục 14**.
> **Cập nhật 2026-11-25:** tính năng `004-nha-hang` (restaurant-service) đã làm xong (1180 test, smoke 299/299); kết quả, quyết định mới và hạn chế đã biết ở **mục 13**.
> **Cập nhật 2026-11-19:** tính năng `003-giao-dien-xac-thuc` (frontend: đăng ký, đăng nhập, đăng xuất, giữ phiên, chặn trang) đã xong; kết quả, quyết định mới (kể cả **ĐM-08 đã chốt**) và hạn chế đã biết ở **mục 12**.
> **Cập nhật 2026-11-18:** tính năng `002-tai-khoan` (identity-service) đã làm xong; kết quả, quyết định mới và hạn chế đã biết ở **mục 11**.
> **Cập nhật 2026-11-07:** tính năng `001-nen-tang-he-thong` đã làm xong (Maven nhiều module, `discovery-server`, `api-gateway`, Docker Compose); quyết định và hạn chế đã biết ở **mục 10**.
> **Cập nhật:** 2026-10-28 (tối: đã kiểm tra lại toàn bộ file CSDL sinh viên gửi, sửa theo hướng B + 3C, chạy lại đầy đủ `chay-thu.sh` đạt 39 dòng `OK:` trên máy sinh viên, đồng bộ `thiet-ke-csdl.md`, `use-case-tong-hop.md`, `csdl-erd.drawio`, `use-case-phan-ra.drawio`, `ke-hoach-do-an-2.md`, thêm `ma-sql-tao-database.md`).
> **Claude / Claude Code:** đọc file này **sau** `ke-hoach-do-an-2.md` (phạm vi, use case, quy ước chung, nhật ký quyết định) và **trước** khi viết code liên quan đến database, entity JPA, Flyway, Kafka consumer/producer hoặc Docker Compose.
> - Kế hoạch `ke-hoach-do-an-2.md` đã đồng bộ ngày 2026-10-28; nếu vẫn thấy lệch giữa hai file thì theo file này.
> - Điểm còn mở nằm ở `docs/quyet-dinh-con-treo.md` (QĐ9: phần ảnh quán và mô tả quán đã đóng ở 007; giờ mở cửa vẫn để sau): **không tự chọn thay sinh viên**, gặp thì dừng và hỏi.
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
| Tạo bảng | Flyway (`V1__init_schema.sql`, `V2__seed_*.sql`), Hibernate `ddl-auto=validate`. Từ 011, `payment_db` có thêm `V2__vnpay_late_refund_reason_and_payment_deadline.sql` và `V3__refunds_payment_id_index.sql` (mục 21) |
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
- Repo mã nguồn đã có, Spec Kit đã cài, tính năng 001 (mục 10), 002 (mục 11), 003 (mục 12), 004 (mục 13), 005 (mục 14), 006 (mục 16), 007 (mục 17, còn hội tụ và điểm dừng cuối), 008 (mục 18), 009 (mục 19), 010 (mục 20) và 011 (mục 21, còn thử sandbox T126 và hội tụ) đã xong (003: T001–T106; 005: T001–T101; 006: T001–T156; 007: T001–T104). T105 đã xong: `docs/frontend-quy-luat-giao-dien.md` đã cập nhật 2026-11-19 sau khi sinh viên đồng ý.

### 1.3 Thời gian biểu

Trạng thái các tuần ghi trong mục 7 của `ke-hoach-do-an-2.md` (T1 gần xong, T2 đang làm, T3 gần xong: 001, 002 và phần mã của 003 đã xong). `config-server` là mục Should nhưng nằm trong T3; làm cuối tuần hoặc dời sau.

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
- `refunds.status`: `PENDING`, `SUCCESS`, `FAILED`; `refunds.reason`: `CUSTOMER_CANCELLED`, `RESTAURANT_REJECTED`, `CONFIRMATION_TIMEOUT`, `LATE_PAYMENT` (giá trị thứ tư thêm ở `V2` của payment-service, tính năng 011).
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
3. **Tuần 3:** `001-nen-tang-he-thong` (mục 10) và `002-tai-khoan` (mục 11) **đã xong**; `003-giao-dien-xac-thuc` **đã xong** (mục 12); `004-nha-hang` **đã xong** (mục 13); `005-thuc-don` **đã xong** (mục 14, còn `/speckit-converge`). Mô tả gốc của cả ba: Docker Compose (PostgreSQL 16 mount `database/postgres-init` vào `/docker-entrypoint-initdb.d`), `discovery-server`, `api-gateway`, `identity-service` (migration vào `db/migration/`, datasource như mục 5.5, múi giờ như mục 5.6), frontend. `config-server` làm cuối hoặc dời. Đích: `docker compose up` chạy toàn bộ hạ tầng và đăng nhập được qua Gateway.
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
| `docs/thiet-ke-csdl.md` | Thiết kế CSDL: nguyên tắc, thiết kế từng database, quan hệ, Redis, chỉ mục, từ điển dữ liệu (đã đồng bộ với `V2`, `V3` của payment-service ở 011) |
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
| Cổng ngoài (chỉ `127.0.0.1`) | 8080 gateway, 8761 Eureka, 5434 PostgreSQL, 6380 Redis, 9094 Kafka, 8089 Kafka UI. Cổng quản trị `8081` (health cho Docker) không bao giờ publish. Cổng 8084 (API) và 8085 (quản trị) của `restaurant-service` cũng không publish (chỉ Gateway nối tới). Tránh 5432, 15432 (`pg-csdl`), 5433, 6379, 9092, 8088 (bộ `exp-*`) |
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

- `003-giao-dien-xac-thuc`: **đã xong (mục 12)**; giao diện đăng ký, đăng nhập, đăng xuất đã làm; **ĐM-08 đã chốt** (access token trong bộ nhớ, refresh token và bản chụp người dùng ở `localStorage`); frontend phân biệt 401 `INVALID_CREDENTIALS` và 401 hết hạn bằng trường `code`.
- UC30 (khóa/mở khóa) sẽ ghi `auth:user-revoked:{userId}` (hợp đồng 001 đã có); khi có notification-service thì làm job phát outbox.
- Trước khi demo: đổi mật khẩu Admin seed và mật khẩu dev.


## 12. Tính năng 003-giao-dien-xac-thuc: đã xong (2026-11-19)

Đặc tả, kế hoạch, hợp đồng, quickstart và danh sách task nằm ở `specs/003-giao-dien-xac-thuc/`; nhật ký kiểm tay, số đo và ảnh chụp ở `specs/003-giao-dien-xac-thuc/screenshots/giai-doan-a/ghi-chu.md` và `giai-doan-b/ghi-chu.md`. Phiên bản đã dùng: `docs/phien-ban-cong-nghe.md` mục 6. **Trạng thái:** T001–T106 xong (106/106). Chưa commit.

### 12.1 Đã làm

| Hạng mục | Sản phẩm |
| --- | --- |
| Ứng dụng `frontend/` | Một ứng dụng React 19 + TypeScript 7 + Vite 8 + Tailwind CSS 4 + shadcn/ui (kiểu `radix-nova`), chỉ web, tiếng Việt, điện thoại 390px trước rồi máy tính 1280px. Dev ở cổng 5173 (khớp CORS của Gateway); địa chỉ Gateway lấy từ `VITE_API_BASE_URL`; một instance Axios duy nhất. Thêm React Router 8, react-hook-form, zod 4, TanStack Query (đã được sinh viên đồng ý 2026-11-18); chưa có STOMP |
| Nền móng giao diện (giai đoạn A) | `src/styles/theme.css` là nguồn chuẩn giá trị thiết kế (mọi màu, chữ, khoảng cách ở một nơi; không có chế độ tối); `src/lib/status.ts` là nguồn chuẩn nhãn và tông màu trạng thái; thành phần cốt lõi (nút, ô nhập, mật khẩu, thẻ, huy hiệu trạng thái, giá, đếm ngược theo giờ máy chủ, thẻ quán, thẻ món, hộp thoại xác nhận, khung xương, trạng thái lỗi, ảnh có khung dự phòng); trang dev `/dev/thanh-phan` với dữ liệu mẫu có nghĩa, **chỉ có ở bản dev**. Sinh viên đã duyệt ảnh 390px và 1280px (cổng dừng T032) trước khi dựng trang xác thực |
| Trang và khung | `/dang-nhap`, `/dang-ky`, `/dang-ky-doi-tac` (chỉ bước tài khoản), `/` (khách: có lối vào đăng nhập, đăng ký, đăng ký đối tác), `/nha-hang/ho-so`, `/quan-tri/tong-quan` (hai trang giữ chỗ), "không có quyền" (tại chỗ, không có đường riêng), "không tìm thấy", "lỗi bất ngờ"; bốn khung (xác thực, khách hàng, chủ nhà hàng, quản trị) và khung khôi phục phiên |
| Phiên và bảo mật phía giao diện | Access token chỉ trong bộ nhớ; refresh token và bản chụp người dùng (`id`, `email`, `fullName`, `roles`) ở `localStorage` khóa `giaodoan.session.v1`; khôi phục khi khởi động (khung xương, lỗi mạng giữ bản ghi và có "Thử lại"); làm mới **một lần duy nhất** khi nhiều yêu cầu cùng gặp `401 UNAUTHENTICATED`, không lặp vô hạn, `401 INVALID_CREDENTIALS` không bao giờ làm mới; hết phiên về `/dang-nhap` kèm đúng thông báo (hết hạn, khóa); đăng xuất xóa phiên ở máy **trước** rồi gọi `POST /auth/logout` bằng token đã chụp; đồng bộ đăng xuất giữa các tab; chặn trang theo đăng nhập và vai trò (`RequireAuth`, `RequireRole`, `GuestOnly`); địa chỉ quay lại chỉ nhận đường nội bộ và đủ quyền |
| Kiểm thử logic (FR-031) | **16 tệp, 270 test xanh** (Vitest 5 + jsdom + Testing Library, adapter Axios tự viết, không MSW): phiên, làm mới một lần, phân biệt các loại `401`, chặn trang và ma trận 4×3, lược đồ form, địa chỉ quay lại, khóa gửi trùng, ánh xạ lỗi vào ô, trạng thái điều hướng `registered` dưới StrictMode, đăng xuất, đồng bộ tab. `npm run lint` 0 cảnh báo; `npx tsc -b` đạt; `npm run build` đạt (JS 599,20 kB, gzip 191,24 kB, cảnh báo chunk >500 kB) |
| Kiểm tra chất lượng | Quét mã màu: 0 giá trị màu hoặc `dark:` ngoài `theme.css`; quét `dist/`: không có `thanh-phan`, `DevComponentsPage` hay tên quán và món mẫu; không có `console.*`, `atob`, `Date.now` trong mã; FR-026: không có phép tính tiền ngoài `formatMoney` và phần trăm giảm hiển thị |
| Kiểm tay với backend thật (Gateway 8080) | Đủ US1–US7 ở 390px và 1280px; làm access token hết hạn thật (TTL 1 phút, đợi 135 giây, 5 yêu cầu đồng thời → đúng 1 lệnh làm mới); hai trình duyệt cho đăng xuất (phiên thiết bị khác không đổi, `refresh_tokens.revoked_at` đúng); ảnh chụp thật 390px và 1280px (giai đoạn A 28 ảnh, giai đoạn B 75 ảnh) đã mở xem từng ảnh và tự liệt kê điểm chưa tốt |
| Đo tiêu chí | SC-009 (390px và 1280px: không cuộn ngang, vùng bấm ≥44px, chữ ≥14px và ≥12px) đạt, ngoại lệ chỉ ở trang dev. **SC-001: 35,97 giây** (người thử là chính sinh viên, đã quen giao diện, nên là kết quả tham khảo, không phải bằng chứng người lạ; không hỏi ai, không lỗi, không khựng). **SC-002 (đăng nhập tới trang đích): dk.moi2 1,65 giây, dk.doitac1 1,5 giây, admin 1,5 giây** (đạt dưới 3 giây). Chi tiết bảng SC-001…SC-010 ở `giai-doan-b/ghi-chu.md` |
| `npm audit` cuối (2026-11-19) | 4 lỗ hổng **mức vừa**, chuỗi `minimatch` → `@ts-morph/common` → `ts-morph` → `shadcn` (công cụ dev); `npm audit --omit=dev`: **0**. Không áp dụng `npm audit fix --force` (cài `shadcn@1.0.0`, thay đổi phá vỡ). Không có `msw` |
| Backend | **Không đổi** `identity-service`, `api-gateway`, `pom.xml`, Dockerfile, Compose |

### 12.2 Quyết định mới

| Chủ đề | Quyết định |
| --- | --- |
| Nơi lưu token (**ĐM-08 chốt hoàn toàn**, 2026-11-18) | Access token chỉ trong bộ nhớ; refresh token và bản chụp người dùng ở `localStorage` khóa `giaodoan.session.v1` (P3). Mật khẩu không bao giờ lưu |
| P1–P6 (sinh viên duyệt 2026-11-18) | P1: Vitest + Testing Library + jsdom, giả lập HTTP bằng adapter Axios tự viết, không MSW. P2: duyệt bảng token làm bản dựng đầu; mọi giá trị chỉ ở `theme.css`. P3: lưu bản chụp người dùng cạnh refresh token. P4: tên thương hiệu tạm **"Giao Nhanh"** (hằng số `BRAND_NAME`). P5: `shadcn` ở `devDependencies`, chấp nhận gói `cn` 0.5.2, ghi kết quả `npm audit`. P6: huy hiệu `CANCELLED` màu xám |
| Sau `/speckit-analyze` (2026-11-18) | Tài khoản bị khóa khi khôi phục hoặc làm mới → "Tài khoản đã bị khóa"; phiên hết hạn hoặc bị thu hồi → "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại" (US5, FR-020). Đăng xuất về `/`, hoặc `/dang-nhap` nếu đang ở khu cần đăng nhập (US7). Người dùng không có vai trò nào biết: khu mặc định `/`, xem `/` như người đã đăng nhập, vẫn "không có quyền" ở `/nha-hang` và `/quan-tri`. Kế hoạch tổng 106 task |
| Làm rõ (`/speckit-clarify`, 2026-11-18) | Sau đăng ký: thông báo thành công, email điền sẵn qua trạng thái điều hướng (đọc một lần, không lên URL), không tự đăng nhập. Đích của chủ nhà hàng: `/nha-hang/ho-so`. Dữ liệu mẫu trang dev: bộ nhỏ có kiểu (6 quán, 8 món). Đăng nhập sai xóa ô mật khẩu và đưa con trỏ vào đó; đăng ký lỗi giữ mọi ô trừ mật khẩu |
| Chỉnh sau khi duyệt ảnh | Giai đoạn A: tông thành công của thông báo, không làm mờ cả thẻ, ngoại lệ thẻ dài, nút nguy hiểm `#B91C1C`. Giai đoạn B: thông báo "Vì an toàn, bạn nhập lại mật khẩu" (gộp với quy tắc mật khẩu) khi mật khẩu bị xóa sau lỗi theo ô (lỗi mạng hoặc 5xx vẫn giữ mật khẩu); thông báo hết hạn tông thông tin (xanh dương nhạt), "tài khoản bị khóa" giữ đỏ; `scrollbar-gutter: stable` chỉ cho các trang form xác thực; nhãn "Họ và tên chủ quán" ở trang đối tác (trường gửi vẫn `fullName`) |
| Tên thương hiệu và logo (2026-11-22, bước nhỏ ngoài Spec Kit) | Đổi tên tạm **Giao Nhanh** (P4) thành **DishDy**; thêm thành phần `Logo` (hình xe máy + wordmark "Dish"+"Dy", "Dy" màu `--color-logo` `#DF5900`, chỉ ở chữ ≥24px; cỡ `auto` dưới 640px dùng chữ tối) cho mọi khung; favicon **tạm** `frontend/public/favicon.svg`. Nguồn hình xe máy ở `docs/tham-chieu/anh-nguon.md`. Ảnh: `specs/003-giao-dien-xac-thuc/screenshots/thuong-hieu-dishdy/`. |
| Đồng bộ tab | Tab nhận sự kiện `storage` báo bản ghi bị xóa (đăng xuất hoặc hết phiên ở tab khác) chuyển `/dang-nhap` **không kèm `from`** (xử lý như `loggingOut`) để máy dùng chung không đưa người kế tiếp về trang người trước vừa rời. **Đánh đổi:** hết phiên phát hiện ở tab khác thì không quay lại trang đang dở |

### 12.3 Hạn chế đã biết

- Một lần trong lần kiểm đầu (2026-11-18), access token cũ vẫn qua Gateway sau khi đăng xuất (refresh token đã thu hồi trong DB); 9 lần thử lại đều bị từ chối ngay, không thấy độ trễ blacklist. **Chưa kết luận là lỗi thật**; nếu tái hiện thì xem nhật ký identity-service quanh `auth:blacklist` (chi tiết ở `giai-doan-b/ghi-chu.md`).
- Chưa có endpoint nào đòi vai trò theo `role-rules` ở Gateway, nên chưa chứng minh được việc "tự sửa `roles` trong `localStorage` thì yêu cầu thật bị từ chối"; Gateway chỉ dùng claim `roles` của token. `restoreSession` vẫn tin `user` trong `localStorage` (chỉ ảnh hưởng chặn trang ở giao diện).
- Đóng tab ngay lúc lệnh đăng xuất ở nền chưa xong: phiên ở máy đã xóa nhưng thu hồi ở máy chủ có thể không xảy ra (refresh token tự hết hạn sau 7 ngày). Đăng nhập ở tab khác không tự đăng nhập tab đang mở.
- Refresh token ở `localStorage` có thể bị đánh cắp nếu trang có lỗ hổng chèn mã (đồ án chấp nhận).
- Thanh trên của khung khách có nút "Đăng ký" tô cam nên trang "không tìm thấy" và `/` khi chưa đăng nhập có hai nút cam cùng lúc (vi phạm "một hành động chính"); chờ sinh viên quyết.
- JS đóng gói 599,20 kB (cảnh báo chunk >500 kB của Vite); chưa tách chunk. Trên Windows `scrollbar-gutter` chừa 15px ở các trang form khi không có thanh cuộn.
- SC-001 chỉ có một lần đo của chính sinh viên (đã quen giao diện); SC-002 mỗi vai trò chỉ một lần đo (quickstart yêu cầu ba lần); đăng ký hợp lệ (US3, US4) chưa chạy lại sau lần kiểm đầu; thử trên điện thoại thật qua LAN cần thêm nguồn gốc vào `CORS_ALLOWED_ORIGINS` của Gateway.
- Dữ liệu tài khoản thử (`dk.*`, `smoke*`, tài khoản đo SC-001) để lại trong `identity_db`; dọn theo `specs/002-tai-khoan/quickstart.md` mục 5. Mỗi lần đăng ký để lại một dòng `outbox_events`.

### 12.4 Việc kế tiếp

- **T105 (xong 2026-11-19):** sinh viên đồng ý; `docs/frontend-quy-luat-giao-dien.md` đã sửa mục 1, 1.1, 1.2, 2.3, 5.1, 5.2, 6, 9, 11.3 (React Router, react-hook-form + zod, lucide-react đã đồng ý, STOMP chưa; cách lưu token đã chốt; cấu trúc thư mục thật; tham chiếu `theme.css`, `status.ts`, `design-tokens.md`; CANCELLED xám; mục 9 còn 4 điểm; mục 2.3: chủ quán sau đăng nhập vào `/nha-hang/ho-so`). **T106 (xong 2026-11-19):** rà soát cuối: lint, tsc, 270 test, build đạt; không đổi backend; không có tệp bí mật hay thư mục build trong thay đổi chờ commit.
- Các tính năng giao diện sau (trang chủ, quán, giỏ hàng…) đọc `CLAUDE.md` mục 4b rồi dùng `theme.css`, `status.ts` và `design-tokens.md`; client STOMP thêm ở tính năng thông báo; đóng gói frontend vào Nginx ở tuần 11.
- UC09 (quên mật khẩu), UC10 (hồ sơ, đổi mật khẩu) và hồ sơ quán của đối tác là tính năng riêng sau; khi có UC30 thì xem lại đồng bộ phiên khi khóa tài khoản.

## 13. Tính năng 004-nha-hang: đã xong (2026-11-25)

Đặc tả, kế hoạch, hợp đồng và quickstart nằm ở `specs/004-nha-hang/` (kết quả chạy thật ghi ở cuối `tasks.md`; bảng từng kịch bản smoke ở `specs/004-nha-hang/ket-qua-smoke.md`). Hợp đồng HTTP: `specs/004-nha-hang/contracts/restaurant-api.md`; sự kiện: `contracts/restaurant-events.md`; thay đổi Gateway: `contracts/gateway-delta.md`. Phiên bản thư viện đã dùng: `docs/phien-ban-cong-nghe.md` mục 7.

### 13.1 Đã làm

| Hạng mục | Sản phẩm |
| --- | --- |
| `restaurant-service` (module Maven thứ tư) | Cổng 8084, quản trị 8085, gói `vn.giaodoan.restaurant`. Sáu user story: danh sách 12 loại hình (công khai), chủ quán nộp hồ sơ kèm hai giấy tờ, Admin xem hàng chờ và duyệt hoặc từ chối giấy tờ và hồ sơ, chủ quán sửa và gửi lại hồ sơ bị từ chối, quán đã duyệt sửa thông tin, đặt phí giao và bật hoặc tạm ngưng nhận đơn, quán đã duyệt nộp giấy mới và Admin xử lý. Flyway chạy `V1`, `V2` có sẵn (nguồn ở `database/restaurant-service`, Maven chép vào `db/migration` lúc build); **không có `V3`** |
| Sự kiện (Transactional Outbox, chỉ ghi) | `RestaurantApproved` và `RestaurantRejected` ghi vào `outbox_events` (`PENDING`, topic `restaurant-events`) cùng giao dịch với đổi trạng thái. Không có job phát, không có `spring-kafka` |
| Kho tệp giấy tờ | Thư mục `RESTAURANT_DOCUMENTS_DIR` (mặc định `./data/restaurant-documents`, bị `.gitignore`); trong Docker là `/data/restaurant-documents`, gắn volume `restaurant_documents`, thuộc user `app` |
| `api-gateway` | Đường công khai `GET /api/restaurant-service/cuisine-types` (khớp chính xác); route riêng `restaurant-service-upload` cho hai đường tải tệp (`POST /restaurants/me` và `POST /restaurants/me/documents/*`) với `RequestSize` 21MB, đứng trước route chung 1MB; ba luật vai trò trong `role-rules`: `/restaurants/me` và `/restaurants/me/**` chỉ `MERCHANT`, `/admin/**` chỉ `ADMIN`. `restaurant-service` tự kiểm lại vai trò từ `X-User-Roles` |
| Docker | `restaurant-service/Dockerfile`; service `restaurant-service` trong profile `gateway` của `docker-compose.yml` (không publish cổng 8084 và 8085, có volume `restaurant_documents`); biến `RESTAURANT_DB_URL`, `RESTAURANT_DB_PASSWORD`, `RESTAURANT_DOCUMENTS_DIR` trong `.env.example`; một dòng `COPY restaurant-service/pom.xml` thêm vào `Dockerfile` của `api-gateway`, `discovery-server` và `identity-service` |
| Kiểm thử tự động | **1180 test, 0 lỗi, 0 bỏ qua** (`.\mvnw clean test`, 2026-11-25): `discovery-server` 2, `api-gateway` 199 (132 trước 004 cộng 67 mới), `identity-service` 174 (không đổi), `restaurant-service` 805. PostgreSQL 16 thật qua Testcontainers |
| Kịch bản đầu-cuối từ máy host | `scripts/smoke-004.ps1` qua Gateway thật: **299 kịch bản, 299 đạt**, 0 không đạt, 0 không kiểm được (141 giây, thoát mã 0). Phủ cả sáu user story, quyền, tải tệp so SHA-256, bảo mật qua Gateway (header giả, payload JWT bị sửa, sai vai trò, không token), tệp mất khỏi kho, hai `curl.exe` song song duyệt cùng hồ sơ |
| Đo hiệu năng | SC-001 (nộp hồ sơ với hai tệp PDF 5 MiB qua Gateway, ngưỡng dưới 5 giây): 519 ms. SC-010 (`GET /cuisine-types`, ngưỡng dưới 1 giây): 121 ms. SC-002 (một lượt Admin xử lý hồ sơ): đúng 7 lời gọi. Máy phát triển, đo một lần, service đã làm nóng |
| Kiểm tra trong Docker | `docker compose --profile gateway up -d --build`: ba container ứng dụng `healthy`; Eureka có một instance `RESTAURANT-SERVICE` với IP của mạng Docker; nộp hồ sơ hai tệp thật qua Gateway 201; tệp nằm trong volume, thuộc user `app`; tải lại có SHA-256 khớp trước và sau `docker compose restart restaurant-service`; cổng 8084 và 8085 không kết nối được từ máy host (`curl.exe` thoát mã 7). Smoke chạy trong Docker: 296 kịch bản, 259 đạt, 0 không đạt, 37 không kiểm được (kiểm kho tệp và ca tệp mất, vì kho nằm trong volume chứ không phải thư mục của máy host) |
| Tài liệu | `docs/phien-ban-cong-nghe.md` mục 7; `README.md` và chú thích đầu `docker-compose.yml` nhắc `restaurant-service` và cổng 8084, 8085 |

### 13.2 Quyết định mới

| Chủ đề | Quyết định |
| --- | --- |
| D1: kiểm loại tệp và đuôi tệp | Không thêm thư viện: tự kiểm dấu hiệu đầu tệp (`%PDF-`, `FF D8 FF`, 8 byte PNG). Khai báo `Content-Type` và đuôi tệp của người gửi bị bỏ qua, chỉ dùng để từ chối khi mâu thuẫn. Đuôi tên lưu suy ra chỉ từ loại nội dung (`pdf`, `jpg`, `png`); tên gốc chỉ còn ở cột `file_name` đã làm sạch |
| D2: thứ tự ghi tệp và bù trừ | Kiểm hợp lệ trước khi ghi gì (trường chữ và loại hình 400, kích thước mọi tệp 413, loại mọi tệp 400, đã có hồ sơ 409); mỗi tệp ghi vào `<tên>.part` rồi đổi tên nguyên tử thành `<UUID>.<đuôi>`; sau đó mới mở giao dịch DB. Nếu giao dịch lỗi hoặc rollback thì xóa các tệp của lần ghi đó. Tệp của giấy `SUPERSEDED` được giữ lại làm lịch sử |
| D3: route tải tệp ở Gateway | Một route riêng đứng trước route chung, chỉ cho hai đường `POST` tải tệp, `RequestSize` 21MB (hai tệp 10 MiB cộng khoảng 1 MiB biểu mẫu); mọi đường khác của `restaurant-service` giữ 1MB. Service tự giới hạn 10 MiB mỗi tệp |
| D5: mã xử lý lỗi | Chép sang `vn.giaodoan.restaurant.web` và chỉnh (cùng định dạng `code`, `message`, `timestamp`, `traceId` và `errors[]`), không tách module chung vì không được sửa `identity-service` |
| D6: Dockerfile cũ | Thêm đúng một dòng `COPY restaurant-service/pom.xml restaurant-service/` vào `Dockerfile` của **ba** module cũ: `api-gateway`, `discovery-server`, `identity-service` (sinh viên đã duyệt ngoại lệ cho `identity-service`), vì POM cha có thêm module mới. Không đổi gì khác |
| D9: đồng thời, không `V3` | Mọi thao tác chạm giấy tờ hoặc trạng thái hồ sơ khóa dòng `restaurants` (`SELECT ... FOR UPDATE`), cộng `@Version` và `version` do client gửi ở các thao tác sửa. Không thêm chỉ mục duy nhất ở DB; chỉ mục duy nhất một phần là lớp bảo vệ có thể thêm sau |
| D10: nộp hồ sơ | `multipart/form-data` với trường phẳng (`name`, `phone`, `street`, `ward`, `province`, `deliveryFee` tùy chọn, `cuisineIds` lặp lại theo thứ tự ưu tiên, `businessLicense`, `foodSafetyCertificate`) |
| D11: trả tệp giấy tờ | `Content-Disposition: attachment` kèm `X-Content-Type-Options: nosniff`, `Content-Security-Policy: default-src 'none'; sandbox`, `Cache-Control: private, no-store`; `Content-Type` lấy từ loại đã xác định khi lưu |
| D12: tệp mất khỏi kho | 500 `DOCUMENT_FILE_MISSING` với thông báo chung; log ERROR kèm mã giấy tờ, không kèm đường dẫn; không đổi trạng thái giấy. Chủ quán khôi phục bằng cách nộp giấy mới theo luồng bình thường |
| D13: phân quyền hai lớp | Gateway kiểm vai trò sớm bằng `role-rules`; `restaurant-service` kiểm lại từ `X-User-Roles` và chỉ nhận danh tính từ header của Gateway. Chủ quán chỉ thấy quán của mình, giấy của người khác trả 404 giống giấy không tồn tại (không lộ sự tồn tại) |
| D16: sự kiện chỉ ghi | `RestaurantApproved` và `RestaurantRejected` vào outbox (`PENDING`); không phát lên Kafka |
| Giấy hiện hành (FR-014a) | Giấy hiện hành của một loại là giấy `APPROVED` nếu có; nếu không thì giấy duy nhất còn lại ở `PENDING` hoặc `REJECTED`. Mỗi loại tối đa một giấy chờ xem và một giấy hợp lệ (FR-014b); giấy bị thay chuyển `SUPERSEDED` |
| Phí giao tùy chọn | `deliveryFee` tùy chọn khi nộp hồ sơ (bỏ qua là 0) và khi sửa (bỏ qua là giữ nguyên); khoảng hợp lệ 0 đến 1 000 000 đồng |
| Sửa thông tin hồ sơ `REJECTED` | Hồ sơ bị từ chối được sửa thông tin và thay giấy rồi gửi lại; hồ sơ `PENDING` khóa hoàn toàn (FR-025); quán `APPROVED` sửa được thông tin mà vẫn `APPROVED`, không vào lại hàng chờ |
| Sắp hàng chờ theo `created_at` | Hàng chờ hồ sơ của Admin sắp theo thời điểm gửi hồ sơ lần đầu (`created_at` của nhà hàng) rồi theo `id`; hồ sơ gửi lại giữ vị trí theo lần gửi đầu. Hàng chờ giấy mới của quán đã duyệt sắp theo `oldestPendingAt` |

### 13.3 Hạn chế đã biết

- **Chưa có ảnh quán, mô tả và giờ mở cửa:** ba trường này nằm ngoài 004 (cột `logo_url`, `cover_image_url`, `description`, `open_time`, `close_time` của `restaurants` giữ trống), nên trang khách ở 006 chưa hiển thị được quán đầy đủ.
- **Job phát outbox chưa làm:** `RestaurantApproved` và `RestaurantRejected` chỉ được ghi (`PENDING`); không có `@Scheduled`, không có `spring-kafka`. Việc phát dời sang tính năng có notification-service.
- **Hồ sơ `PENDING` khóa hoàn toàn:** nếu Admin từ chối một giấy khi hồ sơ còn `PENDING` thì chủ quán chưa sửa được; phải đợi Admin từ chối cả hồ sơ rồi chủ quán mới thay giấy và gửi lại.
- **`SUPERSEDED` dùng rộng hơn comment của `V1`:** comment của `V1` chỉ nói giấy cũ chuyển `SUPERSEDED` khi Admin duyệt giấy mới; 004 chuyển giấy cũ (giấy chờ hoặc giấy `REJECTED` cùng loại) sang `SUPERSEDED` ngay khi giấy mới được nộp. Không đổi `V1`.
- **Tệp mồ côi nếu tiến trình bị kill giữa lúc ghi:** bù trừ ở D2 chạy trong mã; nếu tiến trình bị dừng đột ngột giữa lúc ghi tệp và ghi DB thì có thể còn tệp (hoặc tệp `.part`) không có bản ghi. Không có job quét dọn.
- **Thân chunked qua Gateway không bị đo:** `RequestSize` của Gateway chỉ đo `Content-Length`; thân chunked đi qua và `restaurant-service` tự chặn (21 MiB toàn yêu cầu, 10 MiB mỗi tệp).
- **Thân quá 21 MiB làm client thấy lỗi kết nối:** khi thân vượt 21 MiB, Tomcat trả 413 rồi đóng kết nối nên một số client thấy lỗi kết nối thay vì 413 (đã đo: `HttpClient` của JDK với thân 22 MiB có `Content-Length` luôn báo lỗi ngắt kết nối). Gateway chặn trước các thân có `Content-Length` vượt giới hạn; không nâng `server.tomcat.max-swallow-size`.
- **Lỗi gắn dữ liệu sai kiểu được báo riêng:** lỗi gắn dữ liệu (ví dụ `deliveryFee=abc`, `cuisineIds=abc`, số vượt 64 bit) được báo riêng theo trường, không gộp với các lỗi chữ khác trong cùng một yêu cầu; sửa lỗi gắn rồi gửi lại mới thấy các lỗi chữ còn lại.
- **Bật hoặc tạm ngưng nhận đơn làm tăng `version`:** khi trạng thái nhận đơn đổi thật sự, `version` của hồ sơ tăng, nên trang sửa thông tin đang mở nhận `409 STALE_VERSION` ở lần lưu kế tiếp và phải mở lại hồ sơ. Gửi lại đúng trạng thái đang có thì `version` không đổi.
- **Chờ khóa dòng không có thời hạn:** mã không đặt thời hạn chờ khóa (không có `lock_timeout` hay gợi ý thời hạn cho `SELECT ... FOR UPDATE`; mặc định của PostgreSQL là chờ vô hạn). Một giao dịch giữ khóa dòng quán quá lâu làm các thao tác khác trên cùng quán chờ theo.
- **Bất biến giấy hiện hành (FR-014b) chỉ do mã bảo đảm:** `V1` không có chỉ mục duy nhất cho "mỗi loại một giấy chờ và một giấy hợp lệ" và PostgreSQL chạy ở mức READ COMMITTED, nên bất biến chỉ được giữ nhờ khóa dòng `restaurants` ở đầu mỗi thao tác ghi. Muốn bảo đảm ở DB thì cần `V3` (chỉ mục duy nhất một phần), chưa làm vì spec chốt không cần `V3`.
- **`response-timeout` 10 giây của Gateway chưa tinh chỉnh:** smoke đo hai tệp 5 MiB chỉ mất 519 ms nên chưa cần đổi; hai tệp 10 MiB (mức tối đa) chưa được đo.
- **Mức bằng chứng cho kiểm thử đồng thời không đều nhau:**
  - `ConcurrentUploadTest`: chỉ kịch bản (1) (hai lần nộp cùng loại cho quán đã duyệt) được chứng minh bằng đột biến bỏ khóa: đổi `findByOwnerIdForUpdate` thành `findByOwnerId` làm kịch bản đỏ ngay ở vòng 1. Kịch bản (2) (nộp giấy đồng thời với Admin duyệt giấy chờ) chưa bị đột biến đó bắt trong 20 vòng vì cửa sổ cạnh tranh hẹp; kịch bản (3) (hai loại khác nhau) không phải phép thử khóa.
  - `ConcurrentReviewTest`: đột biến đổi `findByIdForUpdate` thành `findById` làm 7 trong 8 kịch bản đỏ. Kịch bản "duyệt giấy khi hồ sơ đang được duyệt" không bị đột biến bắt, vì nó kiểm bất biến sau mọi thứ tự xen kẽ hợp lệ chứ không kiểm khóa.
  - Phép thử hai `curl.exe` song song ở smoke chỉ là **kiểm nhanh một lần**: hai tiến trình khởi động cách nhau khoảng 36 ms nên có thể không chồng nhau thật; không phải bằng chứng đồng thời. Bằng chứng kỹ nằm ở `ConcurrentReviewTest`.
- **Log lỗi cơ sở dữ liệu bị tắt có chủ đích ở `restaurant-service`:** thông báo lỗi gốc của PostgreSQL chứa nội dung dòng bị từ chối (`Failing row contains ...`: số điện thoại, địa chỉ, tên tệp gốc), nên logger `org.hibernate.orm.jdbc.error` đặt `OFF` và `ExceptionHandlerExceptionResolver` ghim `INFO`. Lỗi 500 chỉ ghi tên lớp ngoại lệ, tên lớp nguyên nhân gốc và vị trí khung đầu của stack, không có stack trace đầy đủ; đánh đổi là khó chẩn đoán hơn. **`identity-service` và các service khác chưa được kiểm** và có thể vẫn ghi chi tiết dòng bị từ chối của PostgreSQL ở mức WARN hoặc ERROR; việc này ngoài phạm vi 004, cần xử lý riêng.
- **Một lần `409 STALE_VERSION` ngắt quãng chưa xác định nguyên nhân:** trong lúc làm smoke có một lần ở vòng 2 của kịch bản gửi lại bị `409 STALE_VERSION`; nguyên nhân chưa xác định, không tái hiện được qua hơn mười lần chạy sau đó (kể cả sáu lần liên tiếp sau khi làm cứng script). Script đã được làm cứng (kiểm mã HTTP khi đọc `version`, ghi `version` đã gửi và `version` trong DB ngay sau) để chẩn đoán nếu tái diễn.
- **`503` từ Gateway sau khi khởi động lại `restaurant-service` trong Docker:** khoảng 40 đến 60 giây sau `docker compose restart restaurant-service`, Gateway trả `503` dù container đã `healthy` (Eureka báo `DOWN` rồi `UP`, Gateway làm mới danh sách instance chậm hơn). Có vẻ là độ trễ làm mới của Eureka và Gateway; chưa đo riêng. Tệp trong volume không bị ảnh hưởng.
- **`docker compose stop` làm container thoát mã 137:** cả ba container ứng dụng (`api-gateway`, `identity-service`, `restaurant-service`) thoát mã 137 (SIGKILL) khi dừng; vì có cả `api-gateway` và `identity-service` (cùng mẫu từ tính năng 001) nên đây là hiện tượng chung chứ không riêng `restaurant-service`. Chưa tìm nguyên nhân.
- **Dữ liệu thử của smoke để lại trong `identity_db` và `restaurant_db`:** tài khoản `smoke...` và hồ sơ đã duyệt hoặc từ chối, cùng các sự kiện outbox còn `PENDING` (chưa có job phát). Phải dọn dữ liệu dev trước khi demo hoặc trước khi bật job phát outbox, nếu không các sự kiện thử sẽ bị phát đi.
- **Access token chỉ sống 15 phút:** kịch bản smoke dài nên đoạn cuối (T092) phải đăng nhập lại để lấy token mới.
- **Ba `Dockerfile` cũ bị đổi, không chỉ một:** D6 ghi ba `Dockerfile` (`api-gateway`, `discovery-server`, `identity-service`), mỗi tệp đúng một dòng `COPY restaurant-service/pom.xml`; tài liệu nhắc riêng ngoại lệ ở `identity-service` vì mô tả đầu vào cấm sửa thư mục đó. Cần chép một dòng tương ứng mỗi khi POM cha thêm module mới.
- **Eureka: `instanceId` chứa tên máy khi chạy trên máy host:** `ipAddr` và `hostName` là địa chỉ IP (`prefer-ip-address`, FR-045), nhưng `instanceId` có dạng `<tên máy>.<miền>:restaurant-service:8084`. Đó là định danh nội bộ của Eureka, không phải địa chỉ gọi.
- **Gọi thẳng service với sai kiểu nội dung có thể ra `415` thay vì `403`:** khi gọi thẳng `restaurant-service` (không qua Gateway) tới đúng đường `POST /restaurants/me` hoặc `POST /restaurants/me/documents/{docType}` nhưng sai kiểu nội dung (không phải `multipart/form-data`), từ người không phải `MERCHANT`, có thể nhận `415` thay vì `403`, vì điều kiện `consumes` của đường được kiểm khi chọn hàm xử lý, trước `RoleInterceptor`. Suy ra từ mã, **chưa chạy thử**. Qua Gateway thì không xảy ra vì Gateway chặn vai trò trước.

### 13.4 Việc kế tiếp

- Ảnh quán, mô tả quán, giờ mở cửa: **không làm ở 005** (spec C1), chưa chốt làm ở đâu.
- Job phát outbox lên Kafka khi có notification-service.
- Kiểm `identity-service` và các service khác về log lỗi PostgreSQL chứa nội dung dòng bị từ chối (xem hạn chế ở 13.3).
- Trước khi demo: dọn dữ liệu thử của smoke, đổi mật khẩu dev của 6 role và mật khẩu Admin seed.

## 14. Tính năng 005-thuc-don: đã xong (2026-12-01)

Đặc tả, kế hoạch, hợp đồng và quickstart nằm ở `specs/005-thuc-don/`. Hợp đồng HTTP: `contracts/menu-api.md`, `contracts/admin-dish-api.md`, `contracts/dish-image.md`; sự kiện: `contracts/restaurant-events.md`; thay đổi Gateway: `contracts/gateway-delta.md`. Bảng từng kịch bản smoke: `ket-qua-smoke.md` (máy host) và `ket-qua-smoke-docker.md` (Docker). Phiên bản thư viện: `docs/phien-ban-cong-nghe.md` mục 8. Còn lại: sinh viên duyệt và chạy `/speckit-converge`.

### 14.1 Đã làm

| Hạng mục | Sản phẩm |
| --- | --- |
| `restaurant-service` | Gói mới `vn.giaodoan.restaurant.menu`. Cả sáu user story, kể cả US6 (không cắt Phase 8): chủ quán thêm món kèm ảnh và xem món; Admin xem hàng chờ, chi tiết, duyệt, từ chối; chủ quán sửa và gửi lại, đổi danh mục; đổi giá, còn/hết món, xóa mềm; quản lý danh mục (tạo, đổi tên, sắp xếp, xóa); Admin gỡ món đã duyệt và liệt kê món theo quán. 22 đường HTTP (14 của chủ quán, 7 của Admin, 1 ảnh công khai) |
| Cấu trúc bảng | `V3__menu_categories_ci_and_dish_submission.sql`: chỉ mục duy nhất `uq_menu_categories_name_ci (restaurant_id, lower(name))`; cột `dishes.submitted_at`, `dishes.resubmitted`; thay `idx_dishes_pending` bằng `idx_dishes_pending_queue (submitted_at, id)`. `V1`, `V2` không sửa. `dish_documents` giữ trống |
| Kho ảnh món | `FileStore` (lớp cơ sở tách từ `DocumentStorage`) và `DishImageStorage`; thư mục `RESTAURANT_IMAGES_DIR` (mặc định `./data/restaurant-images`), trong Docker là `/data/restaurant-images`, volume `restaurant_images`, thuộc user `app`; JPEG hoặc PNG theo nội dung, tối đa 5 MiB |
| Sự kiện (Transactional Outbox, chỉ ghi) | `DishApproved`, `DishRejected` vào `outbox_events` (`aggregate_type = Dish`, `PENDING`, topic `restaurant-events`) cùng giao dịch với đổi trạng thái; không job phát, không `spring-kafka` |
| `api-gateway` | Đường công khai `/api/restaurant-service/dishes/{dishId:[0-9]+}/image`; route `restaurant-service-dish-upload` (`POST,PUT`, 6MB, có giới hạn tần suất) và `restaurant-service-dish-image` (không giới hạn tần suất); luật vai trò không đổi; chỉ đổi cấu hình và thêm test, không đổi mã Java |
| Docker | `restaurant-service/Dockerfile` tạo thư mục ảnh thuộc user `app`; `docker-compose.yml` thêm volume `restaurant_images` và biến `RESTAURANT_IMAGES_DIR` |
| Kiểm thử tự động | `.\mvnw test`, 2026-12-01: **2046 test, 0 lỗi, 0 bỏ qua**: `discovery-server` 2, `api-gateway` 300 (199 trước 005), `identity-service` 174 (không đổi), `restaurant-service` 1570 (805 trước 005). PostgreSQL 16 thật qua Testcontainers |
| Smoke từ máy host (2026-11-30) | `scripts/smoke-005.ps1` qua Gateway thật: **356 kịch bản, 356 đạt**, 0 không đạt, 0 không kiểm được (177 giây, mã thoát 0). Lượt đầu 353/355: hai ca trượt do lỗi của script (PowerShell 5.1 làm mất dấu nháy kép trong header), không do mã |
| Smoke chế độ Docker (2026-12-01) | **353 kịch bản, 343 đạt, 0 không đạt, 10 không kiểm được** (181 giây). 7 ca kho tệp được kiểm thay bằng đối chiếu volume với database (49/49 tệp, 0 mồ côi, 0 thiếu, 0 `.part`, 6/6 tệp của món xóa mềm) và `ls`, `sha256sum` trước sau một lần thêm món; **3 ca tệp mất chưa được kiểm ở chế độ Docker** (đã đạt ở máy host). Ảnh còn nguyên byte sau `docker compose restart restaurant-service` |
| Đo hiệu năng | SC-001 (thêm món kèm ảnh 5 MiB, ngưỡng 5 giây): 0,229; 0,211; 0,166 giây (máy host), 0,183; 0,163; 0,184 giây (Docker). SC-002: đúng 3 lời gọi từ hàng chờ tới quyết định. Máy phát triển, `localhost` |

### 14.2 Quyết định mới

Chi tiết và phương án đã loại ở `specs/005-thuc-don/research.md`. **Bốn quyết định sinh viên đã duyệt riêng: D21, D22 điểm 4, D25, D32**; D19 đến D36 còn lại theo plan.

| Chủ đề | Quyết định |
| --- | --- |
| D19: tên danh mục | Chỉ mục duy nhất `(restaurant_id, lower(name))` ở `V3`; mã chuẩn hóa NFC trước khi so và lưu. `lower()` đúng với tiếng Việt trên PostgreSQL 16.15 locale `en_US.utf8`; `CategoryNameCaseInsensitiveDbTest` giữ điều này |
| D20: món mới hay sửa lại | Cột `resubmitted`; không bao giờ về `false` |
| **D21 (đã duyệt): thời điểm gửi** | Cột riêng `submitted_at`, không dùng `updated_at` (tính năng đánh giá sau này sẽ đổi `updated_at`); chỉ tạo món và gửi lại ghi cột này |
| `V3` thay chỉ mục của `V1` | `idx_dishes_pending (updated_at)` **đã được `V3` thay** bằng `idx_dishes_pending_queue (submitted_at, id)`; `docs/thiet-ke-csdl.md` và `docs/ma-sql-tao-database.md` giữ mô tả gốc của `V1` kèm chú thích |
| D22: Gateway | Luật vai trò không đổi; route tải ảnh 6MB; đường ảnh công khai theo mẫu một món. **Điểm 4 (đã duyệt, phương án A):** route ảnh công khai không có `RequestRateLimiter` |
| D23: Admin lấy mã quán | Không thêm đường liệt kê mọi quán (xem 14.3) |
| D24: bộ nhớ đệm ảnh | Công khai `public, max-age=60` kèm `ETag` bằng khóa tệp; đường có đăng nhập `private, no-cache` |
| **D25 (đã duyệt): kho ảnh** | Kho và volume riêng, tách `FileStore`; tự kiểm dấu hiệu đầu tệp JPEG và PNG, không thêm thư viện; sửa ảnh thì xóa tệp cũ sau khi commit |
| D26: sự kiện | `DishApproved`, `DishRejected`; khóa message là mã món; gỡ món không ghi sự kiện |
| D27: phân trang ổn định | Danh sách món theo `id` tăng dần; hàng chờ theo `submitted_at`, `id` |
| D28: mã lỗi | Mã mới: `DISH_NOT_FOUND`, `CATEGORY_NOT_FOUND`, `DISH_LOCKED`, `DISH_REMOVED`, `DISH_STATE_INVALID`, `CATEGORY_NAME_TAKEN`, `CATEGORY_LIST_CHANGED`, `IMAGE_FILE_MISSING`; còn lại dùng mã của 004 |
| D29: hình dạng API | Thêm và sửa món bằng `multipart/form-data`; giá, danh mục, còn/hết là ba `PUT` JSON riêng; phản hồi không chứa URL ảnh |
| D30: đồng thời | Khóa dòng món trước khi đọc trạng thái, cộng `@Version`; ghi danh mục khóa dòng `restaurants`; thứ tự khóa: nhà hàng, danh mục, món |
| D31: chuẩn hóa nhập | Cắt khoảng trắng; tên danh mục NFC; giá 1 đến 10 000 000 đồng (trần chỉ ở mã, `V1` chỉ `CHECK > 0`) |
| **D32 (đã duyệt): không đổi gì** | Gửi giá trị y hệt (không ảnh mới) trả `200`, không đổi trạng thái, không tăng `version`; muốn gửi lại món bị từ chối phải đổi ít nhất một trường |
| D33 đến D36 | Phân trang mặc định 20, tối đa 100; test với PostgreSQL và Tomcat thật; smoke theo mẫu 004; cập nhật tài liệu khi xong |
| Chốt khi thực hiện: `version` trước trạng thái | Lần ghi mang `version` cũ nhận `409 STALE_VERSION` trước khi xét trạng thái, kể cả sau khi Admin vừa gỡ món; mở lại món rồi sửa mới nhận `409 DISH_REMOVED` |
| Chốt khi thực hiện: `categoryId` vắng | Ở đường đổi danh mục, `categoryId` `null` hoặc vắng đều là bỏ danh mục; frontend nên luôn gửi tường minh (`contracts/menu-api.md` mục 6) |
| Chốt khi thực hiện: xóa món lúc Admin xử lý | Theo FR-025: xóa mềm của chủ quán luôn thành công; Admin hoặc quyết định được trước đó (vẫn ghi sự kiện) hoặc nhận `404 DISH_NOT_FOUND` |
| Chốt khi thực hiện: `restaurantId` không phải số | Đường liệt kê món theo quán trả `404 RESTAURANT_NOT_FOUND` |
| Tách lớp ghi món | `MerchantDishService` điều phối (kiểm tra, ghi tệp ngoài giao dịch, đường đọc), `DishWriter` chỉ giữ giao dịch hẹp, theo mẫu `DocumentUploadService` và `DocumentUploadWriter` của 004 |

### 14.3 Hạn chế đã biết

- **005 không ghi sự kiện nào khi món bị xóa mềm hay bị gỡ.** `DishRemoved` chưa chốt (ĐM-03, mục Could). flashsale-service và order-service sau này **phải kiểm lại món còn tồn tại (chưa xóa mềm) và còn `APPROVED` ở thời điểm đăng ký và thời điểm bán**, không chỉ dựa vào `DishApproved` đã nhận. 005 chưa có đường đọc nào cho service khác kiểm việc này; phải thêm khi làm hai service đó.
- **`DishApproved` có thể nói về món đã biến mất:** Admin duyệt rồi chủ quán xóa món thì sự kiện đã ghi vào `outbox_events` (đang `PENDING`) vẫn còn và sẽ được phát khi có job, không có sự kiện nào theo sau báo việc xóa.
- **Chủ quán không được báo khi món bị gỡ:** chỉ thấy trạng thái và lý do khi mở danh sách món; flashsale-service chưa tự gỡ món khỏi phiên (Admin gỡ thủ công, UC35.3).
- **Admin không có đường liệt kê mọi quán (D23):** đường liệt kê món theo quán (`GET /admin/restaurants/{restaurantId}/dishes`) cần biết mã quán; Admin lấy mã từ hàng chờ món, chi tiết món, hai hàng chờ của 004 hoặc người khác báo. 006 dự kiến có danh sách quán công khai (chỉ quán cho khách xem).
- **Cache thực đơn chưa làm** (UC24 bước 8, UC32 bước 5, cùng việc xóa cache ở UC23 bước 4): chuyển sang 006.
- **Giấy tờ của món (UC24.5) hoãn:** Admin duyệt món chỉ dựa trên thông tin và ảnh.
- **`display_order SMALLINT` có trần 32 767**, không kiểm thêm.
- **Phân trang theo vị trí có thể sót dòng (D27)** khi một dòng rời danh sách lúc đang chuyển trang; ở hàng chờ nên mở lại trang 0 sau mỗi quyết định.
- **Ảnh chỉ kiểm đầu tệp** (tệp đầu đúng, thân hỏng vẫn qua). Ảnh công khai không bị giới hạn tần suất ở Gateway; trình duyệt có thể còn giữ ảnh tối đa 60 giây sau khi món bị gỡ, sửa hoặc xóa.
- **Tệp thừa trên đĩa:** món xóa mềm giữ ảnh; tiến trình bị dừng giữa lúc ghi có thể để lại tệp hoặc `.part`; xóa ảnh cũ lỗi thì ghi log lỗi, không làm hỏng thao tác. Không có job quét dọn.
- **Bằng chứng đồng thời** chắc nằm ở các ca xếp hàng chủ định (một kết nối giữ khóa dòng); vòng đua tự do không bắt được mọi đột biến. Ca "hai Admin" của smoke dùng hai yêu cầu song song của cùng một tài khoản.
- **Dữ liệu thử của smoke 005 còn trong database (đếm ngày 2026-12-01):** 37 tài khoản `smoke5*@example.com` (mã 199 đến 235) trong `identity_db`; 25 hồ sơ quán thử (mã 107 đến 131) kèm 36 danh mục, 50 dòng giấy tờ, 25 sự kiện nhà hàng (`PENDING`) trong `restaurant_db` (gồm lượt smoke chạy lại sau `/speckit-converge`). Tệp giấy tờ của quán 107 đến 118 ở `data\restaurant-documents` trên máy host, của quán 119 đến 131 ở volume `restaurant_documents`. Món, sự kiện món và ảnh món thử đã xóa. **Phải dọn trước demo và trước khi làm 006** (danh sách quán công khai sẽ lẫn quán thử), và trước khi bật job phát outbox. Cùng database còn 106 hồ sơ cũ hơn 005, trong đó 104 là quán thử `Smoke4` của 004 (mục 13.3), cũng cần dọn.

### 14.4 Việc kế tiếp

- 006: xóa cache thực đơn khi thêm, sửa, đổi giá, còn/hết, xóa, duyệt hoặc gỡ món (spec C10), cùng lúc có cache đọc thực đơn.
- Giấy tờ của món (UC24.5).
- **Việc treo:** ảnh quán, mô tả quán, giờ mở cửa (spec C1): không làm ở 005, chưa chốt làm ở đâu.
- Job phát outbox lên Kafka (dọn dữ liệu thử trước); quyết định `DishRemoved` (ĐM-03) trước khi làm flash sale.
- Đường để service khác kiểm trạng thái món; đường cho Admin liệt kê mọi quán.
- Dọn dữ liệu thử của smoke (14.3) và đổi mật khẩu dev trước khi demo.

## 15. Dữ liệu mẫu cho môi trường dev (2026-12-01)

Mục này thay tình trạng "dữ liệu thử còn trong database" ở gạch đầu dòng cuối mục 14.3 và việc "dọn dữ liệu thử" ở mục 14.4. Việc đổi mật khẩu dev trước khi demo vẫn còn.

### 15.1 Đã dọn

`scripts/clean-test-data.ps1 -Apply` (đã sao lưu hai database vào `data/backup/` trước khi xóa):

| Database | Bảng: trước → sau |
| --- | --- |
| `identity_db` | `users` 205 → 4; `user_roles` 205 → 4; `refresh_tokens` 818 → 147; `outbox_events` 204 → 3 |
| `restaurant_db` | `restaurants` 131 → 0; `restaurant_cuisines` 205 → 0; `restaurant_documents` 358 → 0; `menu_categories` 36 → 0; `outbox_events` 194 → 0 |

Tệp giấy tờ ở máy host 308 → 0; ở volume 44 → 2. Hai tệp còn sót là do lỗi BOM và `\r` ở mục 15.4, đã sửa trong script. Sau khi tạo dữ liệu mẫu, volume không còn tệp mồ côi (xem 15.2).

### 15.2 Số liệu sau khi tạo dữ liệu mẫu

| Đối tượng | Số liệu |
| --- | --- |
| Tài khoản (`identity_db`) | 16: Admin seed, 3 tài khoản cũ được giữ, 12 chủ quán `mau.quan01` đến `mau.quan12@example.com` |
| Quán | 12 (mã 144 đến 155 sau lần dựng lại ở 15.3; mã đổi sau mỗi lần dựng lại): 10 `APPROVED`/`OPEN`, 1 `APPROVED`/`PAUSED` (quán 11), 1 `PENDING`/`PAUSED` (quán 12) |
| Loại hình, giấy tờ, danh mục | 15 dòng `restaurant_cuisines`, 24 giấy tờ, 33 danh mục |
| Món | 116 dòng: 100 `APPROVED`, 13 `PENDING`, 1 `REJECTED`, 1 `REMOVED` và 1 món đã xóa mềm (quán 6, trạng thái `PENDING`) |
| Sự kiện outbox | `restaurant_db` 113, `identity_db` 15 |
| Tệp trong volume | 116 ảnh món (đều là ảnh giữ chỗ), 24 giấy tờ; chạy xem thử script dọn: 0 tệp mồ côi, 0 tệp thiếu |

Các ca biên (a) đến (i) ghi ở đầu `scripts/seed-sample-data.ps1` đã kiểm qua API Admin và API chủ quán, đều đạt. Ảnh công khai của một món đã duyệt trả `200`, `image/jpeg`; của món chờ duyệt và món đã xóa mềm trả `404`. Chạy script tạo dữ liệu thêm một lần sau khi đã đủ: số dòng và mã băm nội dung các bảng quán, món, danh mục, giấy tờ, loại hình, outbox không đổi, số tệp không đổi, quán 6 vẫn đúng 1 món xóa mềm. Ở các bảng đã so, chỉ mã băm của `users` đổi, khớp với việc đăng nhập cập nhật `last_login_at`.

### 15.3 Hai script và cách chạy lại

Điều kiện: container PostgreSQL chạy; riêng script tạo dữ liệu cần thêm `api-gateway`, `identity-service`, `restaurant-service`.

```powershell
# Tạo dữ liệu mẫu (chạy lại được; phần đã có được bỏ qua)
$env:SEED_PASSWORD = '<mật khẩu chủ quán mẫu, dùng lại đúng giá trị của lần trước>'
$env:SMOKE_ADMIN_PASSWORD = '<mật khẩu Admin>'
.\scripts\seed-sample-data.ps1 -WhatIf     # chỉ xem kế hoạch
.\scripts\seed-sample-data.ps1

# Dọn dữ liệu thử, giữ dữ liệu mẫu mau.*
.\scripts\clean-test-data.ps1              # xem thử, không xóa
.\scripts\clean-test-data.ps1 -Apply       # sao lưu rồi xóa

# Dựng lại dữ liệu mẫu từ đầu: -IncludeSample xóa cả tài khoản mau.* và dữ liệu của chúng
.\scripts\clean-test-data.ps1 -IncludeSample
.\scripts\clean-test-data.ps1 -Apply -IncludeSample
.\scripts\seed-sample-data.ps1
```

**Trạng thái chuỗi dựng lại: đã chạy thật ngày hôm nay (2026-12-01), đạt.** `clean-test-data.ps1 -IncludeSample -Apply`: hai bản sao lưu qua ba kiểm tra (tệp tồn tại, lớn hơn 0 byte, đọc được bằng `pg_restore --list`); xóa 12 tài khoản, 12 quán, 33 danh mục, 116 món, 140 tệp trong volume; giữ 4 tài khoản. `seed-sample-data.ps1` từ trạng thái không còn dữ liệu mẫu: mã thoát 0, 220 giây, số liệu trùng bảng ở 15.2, các ca (a) đến (i) đạt, ảnh công khai của món đã duyệt trả `200`, volume 0 tệp mồ côi và 0 tệp thiếu. Bản sao lưu trong `data/backup/` chứa dữ liệu tài khoản: `.gitignore` đã bỏ qua `data/`, không được commit.

### 15.4 Lưu ý

- **Mỗi lần chạy smoke sau này lại để lại dữ liệu thử mới**, nên phải chạy lại `clean-test-data.ps1` (trước demo, trước khi làm 006 và trước khi bật job phát outbox).
- **PowerShell 5.1 chèn BOM vào đầu và `\r` vào cuối luồng đẩy qua stdin.** Khi đẩy danh sách tên tệp vào container, tên đầu và tên cuối bị hỏng. Script dọn lọc đúng mẫu `<UUID>.<đuôi>` bằng `grep -o` rồi kiểm lại tệp đã xóa.
- **PowerShell 5.1 ném `Argument types do not match` khi bọc `@(...)` quanh `List[object]`.** Dùng `.ToArray()`. Hàm trả mảng bằng `return ,$list.ToArray()` thì nơi gọi không được bọc thêm `@(...)`, nếu không sẽ thành mảng lồng mảng.

## 16. Tính năng 006-khach-xem-quan: đã xong (2026-12-04)

Đặc tả, kế hoạch, hợp đồng và quickstart nằm ở `specs/006-khach-xem-quan/`. Hợp đồng HTTP công khai: `contracts/public-api.md`; thay đổi Gateway: `contracts/gateway-delta.md` (đã chép vào `specs/001-nen-tang-he-thong/contracts/gateway-http.md` mục 2 và 5). Bảng điểm xóa đệm W01–W17: `data-model.md` mục 4. Bảng từng kịch bản smoke: `ket-qua-smoke.md` (máy host, kèm kết quả kiểm tay của script dọn và quickstart) và `ket-qua-smoke-docker.md` (Docker). Phiên bản thư viện: `docs/phien-ban-cong-nghe.md` mục 9. QĐ9 (ảnh quán, mô tả quán, giờ mở cửa): đã chốt hướng, chưa chốt chi tiết (`docs/quyet-dinh-con-treo.md` mục 5). Còn lại: sinh viên duyệt và chạy `/speckit-converge`.

### 16.1 Đã làm

| Hạng mục | Sản phẩm |
| --- | --- |
| `restaurant-service`, đường công khai | Gói mới `vn.giaodoan.restaurant.publicview`. Bốn đường `GET`, không cần đăng nhập: `/restaurants` (danh sách quán đã duyệt; `q`, `cuisine`, `minPrice`, `maxPrice`, `page`, `size`), `/dishes` (tìm món, `q` bắt buộc), `/restaurants/{id}` (chi tiết quán), `/restaurants/{id}/menu` (thực đơn theo danh mục, món không danh mục ở nhóm cuối). Đọc bằng `NamedParameterJdbcTemplate`; phản hồi không có số điện thoại, đường ảnh, giờ mở cửa hay trường nội bộ. Lỗi theo định dạng chuẩn, gom theo thứ tự `q`, `cuisine`, `minPrice`, `maxPrice`, `page`, `size` |
| `restaurant-service`, đệm | Gói mới `vn.giaodoan.restaurant.cache`. Cache-Aside với `restaurant:detail::{id}`, `restaurant:menu::{id}` (10 phút) và `cuisine-types::all` (24 giờ). Giá trị là phong bì `{"v":1,"data":...}`. Số thế hệ `restaurant:gen::{id}` (không thời gian sống): ghi thì tăng số thế hệ rồi xóa bản đệm trong một script Lua sau khi commit; đọc thì lấy số thế hệ trước khi đọc database và chỉ nạp khi số này không đổi (script Lua). Redis lỗi hoặc quá 500 ms thì đọc database, bỏ bước nạp, một `WARN` |
| Xóa đệm ở 004 và 005 | 15 lời gọi `invalidateAfterCommit` cho 17 thao tác ghi W01–W17 (W13–W15 dùng chung một hàm quyết định), gắn sau mọi nhánh trả sớm "không đổi gì". Không đổi quy tắc, phản hồi, mã lỗi hay giao dịch của 004, 005 |
| Cấu trúc bảng | Không có `V4`; `V1` đến `V3` không sửa. Tìm kiếm dùng `search_text` và `fn_search_text` có sẵn (khóa so sánh do database tính) |
| `api-gateway` | Bốn mẫu mới trong `app.gateway.public-paths` (cả `application.yml` và `application-test.yml`), `{id}` chỉ nhận chữ số. Luật vai trò, route và giới hạn tần suất không đổi; chỉ đổi cấu hình và thêm test, không đổi mã Java |
| Thư viện, Docker | Thêm đúng `spring-boot-starter-data-redis` (Lettuce 7.5.2.RELEASE, `REJECT_COMMANDS`). Kiểm sức khỏe Redis của `restaurant-service` tắt (container không thành `unhealthy` khi Redis dừng). Compose: `restaurant-service` có `REDIS_HOST`, `REDIS_PORT` và chờ `redis` |
| Script | `scripts/smoke-006.ps1` (mới: `-IncludeRedisDown`, `-ServiceUrl`, đo SC-002); `scripts/clean-test-data.ps1` thêm `-RedisContainer` và xóa khóa chi tiết, thực đơn, loại hình (không xóa `restaurant:gen::*`, `auth:*`, `request_rate_limiter.*`, không `FLUSHDB`) |
| Kiểm thử tự động | `.\mvnw test`, 2026-12-04: **2516 test, 0 lỗi, 0 bỏ qua** (11 phút 59 giây): `discovery-server` 2, `api-gateway` 358 (300 trước 006), `identity-service` 174 (không đổi), `restaurant-service` 1982 (1570 trước 006). PostgreSQL 16 và Redis 8 thật qua Testcontainers. Kiểm đột biến sau mỗi Phase theo bảng ở `plan.md` (kể cả 15 lần bỏ từng lời gọi xóa đệm): mọi đột biến làm test đỏ; mã băm trước và sau ghi ở `tasks.md` |
| Smoke từ máy host (2026-12-04) | `scripts/smoke-006.ps1 -IncludeRedisDown` qua Gateway thật, lượt 5 (lượt cuối, sau khi sửa kỳ vọng ca `%ZZ`): **188 kịch bản, 187 đạt, 0 không đạt, 1 không kiểm được** (ảnh món mẫu, xem 16.3), 200 giây, mã thoát 0. 17 thao tác W01–W17 qua Gateway: đệm bị xóa ngay sau khi ghi, số thế hệ tăng đúng 1, đọc lại thấy thay đổi. Lượt 1 đến 4 hỏng hoặc có kỳ vọng cũ do lỗi của script, không do mã; trong lượt 3 Redis dev bị dừng khoảng 2 phút ngoài ý muốn, đã bật lại (`ket-qua-smoke.md`, mục "Lưu ý"). Kiểm tay script dọn (T138) và quickstart (T147) đạt, ghi cuối cùng tệp. **Lượt 6 (lượt cuối, Phase 10, không `-IncludeRedisDown`): 226 kịch bản, 225 đạt, 0 không đạt, 1 không kiểm được** (ảnh món mẫu), 257 giây; thêm 39 khẳng định SC-003 trên dữ liệu mẫu (T157): quán mẫu ẩn 155 và 16 món mẫu ẩn không lộ ở danh sách, tìm kiếm, lọc giá, chi tiết hay thực đơn. Lượt 5 giữ làm bằng chứng cho khối Redis dừng |
| Smoke chế độ Docker (2026-12-04) | **188 kịch bản, 187 đạt, 0 không đạt, 1 không kiểm được** (ghi gọi thẳng cổng 8084, không publish ở Docker; ca này đạt ở máy host), 198 giây, mã thoát 0. Ảnh món mẫu đạt `200`. Redis dừng khoảng 6 giây: đọc công khai `200`, đường cần đăng nhập `503`; container `restaurant-service` giữ `healthy`, healthcheck chạy đúng lúc Redis dừng trả `exit=0` |
| Đo hiệu năng (SC-002, D57) | `curl.exe` qua Gateway, làm nóng 1 lượt, đo 20 lượt mỗi loại, ngưỡng là **lượt lớn nhất** dưới 1,0 giây. **Số đo mới nhất: lượt 6, chế độ máy host** (giây, lượt lớn nhất): danh sách 0,042; lọc loại hình 0,044; lọc khoảng giá 0,068; tìm quán 0,040; kết hợp bộ lọc 0,099; tìm món 0,038; quán thử: chi tiết trúng đệm 0,029, trượt 0,042, thực đơn trúng 0,039, trượt 0,046; quán mẫu "Phở Bát Đá Ông Tư": chi tiết trúng 0,038, trượt 0,054, thực đơn trúng 0,044, trượt 0,163. Mọi loại đạt. Chế độ Docker (T146, 7 loại đầu): lượt lớn nhất 0,043 đến 0,056 giây. Khi Redis dừng (chỉ đọc database): mỗi lượt đọc công khai chậm thêm khoảng 0,5 giây (máy host, lượt 5: danh sách 0,555, chi tiết 0,596, thực đơn 0,551, tìm món 0,574 giây, ghi đổi giá gọi thẳng service 0,025 giây; Docker: 0,626, 0,562, 0,596, 0,595 giây). Máy phát triển, `localhost`, dữ liệu mẫu |

### 16.2 Quyết định mới

Chi tiết và phương án đã loại ở `specs/006-khach-xem-quan/research.md` và bảng quyết định của `plan.md`. Sinh viên duyệt D37 đến D61 ngày 2026-12-01; **D46 chọn B**. Điểm spec đã làm rõ: `spec.md` mục Clarifications (C1 đến C21, G1 đến G5).

| Chủ đề | Quyết định |
| --- | --- |
| Phạm vi (C1, C19, QĐ9) | Không ảnh quán, mô tả quán, giờ mở cửa, số điện thoại quán; phản hồi công khai chỉ được thêm trường về sau (thêm vào bản đệm thì tăng `v`) |
| Danh sách quán (C2, C3, G1) | Quán `APPROVED` kể cả chưa có món duyệt; đang mở trước, tạm ngưng sau, rồi điểm, số lượt đánh giá, mã quán |
| Tìm kiếm (C4 đến C6, D50 đến D52) | Hai danh sách riêng: quán (`q` của `/restaurants`) và món (`/dishes`). Từ khóa 2 đến 150 ký tự sau khi bỏ U+0000, NFC, gộp khoảng trắng; khóa do `fn_search_text` của database tính; khớp "chứa nguyên cụm", xếp trùng khít, bắt đầu bằng, rồi chứa; không tìm sai chính tả |
| Lọc (C7, C11, G3, D53) | Một loại hình theo `slug`; khoảng giá gồm hai đầu, tính cả món hết; giá 0 trở lên, tối đa 18 chữ số; khoảng ngược báo lỗi tại `maxPrice` |
| Thực đơn (C9, C10, C12, C13) | Danh mục và món theo `display_order` rồi mã; ẩn danh mục rỗng; món không danh mục ở nhóm không mã, không tên, cuối cùng; món hết vẫn hiện; không phân trang; không trả đường ảnh (giao diện ghép từ mã món theo đường ảnh công khai của 005) |
| Phân trang (C17) | 20 mặc định, tối đa 100, trang từ 0 |
| D37, D38, D39 | `spring-boot-starter-data-redis`, `StringRedisTemplate` cộng Lua và JSON, phong bì có phiên bản; test dùng `GenericContainer redis:8` |
| D40, D41, D42 | Thời gian sống cấu hình được (`app.public-cache.restaurant-ttl` 10m, `cuisine-types-ttl` 24h); thời hạn 500 ms cho đọc và ghi; số thế hệ không thời gian sống; mỗi lần ghi xóa cả chi tiết và thực đơn |
| D43, D44 | Thao tác trả sớm "không đổi gì" không xóa đệm; xóa sau commit bằng `TransactionSynchronization` |
| D45, **D46 (chọn B)**, D47, D48 | Lettuce `REJECT_COMMANDS`; một kết nối dùng chung, không connection pool, chấp nhận ngoại lệ ở 16.3; tắt kiểm sức khỏe Redis; một `WARN` mỗi thao tác lỗi |
| D53 đến D56 | Tên tham số; hình dạng phản hồi theo `contracts/public-api.md`; không tìm thấy là `404 RESTAURANT_NOT_FOUND`; không đặt `Cache-Control` cho JSON công khai |
| D57 đến D61 | Đo SC-002 bằng lượt lớn nhất; `smoke-006` với `-IncludeRedisDown`, `-ServiceUrl`; script dọn có `-RedisContainer`; test Redis một container dùng chung cộng một container riêng cho `RedisDownTest`; kiểm đột biến sau mỗi Phase |
| Gateway (C16) | Bốn đường công khai, `{id}` chỉ chữ số (mã không phải số và chưa đăng nhập thì `401`); giới hạn tần suất chung 10 yêu cầu/giây, dồn 20, theo địa chỉ |
| Mức "ghi vẫn thành công khi Redis dừng" | Ở mức `restaurant-service`; qua Gateway, đường cần đăng nhập trả `503` khi Redis dừng (hành vi của 001) |
| **`%ZZ` (sinh viên chọn hướng A, 2026-12-04)** | Không sửa mã ở 006; ghi hạn chế ở 16.3; ca smoke kỳ vọng `400` thân rỗng của Gateway |

### 16.3 Hạn chế đã biết

- **(a) Lỗi sẵn có của 004, 005: `search_text VARCHAR(255)` có thể bị vượt.** `unaccent` kéo dài một số ký tự (ví dụ `…` thành `...`, `½` thành `1/2`), nên tên 255 ký tự chứa nhiều ký tự như vậy (ví dụ 100 dấu `…`) làm trigger `trg_fill_search_text` ghi chuỗi dài hơn 255 và thao tác ghi tên quán, tên món lỗi ở database. Mới đo bằng SQL (`specs/006-khach-xem-quan/research.md` mục 0.2); mã HTTP qua API chưa thử, nhiều khả năng `500`. 006 không sửa (sửa cần `V4`, cần spec riêng).
- **(b) Ngoại lệ D46 của FR-022 (chọn B):** service **khởi động lúc Redis treo và chưa từng kết nối được** thì kết nối dùng chung được tạo dưới khóa, các lượt đọc đồng thời chờ nối tiếp thay vì mỗi lượt chỉ chờ một lần 500 ms. Đo 8 lượt đồng thời: lượt cuối tới 4,8 giây (research mục 0.4). Hết khi Redis trả lời lần đầu. Không thêm connection pool, không có test riêng.
- **(c) Redis dừng:** đường công khai vẫn chạy (chậm thêm khoảng 0,5 giây mỗi lượt) nhưng không bị giới hạn tần suất; mọi đường cần đăng nhập qua Gateway trả `503` (giới hạn tần suất của Gateway cần Redis, hành vi của 001). Ghi gọi thẳng `restaurant-service` vẫn thành công, bản đệm không được xóa.
- **(d) Xóa đệm lỗi:** Redis lỗi đúng lúc xóa thì bản cũ còn tới hết thời gian sống (10 phút). Thao tác trả sớm "không đổi gì" không xóa đệm nên cũng không làm mới bản cũ đó (D43). Chỉ ghi `WARN`.
- **(e) Tìm kiếm `LIKE '%x%'`:** từ khóa 2 ký tự không lợi từ chỉ mục trigram (D52): chỉ mục được chọn nhưng quét cả 100 000 dòng chỉ mục rồi kiểm lại, **88 đến 122 ms ở 100 000 món tổng hợp** (research mục 0.3, container tạm). **Chưa kiểm kế hoạch truy vấn và thời gian ở dữ liệu thật lớn**; dữ liệu mẫu chỉ 116 món. Tên đã lưu có khoảng trắng thừa ở giữa không khớp từ khóa đã gộp khoảng trắng (D51; dữ liệu hiện có: 0 dòng).
- **(f) Đệm loại hình 24 giờ:** `cuisine-types::all` sống 24 giờ và không có thao tác ghi nào xóa (chưa có màn quản lý loại hình, UC33). **Sửa loại hình thẳng trong database hoặc bằng migration thì khách thấy danh sách cũ tới 24 giờ**, trừ khi xóa khóa bằng tay hoặc chạy `clean-test-data.ps1 -Apply`. Tương tự, sửa quán, món thẳng trong database không qua API thì chi tiết và thực đơn cũ còn tới 10 phút.
- **(f, tiếp) Khác:** mỗi yêu cầu ảnh món vẫn đọc database một lần (ảnh không đệm). Phân trang theo vị trí: quán đổi tình trạng nhận đơn hoặc dữ liệu đổi giữa hai lần chuyển trang có thể làm lặp hoặc sót một dòng. `public-paths` của Gateway khớp mọi phương thức (cảnh báo ở `gateway-http.md` mục 2).
- **(g) Mới phát hiện khi làm: chuỗi truy vấn mã hóa phần trăm sai (`%ZZ`).**
  - Qua Gateway: `GET /api/restaurant-service/restaurants?q=%ZZ`, `/dishes?q=%ZZ`, `/restaurants?cuisine=%ZZ` nhận **`400`, thân rỗng, không `Content-Type`**, không theo định dạng lỗi chuẩn của `gateway-http.md` mục 4. Gateway không ghi log nào cho các yêu cầu này: yêu cầu bị từ chối ở một tầng HTTP trước ứng dụng; **chưa xác định lớp cụ thể**.
  - Gọi thẳng `restaurant-service` (máy host, cổng 8084): **`500 INTERNAL_ERROR`**. Tomcat ném `InvalidParameterException` (nguyên nhân gốc `DecodeException`) khi đọc tham số, `GlobalExceptionHandler` bắt chung `Exception` thành `500`. Có sẵn từ 004: **mọi đường có đọc tham số đều bị**, ví dụ `GET /admin/restaurants/pending?x=%ZZ`; đường không đọc tham số trả bình thường. Không tới được qua Gateway; ở chế độ Docker cổng 8084 không mở ra ngoài.
  - **Hướng sửa sau, KHÔNG làm trong 006:** spec riêng đổi `InvalidParameterException` thành `400 VALIDATION_ERROR` ở handler dùng chung (đụng 004, 005 và FR-021). Test đơn vị của 006 vẫn là bảo đảm chính cho các ca ký tự lạ; `%00` qua Gateway đúng mong đợi.
- **(g, tiếp) Ảnh món mẫu ở chế độ máy host:** ảnh của dữ liệu mẫu nằm trong volume `restaurant_images`; `restaurant-service` chạy từ máy host đọc `data/restaurant-images` nên trả `500 IMAGE_FILE_MISSING` cho ảnh món mẫu. Smoke host ghi ca này là "không kiểm được"; ảnh món do smoke tạo đạt `200`. Ở chế độ Docker ca này đạt `200`.
- **Dữ liệu thử của smoke 006:** mỗi lượt smoke tạo 4 tài khoản `smoke6*@example.com` và 3 quán "Quan Smoke6 ..." kèm danh mục, món, sự kiện. **Đã dọn hết** bằng `clean-test-data.ps1 -Apply` ngày 2026-12-04 (T138, T147; sao lưu trong `data/backup/`): còn 16 tài khoản, 12 quán mẫu, 116 món, volume ảnh 116 và giấy tờ 24 tệp. Mỗi lượt smoke sau lại để dữ liệu mới, phải dọn lại.

### 16.4 Việc kế tiếp

- Giao diện khách xem quán (thông báo rỗng và gợi ý bỏ bớt bộ lọc thuộc giao diện khách, C20).
- Tính năng ảnh quán và mô tả quán (QĐ9), trước giao diện khách; cần trường báo quán có ảnh. **Đã làm ở `007-anh-mo-ta-quan` (mục 17).**
- Spec riêng: `InvalidParameterException` thành `400 VALIDATION_ERROR` ở handler dùng chung (16.3 g).
- Spec riêng: sửa lỗi độ dài `search_text` (16.3 a), cần `V4`.
- Kiểm chỉ mục và thời gian tìm kiếm ở dữ liệu lớn trước khi demo với dữ liệu thật (16.3 e).
- Job phát outbox lên Kafka; quyết định `DishRemoved` (ĐM-03) trước khi làm flash sale.
- Dọn dữ liệu thử của smoke và đổi mật khẩu dev trước khi demo.

## 17. Tính năng 007-anh-mo-ta-quan: đã xong phần cài đặt, smoke và tài liệu (2026-12-07)

Đặc tả, kế hoạch, hợp đồng và quickstart nằm ở `specs/007-anh-mo-ta-quan/`. Hợp đồng đường của chủ quán: `contracts/merchant-media-api.md`; đường ảnh công khai: `contracts/public-image-api.md`; phần thêm vào P1 và P3 của 006: `contracts/public-api-delta.md` (đã nối vào `specs/006-khach-xem-quan/contracts/public-api.md`); thay đổi Gateway: `contracts/gateway-delta.md` (đã chép vào `specs/001-nen-tang-he-thong/contracts/gateway-http.md` mục 2 và 5). Bảng điểm xóa đệm W18–W23: `data-model.md` mục 4. Bảng từng kịch bản smoke: `ket-qua-smoke.md`. QĐ9: phần ảnh quán và mô tả quán đã đóng, giờ mở cửa vẫn để sau (`docs/quyet-dinh-con-treo.md` mục 5). `docs/phien-ban-cong-nghe.md` không đổi (không thêm thư viện). Còn lại: hội tụ một vòng (`/speckit-converge`), `giai-thich-kiem-thu.md` bản ngắn và điểm dừng cuối (T105 đến T107).

### 17.1 Đã làm

| Hạng mục | Sản phẩm |
| --- | --- |
| Cấu trúc bảng | **Không có `V4`**; `V1` đến `V3` không sửa. Ba cột có sẵn từ `V1` được ánh xạ vào `Restaurant`: `description` (`VARCHAR(1000)`, mô tả tối đa 500 ký tự), `logo_url` và `cover_image_url` (`VARCHAR(500)`, chứa **khóa tệp**, không chứa URL, như `dishes.image_url` của 005). Hibernate `validate` khớp |
| Đường của chủ quán | Bảy đường, quán xác định bằng danh tính (không có mã quán trong đường dẫn): `PUT`, `DELETE`, `GET` cho `/restaurants/me/logo` và `/restaurants/me/cover` (mỗi lần đặt một phần tệp tên `image` kèm `version`; `DELETE` đòi `?version=N`; `GET` xem ảnh của chính mình ở mọi trạng thái hồ sơ, `private, no-cache`), và `PUT /restaurants/me/description` (`{version, description}`, chuỗi trống sau chuẩn hóa nghĩa là xóa, lưu `null`). Mọi thao tác ghi trả `200` kèm `RestaurantView`; hồ sơ `PENDING` bị khóa (`409`), `REJECTED` và `APPROVED` được ghi; không đổi trạng thái duyệt, không đưa quán vào hàng chờ Admin, không ghi outbox. `GET /restaurants/me` (và mọi phản hồi dùng `RestaurantView`, kể cả của Admin) thêm `description`, `hasLogo`, `hasCover` |
| Ảnh: lưu và kiểm | Kho con `restaurants/` trong thư mục ảnh món của 005 (`RestaurantImageStorage extends FileStore`), cùng volume `restaurant_images`, không thêm cấu hình, không đổi Compose. Chỉ JPEG và PNG theo dấu hiệu đầu tệp (dùng lại `FileTypeDetector` của 005), 5 MiB, không kiểm kích thước điểm ảnh. Ghi `.part` rồi đổi tên, ghi tệp trước giao dịch; lỗi hoặc rollback thì xóa tệp mới; tệp cũ chỉ xóa sau khi giao dịch xác nhận |
| Đường ảnh công khai | `GET /restaurants/{id}/logo` và `GET /restaurants/{id}/cover`: chỉ quán `APPROVED` có ảnh đó; mọi trường hợp khác cùng một `404 RESTAURANT_NOT_FOUND` ("Không tìm thấy ảnh quán"); tệp mất là `500 IMAGE_FILE_MISSING`. Tiêu đề an toàn, `Cache-Control: public, max-age=60` và `ETag` như ảnh món của 005. Không thêm mã lỗi mới |
| Phản hồi công khai của 006 | P1 (danh sách quán) thêm `hasLogo`; P3 (chi tiết quán) thêm `hasLogo`, `hasCover`, `description`; P2 (tìm món) và P4 (thực đơn) không đổi. Cờ tính bằng `(r.logo_url IS NOT NULL)` trong câu SQL có sẵn, không thêm câu SQL. Không đổi tên, kiểu hay ý nghĩa trường cũ |
| Đệm | Phong bì chi tiết quán `restaurant:detail::{id}` thành `{"v":2,"data":...}`; thực đơn và loại hình giữ `v` 1 (phiên bản theo loại khóa, D72). Bản `v` 1 còn trong Redis bị coi là hỏng, bị xóa và nạp lại. Sáu điểm xóa đệm mới **W18 đến W23** (đặt logo, xóa logo, đặt ảnh bìa, xóa ảnh bìa, đặt mô tả, xóa mô tả), mỗi điểm một lời gọi `invalidateAfterCommit` ngay sau `saveAndFlush`, không gọi ở nhánh trả sớm "không đổi gì" |
| `api-gateway` | Hai mẫu công khai `/api/restaurant-service/restaurants/{id:[0-9]+}/logo` và `/cover` (cả `application.yml` và `application-test.yml`); route `restaurant-service-restaurant-image` (`GET`, `RequestSize` 1MB, không `RequestRateLimiter`) và `restaurant-service-restaurant-image-upload` (`PUT` tới `/restaurants/me/logo`, `/cover`, `RequestSize` 6MB, giữ giới hạn tần suất). `role-rules` và mã Java không đổi |
| Script | `scripts/seed-sample-data.ps1` đặt logo, ảnh bìa (ảnh giữ chỗ sinh bằng `System.Drawing`) và mô tả (69 đến 126 ký tự) cho **11 quán mẫu công khai** qua API, idempotent, bỏ quán mẫu thứ 12 (`PENDING`, bị khóa). `scripts/clean-test-data.ps1` biết kho con `restaurants/` (thư mục máy host và volume), không coi tệp ảnh quán là tệp lạ. `scripts/smoke-007.ps1` mới (chế độ host và `-Docker`). `scripts/smoke-006.ps1`: cho phép `description` ở gốc chi tiết quán; hai ca đệm của khóa chi tiết kỳ vọng `v` 2 |
| Kiểm thử tự động | `.\mvnw test`, 2026-12-07, sau Phase 5: **3011 test, 0 lỗi, 0 bỏ qua**: `restaurant-service` **2398** (1982 trước 007), `api-gateway` **437** (358 trước 007), `identity-service` **174**, `discovery-server` **2** (không đổi). Chạy lại cuối Phase 7 (2026-12-07, 12 phút 19 giây): cùng số, `BUILD SUCCESS`, 0 lỗi (dòng "Phase 7" của bảng "Số test theo Phase" trong `specs/007-anh-mo-ta-quan/tasks.md`). PostgreSQL 16 và Redis 8 thật qua Testcontainers. **9 đột biến bắt buộc** (bỏ từng lời gọi W18 đến W23, `v` của phong bì chi tiết, điều kiện `APPROVED` của ảnh công khai, mẫu `{id:[0-9]+}` của Gateway) đều làm test đỏ; mã băm trước và sau ghi ở `tasks.md` |
| Dữ liệu mẫu (2026-12-07) | Sau `clean-test-data.ps1 -Apply -IncludeSample` (sinh viên đồng ý riêng; sao lưu `data/backup/identity_db-20261207-200228.dump` và `restaurant_db-20261207-200228.dump`; xóa 22 tài khoản, 19 quán, 212 tệp, 17 khóa đệm) và seed hai lần: **11 quán mẫu mã 185 đến 195** có logo, ảnh bìa và mô tả; **quán mẫu thứ 12 (mã 196, `PENDING`)** không có. `version` sau lần 1 và lần 2 giống hệt (quán 1 đến 10 là 5, quán 11 là 6). Volume có 22 tệp ảnh quán. **Mã quán mẫu đổi theo mỗi lần seed** |
| Smoke (2026-12-07, qua Gateway thật) | `smoke-007.ps1` chế độ host: **55 kịch bản, 51 đạt, 0 không đạt, 4 không kiểm được** (bốn ca "Kho sau …": kho nằm trong volume, máy host không đọc được). Chế độ `-Docker`: **56 kịch bản, 56 đạt**. Hồi quy chế độ host: `smoke-005.ps1` **353 kịch bản, 343 đạt, 0 không đạt, 10 không kiểm được** (kho ảnh món trong volume); `smoke-006.ps1` **226 kịch bản, 226 đạt** (sau khi sửa hai ca đệm sang `v` 2, xem 17.2). Script dọn chỉ liệt kê: 0 tệp mồ côi, 0 tệp `.part` |
| Đo (việc chưa đo #4, #5) | **#4 đạt:** `/data/restaurant-images/restaurants` được service tự tạo trong volume, chủ `999:999` (người dùng `app` của container), quyền `755`; không sửa `Dockerfile` hay `docker-compose.yml`. **#5 đạt (SC-001, dưới 5 giây):** đặt ảnh 5 MiB qua Gateway mất **0,207 giây** (host) và **0,127 giây** (Docker) |

### 17.2 Quyết định mới và điều lệch so với plan

Chi tiết và phương án đã loại ở `specs/007-anh-mo-ta-quan/research.md` và bảng quyết định của `plan.md`. Điểm spec đã làm rõ: `spec.md` mục Clarifications (C1 đến C4).

| Mã | Quyết định (kèm điều chỉnh của sinh viên) |
| --- | --- |
| D62 | Ánh xạ ba cột có sẵn vào `Restaurant`, khóa tệp nằm ở cột `*_url`; không `V4` |
| D63 | Bảy đường của chủ quán như 17.1; mọi thao tác ghi trả `200` kèm `RestaurantView` (sinh viên duyệt) |
| D64 | `DELETE` ảnh đòi `?version=N` (thiếu hoặc sai thì `400` tại `version`); khác xóa món của 005 (sinh viên duyệt) |
| D65 | Một đường `PUT` cho mô tả; chuỗi trống là xóa; `description` vắng hoặc `null` là `400` (khác 005; sinh viên duyệt) |
| D66 | Thứ tự kiểm: dữ liệu, quán có tồn tại, ghi tệp, rồi trong giao dịch: khóa dòng, `version`, `PENDING`, "không đổi gì", ghi |
| D67 | Kho con `restaurants/` trong cùng volume với ảnh món (sinh viên duyệt) |
| D68 | Dùng lại hàm kiểm ảnh của 005, chỉ đổi phạm vi truy cập thành `public`, không đổi hành vi (sinh viên duyệt) |
| D69 | Không mã lỗi mới: "chưa có ảnh" là `404 RESTAURANT_NOT_FOUND` "Không tìm thấy ảnh quán" (sinh viên duyệt) |
| D70 | Hai mẫu công khai và hai route ở Gateway như 17.1 |
| D71 | P1 thêm `hasLogo`; P3 thêm `hasLogo`, `hasCover`, `description`; không thêm câu SQL |
| D72 | Phiên bản phong bì theo loại khóa: chi tiết quán `v` 2, thực đơn và loại hình giữ 1 (sinh viên duyệt) |
| D73 | Sáu điểm xóa đệm W18 đến W23, mỗi hàm ghi một lời gọi |
| D74 | Chuẩn hóa mô tả: đổi `\r\n` thành `\n`, từ chối ký tự điều khiển nhóm `Cc` khác `\n` trước khi cắt khoảng trắng, trống thì `null`, tối đa 500 code point (sinh viên duyệt, giữ chỉ nhóm `Cc`) |
| D75 | `RestaurantView` thêm `description`, `hasLogo`, `hasCover`; phản hồi của Admin và `submit` cũng có ba trường này (sinh viên duyệt) |
| D76 | Dữ liệu mẫu qua API cho 11 quán công khai; script dọn và smoke như 17.1 |
| D77 | Lớp test mới theo `data-model.md`; được sửa test cũ chỉ để chấp nhận trường mới (sinh viên duyệt; số chỗ thật xem điều lệch (1) dưới đây) |
| D78 | **Chỉ 9 đột biến nhóm "Bắt buộc"**; không làm 4 đột biến nhóm "Đề xuất thêm" (sinh viên chốt) |
| D79 | Việc tài liệu cuối tính năng; **không đổi số** "007" thành "008" hay "008" thành "009": chỗ nào gọi giao diện bằng số thì đổi thành cách gọi không số ("giao diện khách", "giao diện chủ quán và Admin"); số hiệu do Spec Kit đặt khi tạo từng tính năng (sinh viên chốt) |

**Điều lệch so với plan (ghi rõ để người đọc sau thấy):**

1. **Sửa test cũ là chín chỗ, không phải sáu.** Plan (D77) dự kiến sáu chỗ E1 đến E6. Thực tế thêm ba chỗ, đều là hệ quả trực tiếp của việc thêm trường, sinh viên duyệt từng chỗ: (7) `support/AdminIntegrationTest.java` dòng 22 đến 24, hằng `RESTAURANT_VIEW_FIELDS` thêm ba tên trường (sáu lớp con dùng lại hằng này không sửa); (8) `SecretMaskingToStringTest.java` dòng 185, lời gọi `new RestaurantView(...)` thêm ba đối số `null, false, false`; (9) `publicview/PublicSearchTest.java` dòng 151–152, tập trường của quán trong kết quả tìm kiếm thêm `"hasLogo"`. Không chỗ nào đổi ý nghĩa kiểm tra.
2. **Hai thông điệp lỗi mới (không mã lỗi mới):** "Chỉ được gửi một ảnh" (hai phần tệp `image` trở lên, lỗi tại `image`) và "Mô tả chứa ký tự không hợp lệ" (ký tự thay thế đứng riêng, lỗi tại `description`). Cả hai trả `400 VALIDATION_ERROR` như các lỗi dữ liệu khác.
3. **Từ chối ký tự thay thế đứng riêng (lone surrogate) là bổ sung ngoài D74**, do việc chưa đo #3: thân JSON `"a\ud800b"` không gây `500` nhưng được lưu thành `a?b` (trình điều khiển JDBC thay U+D800 bằng `?`), phản hồi `PUT` khác giá trị đã lưu. Theo yêu cầu của sinh viên sau Phase 4, `InputNormalizer` từ chối U+D800 đến U+DFFF không thành cặp bằng `400` tại `description`. D74 về nhóm `Cc` giữ nguyên.
4. **Việc chưa đo #1 và #2 và kết quả lệch plan.** #1: Spring Boot 4.1.2 gắn hai phần `image` vào `MultipartFile` **không báo lỗi**, giữ một phần và bỏ phần kia (`200`); controller vì vậy đếm `MultipartRequest.getFiles("image")` và báo lỗi tại `image` (điều lệch 2). #2: `@MockitoSpyBean RestaurantRepository` ép rollback được bằng `doAnswer` trên `findById`, nhưng `callRealMethod()` trên spy đó ném `MockitoException`, nên việc quan sát đệm còn nguyên trong giao dịch ở ca `w18SetLogo` dùng spy `RestaurantViewMapper.toView` (phương án dự phòng của plan).
5. **Hai ca đệm của `smoke-006.ps1` cập nhật sang `v` 2** (sinh viên duyệt): hai ca ở khối đệm kiểm khóa `restaurant:detail` đổi kỳ vọng từ `{"v":1,"data":` thành `{"v":2,"data":`; khóa thực đơn vẫn kỳ vọng `v` 1. Đây là thay đổi có chủ đích của D72, không phải hồi quy.
6. **FR-016 và SC-007 lệch spec có chủ đích.** Spec đòi "phương thức khác `GET` không được coi là công khai". Thực tế `app.gateway.public-paths` khớp **mọi phương thức** (hành vi của 001), nên Gateway cho qua mọi phương thức ở hai đường ảnh công khai mà không cần token; chỉ `GET` đi route ảnh không giới hạn tần suất, phương thức khác rơi xuống route chung (có giới hạn tần suất) và restaurant-service trả `405`. Không có đường ghi nào trùng hai mẫu này. Đã ghi ở cảnh báo của `gateway-http.md`; không sửa mã Java của Gateway, không sửa spec.
7. **`ETag` của ảnh công khai là khóa tệp (UUID)**, như ảnh món của 005; đổi mỗi lần thay ảnh. Không dùng băm nội dung.
8. **Việc không làm:** giờ mở cửa (QĐ9, vẫn để sau); kiểm kích thước điểm ảnh (C1 chốt không kiểm); smoke `-WithRedisStop` (sinh viên không cho phép); chạy `clean-test-data.ps1 -Apply` lần hai sau smoke (chỉ chạy chế độ liệt kê; dữ liệu thử `smoke7` còn trong database, xem 17.3).

### 17.3 Hạn chế đã biết

- **(a) Dọn tệp cũ lỗi thì để lại tệp mồ côi.** Tệp cũ chỉ bị xóa sau khi giao dịch xác nhận; nếu bước xóa đó lỗi thì chỉ ghi log, tệp cũ nằm lại trong kho. `clean-test-data.ps1` nhận ra và liệt kê tệp mồ côi.
- **(b) Hai bản `restaurant-service` (cũ và mới) dùng chung Redis** thì bản cũ coi phong bì `v` 2 là hỏng và xóa, bản mới coi `v` 1 là hỏng và xóa: dữ liệu vẫn đúng nhưng đệm chi tiết quán mất tác dụng cho tới khi chỉ còn một bản. Đồ án chỉ chạy một bản.
- **(c) Mỗi lần ghi ảnh hoặc mô tả xóa cả đệm thực đơn** (script xóa đệm của 006 luôn xóa chi tiết và thực đơn, D42), dù thực đơn không đổi. Chỉ tốn một lần đọc lại.
- **(d) P2 (tìm món) không có cờ logo.** Giao diện khách muốn hiện logo quán ở kết quả tìm món phải gọi thêm chi tiết quán, hoặc bổ sung cờ ở tính năng sau.
- **(e) Mô tả chỉ loại nhóm `Cc`** (cộng ký tự thay thế đứng riêng, 17.2 điều lệch 3). Ký tự định dạng `Cf` (U+200B, U+202E…), U+2028, U+2029 được nhận; mọi nơi hiển thị phải thoát văn bản (service trả nguyên văn).
- **(f) Ảnh chỉ kiểm dấu hiệu đầu tệp** (JPEG, PNG) và dung lượng; không giải mã ảnh, không kiểm kích thước điểm ảnh. Tệp có đầu đúng nhưng thân hỏng vẫn được nhận.
- **(g) Gateway cho qua mọi phương thức ở hai đường ảnh công khai** (17.2 điều lệch 6); chặn phương thức khác dựa vào `405` của service.
- **(h) Smoke chế độ host không kiểm được kho ảnh quán** (4 ca) vì service chạy trong Docker và kho nằm trong volume; lượt `-Docker` kiểm đủ.
- **Dữ liệu thử của smoke 007:** 4 quán thử `smoke7` còn trong database (đã dọn ảnh bằng API, tham chiếu 0 tệp ảnh quán). Phải dọn bằng `clean-test-data.ps1 -Apply` trước khi demo.

### 17.4 Việc kế tiếp

- Hội tụ một vòng (`/speckit-converge`), `giai-thich-kiem-thu.md` bản ngắn và điểm dừng cuối của 007 (T105 đến T107).
- Giao diện khách xem quán (thông báo rỗng và gợi ý bỏ bớt bộ lọc thuộc giao diện khách, C20 của 006): hiện logo, ảnh bìa, mô tả; số hiệu do Spec Kit đặt khi tạo tính năng.
- Giao diện chủ quán và Admin (gồm trang đặt ảnh và mô tả quán).
- Giờ mở cửa (phần còn lại của QĐ9).
- Các việc còn treo từ 16.4: `InvalidParameterException` thành `400 VALIDATION_ERROR`, lỗi độ dài `search_text` (cần `V4`), kiểm tìm kiếm ở dữ liệu lớn, job phát outbox, dọn dữ liệu thử và đổi mật khẩu dev trước khi demo.

## 18. Tính năng 008-order-service: đã xong phần cài đặt, kiểm thử và smoke (2026-12-08)

Đặc tả, kế hoạch, hợp đồng và quickstart nằm ở `specs/008-order-service/` (`contracts/cart-api.md`, `order-api.md`, `merchant-order-api.md`, `restaurant-internal-api.md`, `gateway-delta.md`, `outbox-events.md`, `common.md`). Giải thích kiểm thử một trang: `giai-thich-kiem-thu.md`. Phiên bản thư viện: `docs/phien-ban-cong-nghe.md` mục 10. Smoke: `ket-qua-smoke.md`.

### 18.1 Đã làm

| Hạng mục | Sản phẩm |
| --- | --- |
| Service | `order-service` (cổng 8087, `order_db`, Redis, Eureka), service đầu tiên dùng OpenFeign và Circuit Breaker. Không có `spring-kafka`, `RestTemplate`, `WebClient` |
| Giỏ hàng (US1) | Redis HASH `cart:{customerId}`, chỉ lưu quán và dòng `{dishId}\|{ghi chú}` = số lượng, không lưu giá; mọi thao tác ghi là một script Lua đặt lại hạn 24 giờ. Tối đa 30 dòng, số lượng 1–99, ghi chú tối đa 200 ký tự (chuẩn hóa NFC, bỏ khoảng trắng hai đầu), gộp dòng cùng món cùng ghi chú, một quán mỗi giỏ (`409 CART_RESTAURANT_CONFLICT`, `replaceCart`) |
| Đặt hàng COD (US1) | `POST /orders` với `Idempotency-Key`, `expectedTotal`, người nhận và địa chỉ lưu thành bản chụp trong đơn; kiểm lại quán và món qua đường nội bộ, tính tiền, tạo đơn, dòng, mốc lịch sử và outbox `OrderCreated` trong một giao dịch; xóa giỏ sau khi xác nhận. VNPAY → `400 PAYMENT_METHOD_NOT_SUPPORTED`. Khách xem danh sách (lọc trạng thái, phân trang) và chi tiết kèm dòng thời gian |
| Xử lý đơn của quán (US2) | `pending`, `in-progress`, chi tiết ở mọi trạng thái, `confirm`, `reject` (lý do 1–255), `start-preparing`, `start-delivering`, `complete`. Phạm vi `merchant_id = X-User-Id`, quán khác `403` |
| Khách hủy (US3) | `POST /orders/{orderId}/cancel` khi `PENDING_CONFIRMATION`; sau đó `409` |
| restaurant-service | Đường nội bộ `GET /internal/order-lookup` đọc thẳng database (không qua đệm), trả quán, chủ quán, phí giao, món và trạng thái |
| api-gateway | Route `lb://order-service`, luật vai trò `CUSTOMER` cho `/cart/**`, `/orders/**`, `MERCHANT` cho `/merchant/orders/**`; `/internal/**` của mọi service bị chặn (`denied-paths`) |
| Cấu trúc bảng | `V1` không sửa; thêm `V2__order_idempotency_and_merchant_index.sql` (cột `orders.idempotency_key`, chỉ mục duy nhất có điều kiện `uq_orders_customer_idempotency`, chỉ mục `idx_orders_merchant_status`) |
| Kiểm thử tự động | `.\mvnw test`, 2026-12-08: **3521 test, 0 lỗi, 1 bỏ qua** (`BUILD SUCCESS`, 15 phút 26 giây): `order-service` **393**, `restaurant-service` **2424** (2398 trước 008), `api-gateway` **528** (437 trước 008; 1 bỏ qua là phương thức `@Disabled` gồm 4 ca chữ hoa của G9), `identity-service` **174**, `discovery-server` **2**. PostgreSQL 16 và Redis 8 thật qua Testcontainers; restaurant-service trong test của order-service là máy chủ giả. **11 điểm đột biến 6A, 16 lượt**, đều làm test đỏ; mã băm trước và sau ghi ở `tasks.md` |
| Smoke | `smoke-008.ps1 -CheckDb` chế độ host (bốn service chạy từ máy host): **34 kịch bản, 34 đạt, 0 trượt**; E16 chạy tay: đặt hàng khi restaurant-service tắt → `503 RESTAURANT_SERVICE_UNAVAILABLE` sau 1,08 giây, giỏ còn nguyên, không có đơn mới. G9 chữ hoa với restaurant-service thật: `/INTERNAL/order-lookup` và `/Internal/order-lookup` có token khách trả `404` (smoke 2026-12-08), không lộ dữ liệu. Build image năm module (`docker compose --profile gateway build`): đạt. Chi tiết: `specs/008-order-service/ket-qua-smoke.md` |

### 18.2 Quyết định mới

| Mã | Quyết định |
| --- | --- |
| D80, D81 | OpenFeign 5.0.4, Resilience4j 2.3.0 (bulkhead khai báo riêng). Feign nối 1 s, đọc 2 s; TimeLimiter 3 s; Circuit Breaker cửa sổ 10 lời gọi, tối thiểu 5, ngưỡng lỗi 50 %, mở 10 s, nửa mở 2 lời gọi; Bulkhead semaphore 20 lời gọi đồng thời, chờ 100 ms; không thử lại. Lỗi 4xx (`FeignClientException`) **không** tính vào mạch và trả `500` (lỗi hợp đồng); lỗi khác → `503 RESTAURANT_SERVICE_UNAVAILABLE` |
| D83, D84 | Đường đọc nội bộ ở restaurant-service, chặn từ ngoài bằng `denied-paths` của Gateway (kiểm trước xác thực) |
| D86 | Mã đơn `DH` + `yyMMdd` (giờ Việt Nam) + 4 số; bộ đếm Redis `INCR order:code-seq:{yyMMdd}` hạn 48 giờ; vượt 9999 → `503 ORDER_CODE_EXHAUSTED`; trùng mã thì thử lại tối đa 3 lần, hết lượt → `500 INTERNAL_ERROR` (sinh viên chốt ở T071: lỗi hệ thống, không phải lỗi tạm thời) |
| D87 | `Idempotency-Key` 8–64 ký tự `[A-Za-z0-9_-]`, lưu trong đơn, giữ cùng đơn, phạm vi theo khách; yêu cầu thứ hai chờ khóa dòng quá 3 s → `409 ORDER_REQUEST_IN_PROGRESS` |
| D88, D89 | Thứ tự kiểm khi đặt hàng: khóa, thân, giỏ, quán, món, tổng tiền; ba loại `409` tách mã: `PRICE_CHANGED`, `INVALID_STATUS_TRANSITION`, `ORDER_REQUEST_IN_PROGRESS` |
| D93 | Đổi trạng thái bằng câu cập nhật có điều kiện `WHERE id AND status AND version`, `version` tăng 1; thua khi tranh → `409` kèm trạng thái hiện tại |
| Khi implement | Mã `415` giữ `VALIDATION_ERROR` (thêm vào `contracts/common.md` mục 3); `{orderId}` dạng hex như `0x10` được chấp nhận như số; ca chữ hoa của G9 giữ nguyên, không thêm luật Gateway (sinh viên chốt ba điểm này) |

### 18.3 Hạn chế đã biết

- Ảnh món trong bản chụp đơn là đường tới ảnh hiện tại của món, không phải bản chụp thật (D85): quán đổi ảnh thì đơn cũ thấy ảnh mới.
- ĐM-01 (COD bùng hàng, đơn kẹt ở `DELIVERING`) không làm: từ `DELIVERING` chỉ có `complete`.
- Không có khóa bí mật giữa các service: đường `/internal` chỉ được bảo vệ bằng việc Gateway chặn và mạng Docker nội bộ.
- G9: Gateway so khớp `denied-paths` phân biệt hoa thường; `/INTERNAL/...` và `/Internal/...` có token đi qua Gateway, chỉ an toàn nhờ restaurant-service cũng phân biệt hoa thường (trả `404`). Test `upperCaseVariantsAreBlocked` để `@Disabled` có lý do.
- Hạn xác nhận chỉ lưu và hiển thị; quán vẫn xác nhận được sau hạn; không tự hủy.
- Thời hạn chờ Redis 500 ms dùng chung với restaurant-service; một lần chạy test từng gặp `503 CART_STORE_UNAVAILABLE` thoáng qua (ghi ở T041).

### 18.4 Việc để lại

- **010:** phát outbox lên Kafka (`order-events`), Idempotent Consumer, payment-service nền cho COD (đổi `paymentStatus` khi giao xong nếu spec 010 chốt).
- **011:** VNPay, hoàn tiền, bộ lập lịch tự hủy đơn quá `confirmDeadline`, thanh toán hết hạn (`payment_deadline`).
- **009:** giao diện khách (giỏ hàng, đặt hàng COD, đơn của tôi) dùng các hợp đồng ở `specs/008-order-service/contracts/`; màn hình đơn của quán làm bằng prompt (`docs/cat-giam-pham-vi.md`).

## 19. Tính năng 009-giao-dien-dat-hang-cod: đã xong phần cài đặt, ảnh duyệt và tài liệu (2026-12-08)

Đặc tả, kế hoạch, hợp đồng và quickstart nằm ở `specs/009-giao-dien-dat-hang-cod/` (`contracts/ui-routes.md`, `error-messages.md`, `data-model.md`, `research.md` D98–D128). Kết quả, ảnh, đo SC-001, đối chiếu SC-002 và hạn chế: `ket-qua.md`. Ảnh cuối: `anh/cuoi-*.png` (68 ảnh 1280×800, hậu tố `-GIA` là ảnh dùng phản hồi giả).

### 19.1 Đã làm

| Hạng mục | Sản phẩm |
| --- | --- |
| 7 trang khách | `/` trang chủ (lưới quán, chip loại hình `?loai=`), `/tim-kiem` (tab Quán/Món, bộ lọc loại hình và khoảng giá trên URL), `/quan/:id` (thực đơn theo danh mục, khung giỏ bên phải, hộp thoại thêm món và đổi quán), `/gio-hang`, `/thanh-toan` (đặt hàng COD), `/don-hang` (lọc trạng thái, phân trang), `/don-hang/:id` (tiến trình 5 bước, đếm ngược hạn xác nhận, tự làm mới 5 giây, hủy đơn). Thay trang giữ chỗ cũ `features/auth/pages/HomePage.tsx` |
| Thành phần mới | Dùng chung: `EmptyState`, `Pagination`, `QuantityStepper`, `ui/dialog`, `ui/tabs` (chép shadcn/ui, không thêm gói npm); mở rộng cộng thêm `RestaurantCard` (`variant="tile"`), `ConfirmDialog` (`reasonPlaceholder`). Khung: `CustomerHeader`, `CustomerFooter`. Theo tính năng: `features/restaurants` (chip, ô tìm kiếm, bộ lọc, thực đơn), `features/cart` (dòng giỏ, khung giỏ, tổng tiền, các bước), `features/orders` (biểu mẫu đặt hàng, hộp thoại kết quả, tiến trình, đếm ngược, hộp thoại hủy) |
| Logic thuần có test | `orderAttempt` (khóa chống trùng), `checkoutSchema`, `ordersParams`, `searchParams`, `pollInterval`, `confirmCountdown`, `orderSteps`, `paymentLine`, `cartReadiness`, `lib/commerceErrors`, `lib/imageUrls`, `lib/format`; `ApiError` thêm `details`, `serverMessage` (cộng thêm) |
| Nhãn trạng thái | `lib/status.ts` thêm domain `operating`, `orderPayment` và `PAYMENT_METHOD_LABELS`; bảng mục 6 của `docs/frontend-quy-luat-giao-dien.md` đã cập nhật |
| Script dữ liệu đơn | `scripts/seed-sample-orders.ps1`: 12 đơn COD ở mọi trạng thái cho `mau.khach01@example.com` qua API Gateway (không INSERT), nghỉ ~150 ms giữa lời gọi, in SQL xóa ở cuối, không tự chạy. Lần chạy 2026-12-08: 26 bước, 0 trượt |
| Gateway (ngoại lệ D127) | `CorsConfig` cho phép thêm header `Idempotency-Key`; test mới `CorsConfigTest` (2 ca). Gateway 530 test, 0 trượt, 1 bỏ qua |
| Viền focus (Phase cuối) | Token mới `--color-ring-field` `#1D4ED8` (6,70:1) cho ô nhập, ô nhiều dòng, ô tìm kiếm để không trùng màu viền lỗi đỏ; sửa tệp chung `theme.css`, `ui/input.tsx`, `ui/textarea.tsx` của 003, ghi vào `specs/003-giao-dien-xac-thuc/contracts/design-tokens.md`; test 003 chạy lại xanh |
| Kiểm thử tự động | `npm test` 2026-12-08: **34 tệp, 539 test, 0 trượt** (gồm test cũ của 003); `npm run lint` 0 lỗi; `npm run build` đạt (cảnh báo gói 779 kB có từ trước). `package.json`, `package-lock.json` không đổi |

### 19.2 Quyết định mới

| Mã | Quyết định |
| --- | --- |
| D98 | Ba thư mục tính năng `features/restaurants`, `features/cart`, `features/orders`; trang chủ chuyển sang `features/restaurants/pages/HomePage.tsx` |
| D99 | Cây đường: trang công khai trong `CustomerLayout`; `/gio-hang`, `/thanh-toan`, `/don-hang*` cần đăng nhập và vai trò `CUSTOMER` |
| D100 | Quay lại đúng trang sau đăng nhập, kể cả khi bấm "Thêm" lúc chưa đăng nhập (dùng khóa `state.from` sẵn có) |
| D101 | Biết vai trò khách hàng bằng `isCustomer(roles)` và `useCustomer()` từ bản chụp phiên; chỉ để trải nghiệm, bảo mật thật ở Gateway và service |
| D102 | Dữ liệu máy chủ bằng TanStack Query, khóa theo `userId`; không cập nhật lạc quan cho tiền |
| D103 | `ApiError` thêm `details` và `serverMessage` (cộng thêm, không phá test 003) |
| D104 | `commerceErrorMessage(error, context)` ánh xạ mã lỗi 006/008 sang câu tiếng Việt; mã lạ rơi về `messageFor` của 003 |
| D105 | Khóa chống trùng `Idempotency-Key`: dùng lại chỉ khi thử lại cùng yêu cầu sau mất mạng, hết giờ, 503, `ORDER_REQUEST_IN_PROGRESS`; sinh mới khi thành công, lỗi khác, hoặc tổng và biểu mẫu đổi |
| D106 | Kiểm biểu mẫu đặt hàng bằng zod và react-hook-form, khớp `order-api.md` |
| D107 | Bộ lọc, tab, trang nằm trên URL bằng tham số tiếng Việt không dấu (`loai`, `tab`, `trang-thai`, `trang`) |
| D108 | Chi tiết đơn tự làm mới 5 giây khi chưa ở trạng thái cuối, dừng khi tab ẩn |
| D109 | Đếm ngược dùng `confirmRemainingSeconds` của server, không dùng giờ máy khách |
| D110 | Ảnh quán, món đi qua `lib/imageUrls`; món không ảnh vẫn gọi đường ảnh và nhận `404`, hiện khung thay thế |
| D111 | Kích thước trang: 12 quán ở trang chủ và tab Quán, 10 món ở tab Món, 10 đơn ở "Đơn của tôi"; phân trang bằng nút số (tối đa 7 nút) |
| D112 | `RestaurantCard` thêm biến thể `tile` và trạng thái mở cửa, giữ hiển thị cũ |
| D113 | Thêm nhãn `OPEN`/`PAUSED`, `UNPAID`/`PAID`/`REFUNDED` và phương thức thanh toán vào `lib/status.ts` |
| D114 | Chép `dialog` và `tabs` của shadcn/ui, không thêm gói npm (sinh viên duyệt) |
| D115 | Biểu tượng loại hình ánh xạ theo `slug` sang lucide-react, không dùng trường `icon` của server |
| D116 | Một thành phần thanh trên duy nhất; chỉ thiết kế cho cửa sổ ~1280px (lưới cố định cột) |
| D117 | Chữ người dùng nhập hiển thị bằng nút văn bản React (tự thoát), mô tả giữ xuống dòng |
| D118 | Giỏ: mỗi lần bấm số lượng một `PATCH`, dòng khóa khi chờ, số hiển thị là số server trả; ghi chú sửa tại dòng |
| D119 | Đặt hàng: hộp thoại "Giá đã thay đổi" và "Có món không còn bán" dùng `details.cart` của server; 503 và yêu cầu đang xử lý có nút "Thử lại" |
| D120 | Tiến trình 5 bước lấy mốc giờ từ đơn; đơn hủy hiện khối hủy kèm lý do |
| D121 | Dữ liệu đơn chụp ảnh bằng `scripts/seed-sample-orders.ps1` (sinh viên duyệt) |
| D122 | Vitest chỉ test logic; giao diện kiểm bằng ảnh chụp |
| D123 | 67 task, dưới ngưỡng tách 80; không tách tính năng |
| D124 | Ghi chú tài liệu ở Phase nền (chỉ máy tính ~1280px, ảnh tham chiếu `009-khach/`) |
| D125 | Món hết dùng trạng thái `soldOut` của `DishCard`; quán tạm nghỉ hiện thông báo và khóa "Thêm" |
| D126 | Phiên bản công cụ theo `frontend/package.json` (React 19.3.1, React Router 8.5.1, TanStack Query 5.108.0, Vitest 5.1.0, ...) |
| D127 | Ngoại lệ FR-036: Gateway cho phép header `Idempotency-Key` trong CORS (một dòng, kèm test; sinh viên duyệt) |
| D128 | Viền focus ô nhập dùng token mới `ring-field` `#1D4ED8` (sửa tệp chung 003 `theme.css`, `ui/input.tsx`, `ui/textarea.tsx` và `SearchBox.tsx`); thêm ở Phase cuối theo yêu cầu, ghi lại qua converge |

### 19.3 Hạn chế đã biết

Ghi đầy đủ ở `specs/009-giao-dien-dat-hang-cod/ket-qua.md` mục "Hạn chế". Tóm tắt: đơn quá hạn xác nhận chưa tự hủy (UC40, spec sau); gói JS 779 kB chưa tách mã; đơn COD hoàn tất không hiện "Chưa thanh toán" vì 008 giữ `UNPAID`; chỉ thiết kế cho ~1280px, chưa responsive; một số ảnh dùng phản hồi giả.

### 19.4 Việc kế tiếp

- **010:** Kafka, outbox, payment-service nền cho COD.
- **011:** VNPay, hoàn tiền, bộ lập lịch tự hủy đơn quá hạn. **Đã làm ở 011 (mục 21)**: hạn chế "đơn quá hạn chưa tự hủy" đã bỏ.
- Giao diện chủ quán và Admin (màn hình đơn của quán) làm bằng prompt theo `docs/cat-giam-pham-vi.md`.

## 20. Tính năng 010-kafka-thanh-toan-nen: đã xong phần cài đặt, kiểm thử và tài liệu (2026-12-09)

Đặc tả, kế hoạch, hợp đồng và quickstart nằm ở `specs/010-kafka-thanh-toan-nen/` (`contracts/order-events.md`, `data-model.md`, `research.md` D130–D144). Số liệu thật, bảng đột biến, hạn chế: `ket-qua.md`, `giai-thich-kiem-thu.md`. Tính năng chỉ ở backend: không đổi frontend, không thêm đường HTTP, không đổi hợp đồng sự kiện 008, không thêm migration (không có `V3` của order-service, không có `V2` của payment-service).

### 20.1 Đã làm

| Hạng mục | Sản phẩm |
| --- | --- |
| Bộ phát outbox (order-service) | Job `@Scheduled` mỗi 1 giây đọc `outbox_events` `PENDING` bằng `FOR UPDATE SKIP LOCKED` (lô 50), phát lên `order-events` với khóa = `aggregate_id`, chờ Kafka xác nhận rồi mới đánh `SENT`; một sự kiện của mỗi đơn mỗi lượt để giữ thứ tự; lỗi của thông điệp tăng `retry_count` tới 10 thì `FAILED`; Kafka mất kết nối giữ `PENDING`, không đếm lần thử |
| Thư viện `event-consumer-common` | Module Maven `jar` (không phải service): `IdempotentEventProcessor` (ghi `processed_events` và nghiệp vụ cùng giao dịch, `Propagation.MANDATORY`), `ConsumerErrorHandlers` (thử lại 3 lần cách 1 giây, rồi `order-events.payment-service.DLT`) |
| `payment-service` (mới) | Cổng 8090 (ứng dụng) và 8091 (quản trị); `payment_db` do Flyway `V1` lấy nguyên từ `database/payment-service/V1__init_schema.sql`; nhóm `payment-service` đọc `order-events`; `OrderCreated` của đơn COD tạo `payments` `PENDING`, `OrderCompleted` sang `PAID` kèm `paid_at`, `OrderCancelled` sang `CANCELLED`; không có đường HTTP nghiệp vụ |
| Hạ tầng | `pom.xml` gốc thêm hai module; Dockerfile của cả sáu service ứng dụng; `docker-compose.yml` thêm `payment-service` (profile `gateway`, không publish cổng); `docs/phien-ban-cong-nghe.md` mục 11 (cây phụ thuộc thật) |
| Script | `scripts/smoke-010.ps1` (22 bước K0–K6, chế độ host và container); `scripts/clean-test-data.ps1` mở rộng cho `payment_db` (mục 2b) |
| Kiểm thử tự động | `.\mvnw.cmd clean test`: **3636 test, 0 lỗi, 1 bỏ qua**: `discovery-server` 2, `api-gateway` 530, `identity-service` 174, `restaurant-service` 2424, `order-service` 420 (394 + 26 mới), `event-consumer-common` 18, `payment-service` 68; kiểm bằng Kafka thật qua Testcontainers (broker `apache/kafka:4.3.1`); frontend không đổi (diff rỗng) |
| Đột biến (SC-008) | M1–M5 đều làm test đỏ, không ca sống sót: M1 `ProcessedEventStore` luôn trả `true`; M2 `MANDATORY` thành `REQUIRES_NEW`; M3 `SENT` không chờ xác nhận; M4 mọi lỗi coi là lỗi thông điệp; M5 (hai lượt) đổi `PAID` và `CANCELLED` cho nhau |
| Smoke và kiểm tay | Smoke máy host 22/22 (K3 `SENT` sau 0,9 giây); smoke container 22/22 (1,5 giây); Kafka ngừng: 5 đơn `201`, `retry_count` 0, hết `PENDING` 8,7 giây sau `start kafka`; lần chạy đầu với 110 dòng cũ: phát hết sau 24,5 giây, `payments` 46 (10 `PAID`, 15 `CANCELLED`, 21 `PENDING`) |
| Dọn dữ liệu thử (T055b) | `clean-test-data.ps1 -Apply` (có sao lưu): 3 tài khoản và 11 `payments` thử xóa; đơn thử 47–57 trong `order_db` xóa bằng SQL có sao lưu (`orders` 57 → 46); khách 321 vẫn nghi vấn (3 bản ghi, giữ) |

### 20.2 Quyết định mới

Đầy đủ ở `specs/010-kafka-thanh-toan-nen/research.md` D130–D144 và mục Clarifications của `spec.md`. Các điểm cần nhớ:

| Mã | Quyết định |
| --- | --- |
| D130 | `spring-boot-starter-kafka` 4.1.2 (kéo `spring-kafka` 4.1.2, `kafka-clients` 4.2.2) và `testcontainers-kafka` 2.0.5; không ghi phiên bản trong `pom.xml`, không thêm thư viện khác; client 4.2.2 chạy đúng với broker 4.3.1 |
| D131 | Topic `order-events` 3 partition, hệ số sao chép 1, khai báo bằng bean `NewTopic` ở cả order-service và payment-service; topic thông điệp hỏng `order-events.payment-service.DLT` 3 partition (mẫu `<topic>.<group>.DLT`) |
| D132 | Mỗi lượt quét là một giao dịch database; chọn dòng bằng `FOR UPDATE SKIP LOCKED`; **mỗi lượt chỉ một sự kiện của mỗi đơn** (giữ thứ tự, không phát dòng khi còn dòng cũ của đơn chưa `SENT`) |
| D133, D134 | Phân loại lỗi gửi theo `RetriableException` của Kafka: lỗi tạm thời giữ `PENDING` không đếm; lỗi thông điệp tăng `retry_count`, 10 lần thì `FAILED`; dòng `FAILED` giữ các dòng sau của đơn; sửa tay bằng SQL (quickstart mục 6), không có công cụ phát lại |
| D135 | Khóa = `aggregate_id`, giá trị = `payload` dạng văn bản, không thêm header; hợp đồng 008 giữ nguyên; bổ sung quy tắc `orderCode` không quá 20 ký tự |
| D136 | Khung bên nhận là **module thư viện `event-consumer-common`, không phải service** (không `main`, không Dockerfile, không Eureka, không database riêng); sinh viên chọn |
| D137, D138 | Idempotent Consumer: `tryMarkProcessed` trước nghiệp vụ trong cùng giao dịch; bên nhận đọc chuỗi rồi tự phân tích JSON; lỗi tạm thời thử 3 lần, thông điệp hỏng (JSON sai, thiếu trường) vào DLT ngay |
| D139 | Quy tắc ghi `payments` của đơn COD theo bảng quy tắc: chèn `ON CONFLICT DO NOTHING`, cập nhật có điều kiện theo trạng thái cũ và `version`, tối đa 3 vòng rồi `PaymentConflictException`; `paid_at` lấy từ `occurredAt` của sự kiện; sự kiện ngoài lề (`OrderConfirmed`, `OrderDelivering`, loại lạ) không đổi dữ liệu |
| D140 | Cổng payment-service: 8090 (ứng dụng) và 8091 (quản trị), không publish ra máy host |
| D141 | Tích hợp: `payment-service` vào `pom.xml` gốc và profile `gateway` của Compose; Gateway không định tuyến tới payment-service |
| D142 | Không dọn 110 dòng outbox cũ trước lần chạy đầu: chấp nhận phát hết (thực tế 4 lượt, dự kiến 5); `clean-test-data.ps1` mở rộng cho `payment_db`, thoát 2 nếu có `refunds` đi kèm |
| D143 | Test tích hợp dùng Kafka thật bằng Testcontainers (broker 4.3.1), không dùng `@EmbeddedKafka` |
| D144 | Không thêm chỉ mục, không tạo `V3` cho order-service; truy vấn chọn dòng quét bảng `outbox_events` |
| C1–C5 | C1: sự kiện của đơn không phải COD (VNPay) bị bỏ qua, ghi cảnh báo, có ghi `processed_events`. C2: `OrderCompleted` hoặc `OrderCancelled` đến trước `OrderCreated` thì tạo bản ghi từ chính sự kiện đó, `OrderCreated` đến muộn thì bỏ qua. C3: `OrderCancelled` khi đã `PAID` giữ `PAID`, ghi cảnh báo. C4: tối đa 10 lần phát, dòng `FAILED` giữ các dòng sau, chỉ sửa tay bằng SQL. C5: không có đường HTTP nghiệp vụ ở payment-service |

### 20.3 Hạn chế đã biết

Ghi đầy đủ ở `specs/010-kafka-thanh-toan-nen/ket-qua.md` mục 8. Tóm tắt: mỗi lượt quét chỉ phát một sự kiện của mỗi đơn (đơn tồn đọng nhiều sự kiện cần nhiều lượt, mỗi lượt 1 giây); dữ liệu thanh toán của đơn thử còn lại sau khi dọn (script không dọn `order_db`, `payments` của khách đã xóa như 321 chỉ liệt kê, `processed_events` và thông điệp trên topic không dọn); thứ tự có thể gãy khi phát tay (bên nhận vẫn đúng nhờ quy tắc C2); truy vấn chọn dòng không có chỉ mục riêng; dòng `FAILED` và thông điệp ở DLT chỉ xử lý được bằng tay, không có công cụ phát lại; order-service khởi động khi Kafka tắt mất khoảng 85 giây (đo một lần, so với khoảng 19 giây) và nhật ký có một dòng `ERROR` của `KafkaAdmin`, ứng dụng vẫn lên và đặt hàng bình thường (FR-008 đạt); mọi con số thời gian chỉ một lần đo; đã có một lần `clean test` liền mạch xanh (T060, 2026-12-09, 3636 test, 21 phút 17 giây) sau một lần đầu trượt hai test đếm token của gateway khi máy tải; chưa thử hai bản order-service thật.

### 20.4 Việc để lại cho 011 và ghi chú báo cáo

- **011 (đã làm, xem mục 21):** VNPay và IPN; hoàn tiền; phát `payment-events` (bên gửi dùng lại mô hình outbox); order-service dùng thư viện `event-consumer-common` để nhận sự kiện thanh toán và đồng bộ `orders.payment_status` (ĐM-12); bộ lập lịch tự hủy đơn quá hạn xác nhận; dùng các bảng VNPay và hoàn tiền của `payment_db` (`payment_transactions`, `refunds`; đã có trong `V1`, 010 chưa dùng).
- **Giao diện thanh toán** (012) và `notification-service`: chưa làm.
- **Ghi chú UC15 (1a) cho báo cáo:** `docs/dac-ta-use-case-chi-tiet-p4.md` UC15, mục "Luồng thay thế / ngoại lệ" cần thêm dòng đánh số **1a**: payment-service nhận `OrderCompleted` hoặc `OrderCancelled` của đơn COD khi chưa có bản ghi `payments` thì tạo bản ghi từ chính sự kiện đó (`PAID` kèm `paid_at` theo `occurredAt`, hoặc `CANCELLED`); `OrderCreated` đến muộn thấy bản ghi đã có thì bỏ qua (C2, FR-038). Tệp đặc tả đó chưa được sửa ở 010 và cũng chưa sửa ở 011 (danh sách chỗ cần đổi: `specs/011-vnpay-hoan-tien-qua-han/ket-qua.md`, mục "Chỗ cần đổi trong docs/ chưa sửa trong 011").
- Các mục cũ ghi "job phát outbox lên Kafka chưa làm" nay chỉ còn đúng cho `identity-service` và `restaurant-service`: 010 chỉ phát outbox của `order-service`; outbox của hai service kia vẫn chỉ được ghi (`PENDING`), chưa có bên nhận. Từ 011, outbox của `payment-service` cũng được phát (`payment-events`, mục 21).

## 21. Tính năng 011-vnpay-hoan-tien-qua-han: đã xong phần cài đặt, kiểm thử và smoke (2026-12-15)

Đặc tả, kế hoạch, hợp đồng và quickstart nằm ở `specs/011-vnpay-hoan-tien-qua-han/` (`contracts/payment-api.md`, `contracts/payment-events.md`, `contracts/contract-deltas.md`, `data-model.md`, `research.md` D145–D160). Số liệu thật, bảng đột biến, hạn chế: `ket-qua.md`, `giai-thich-kiem-thu.md`. Tính năng không đổi frontend (diff rỗng so với `main`). Hợp đồng `order-events` chỉ đổi **một giá trị**: `OrderCompleted.paymentStatus` của đơn COD là `PAID` thay vì `UNPAID`. Migration: payment-service thêm `V2` và `V3`; order-service **không** thêm migration (còn `V1`, `V2` của 008). Chưa xác nhận trên VNPay sandbox thật: chữ ký và tham số của `refund` và `querydr` (T126, do sinh viên làm); Mock đã chạy đủ.

### 21.1 Đã làm

| Hạng mục | Sản phẩm |
| --- | --- |
| Lấy liên kết thanh toán (payment-service) | `POST /payments/orders/{orderId}/payment-link` (mỗi lần một `payment_transactions` mới, liên kết hết hạn đúng `payment_deadline`, được lấy nhiều liên kết đến hết hạn) và `GET /payments/orders/{orderId}` (đọc trạng thái); chưa có bản ghi `payments` thì `200` với `paymentStatus = PREPARING` và `retryAfterSeconds`; bản ghi của khách khác thì `404 PAYMENT_NOT_FOUND`; qua Gateway chỉ vai trò `CUSTOMER` |
| IPN | `GET /vnpay/ipn` (đường công khai duy nhất của payment-service ở Gateway): ghi `vnpay_ipn_logs` cho mọi lần gọi, kiểm chữ ký HMAC-SHA512, tìm giao dịch theo `txn_ref`, đối chiếu số tiền; trả `RspCode` `00`, `01`, `02`, `04`, `97`, `99`; thành công khi `vnp_ResponseCode` = `00` **và** `vnp_TransactionStatus` = `00` |
| Điểm nối (b) | `PaymentResultService.apply` là nơi duy nhất cập nhật `payment_transactions` và `payments` theo kết quả thanh toán (thành công, thất bại, đến muộn, thành công thứ hai); khóa dòng `payments` bằng `FOR UPDATE`; lặp lại cùng kết quả thì không đổi gì |
| Adapter (điểm nối a) | Giao diện `PaymentGateway` (`createPaymentUrl`, `refund`, `queryTransaction`); `MockPaymentGateway` (mặc định, cùng bộ ký với VNPay) và `VnpayPaymentGateway` (gọi VNPay qua OpenFeign `VnpayApiClient`); `queryTransaction` cài ở cả hai nhưng 011 không có job hay đường HTTP nào gọi nó |
| Hoàn tiền (điểm nối c) | `RefundService.requestRefund` (chèn `refunds` `PENDING`, `ON CONFLICT DO NOTHING`), `execute(refundId)` (chạy ngay) và `executeDue(refundId, now)` (theo lịch); `RefundTrigger` gọi lần đầu sau khi commit, `RefundRetryScheduler` quét mỗi 5 giây; `N = 5` lần gọi (tính cả lần đầu), `T = 30 s`; lý do hoàn `CUSTOMER_CANCELLED`, `RESTAURANT_REJECTED`, `CONFIRMATION_TIMEOUT`, `LATE_PAYMENT` |
| Sự kiện `payment-events` | `PaymentCompleted`, `PaymentFailed`, `PaymentRefunded`, phát bằng outbox của payment-service (cùng mô hình outbox của 010) |
| order-service nhận sự kiện | `PaymentEventListener`, `PaymentEventHandler`, `OrderPaymentService` dùng `event-consumer-common` (module mới trong `pom.xml` của order-service): `PaymentCompleted` đưa đơn `PENDING_PAYMENT` sang `PENDING_CONFIRMATION` (đặt `payment_status = PAID`, `paid_at`, `confirm_deadline`); `PaymentFailed` hủy đơn `PAYMENT_FAILED`; `PaymentRefunded` đặt `payment_status = REFUNDED`, không đổi `status`, không ghi `order_status_history` |
| Đặt đơn VNPAY và máy trạng thái | Đơn VNPAY bắt đầu ở `PENDING_PAYMENT` với `payment_deadline` = lúc tạo + X (`ORDER_PAYMENT_TIMEOUT`, mặc định 10 phút); `OrderSystemTransitionService` và `SystemAction` (`PAYMENT_COMPLETED`, `PAYMENT_FAILED`, `PAYMENT_TIMEOUT`, `CONFIRMATION_TIMEOUT`); khách hủy được cả ở `PENDING_PAYMENT`; `complete` của đơn COD đặt `payment_status = PAID` |
| Bộ hủy đơn quá hạn (order-service) | `OrderExpiryScheduler` (`app.order.expiry.interval`, mặc định 10 s), `OrderExpiryService`, `ExpiryProperties`; hủy đơn `PENDING_PAYMENT` quá `payment_deadline` cộng ân hạn G (`PAYMENT_TIMEOUT`) và đơn `PENDING_CONFIRMATION` quá `confirm_deadline` (`CONFIRMATION_TIMEOUT`, không có G); mỗi đơn một giao dịch, chọn từng đơn bằng `FOR UPDATE SKIP LOCKED`, tối đa 50 đơn mỗi loại mỗi lượt; pool lập lịch 2 luồng; dùng hai chỉ mục có điều kiện đã có từ `V1` |
| Migration payment-service | `V2__vnpay_late_refund_reason_and_payment_deadline.sql`: `ck_refunds_reason` thêm `LATE_PAYMENT` (4 giá trị), thêm `payments.payment_deadline TIMESTAMPTZ` (cho phép NULL), cập nhật COMMENT; `V3__refunds_payment_id_index.sql`: `idx_refunds_payment` trên `refunds (payment_id)` (thêm sau khi đo `EXPLAIN`) |
| API Gateway | Route IPN chính thức (đường `/api/payment-service/vnpay/ipn`); `/vnpay/return` **không còn route công khai riêng** (D158): gọi không có token bị `401` (T129), và `vnp_ReturnUrl` trỏ thẳng về trang frontend, không qua Gateway; luật vai trò `CUSTOMER` cho `/api/payment-service/payments` và `/payments/**`; không giới hạn tốc độ ở route IPN (D158) |
| Phụ thuộc | payment-service thêm `spring-cloud-starter-openfeign` (5.0.4, Feign 13.6.1); order-service thêm `event-consumer-common`; không phiên bản nào ngoài BOM (`docs/phien-ban-cong-nghe.md` mục 12) |
| Script | `scripts/smoke-011.ps1` (V0–V9, chế độ host và container, thêm `-Expiry` cho V9); `scripts/smoke-008.ps1` sửa hai bước E8, E10; `scripts/clean-test-data.ps1` dùng lại để dọn dữ liệu thử |
| Kiểm thử tự động | `.\mvnw.cmd clean test` sau Phase 4, một lượt liền mạch (2026-12-15): BUILD SUCCESS, 27 phút 45 giây, **4230 test, 0 lỗi, 0 trượt, 4 bỏ qua**: `discovery-server` 2, `api-gateway` 558, `identity-service` 174, `restaurant-service` 2424, `event-consumer-common` 18, `order-service` 591 (420 → 554 → 591), `payment-service` 463 (bỏ qua 3 của `VnpaySandboxManualTest`, chỉ chạy khi đặt `VNPAY_SANDBOX=1`). Trước 011 là 3636 test |
| Đột biến (SC-011) | Lấy đúng tên và số từ `giai-thich-kiem-thu.md`: **M1** IPN không kiểm chữ ký; **M2** ký không mã hóa URL; **M3** bỏ đối chiếu số tiền; **M4** điều kiện thành công AND thành OR; **M5** bỏ kiểm trùng; **M6a** bỏ khóa dòng `payments`; **M6b** `complete` bỏ `status = 'PENDING'` (lần đầu sống sót, thêm hai test rồi đỏ); **M7a, M7b, M7c** đổi mã `02`, `04`, `01`; **M8** IPN thất bại đổi thanh toán đã `PAID`; **M9a, M9b** bỏ `ON CONFLICT ... DO NOTHING` và bỏ "chưa từng có lệnh hoàn"; **M10a, M10b** lệch số lần gọi hoàn tiền (4 lần và 2 lần); **M11a, M11b** `PaymentCompleted` bỏ `version` và bỏ `status`; **M12a, M12b, M12c** ngưỡng `<=` thành `<`, bỏ ân hạn G ở `PAYMENT_TIMEOUT`, thêm G vào `CONFIRMATION_TIMEOUT`; **M13a, M13b** bỏ `SKIP LOCKED` ở hai câu chọn; **M14** hồi sinh đơn đã hủy; **M15a** đơn lỗi không vào danh sách loại trừ của lượt (mục thêm ngoài `tasks.md`). Mọi đột biến đều làm test đỏ sau khi hoàn nguyên có mã băm bằng "trước" |
| `EXPLAIN` (T124) | PostgreSQL 16 trong container tạm, 100.000 dòng mỗi bảng chính; mọi truy vấn của 011 dùng chỉ mục; phát hiện `refunds` thiếu chỉ mục theo `payment_id` nên thêm `V3` (Seq Scan 0,44 ms và 0,62 ms thành Index Scan 0,03 ms và 0,08 ms); truy vấn của bộ hủy đơn quá hạn dùng Index Scan trên hai chỉ mục có điều kiện, không cần `V3` cho order_db |
| Smoke | Chế độ host (Mock): `.\scripts\smoke-011.ps1 -CheckDb -Expiry` **85/85**, 140 giây. Chế độ container (`docker compose --profile gateway up -d --build`): **85/85**, 128 giây. V9 (hủy đơn quá hạn) đạt ở cả hai chế độ với hạn thử 1 phút và G = 10 giây |
| Kiểm tay | T127 đến T129 đã làm: lịch hoàn tiền thật (T128, `N = 5`, `T = 30 s`) cho khoảng cách giữa các lần gọi 35,4 s, 29,2 s, 30,4 s, 25,6 s |
| Dọn dữ liệu thử | `clean-test-data.ps1 -Apply` (có sao lưu) hai lần; lần hai (20:22) xóa 1 tài khoản `smoke*` và dữ liệu `payment_db` của đơn 71–79; sau dọn `payments` 51, `payment_transactions` 0, `refunds` 0, `vnpay_ipn_logs` 2, `outbox_events` 0 |

### 21.2 Quyết định mới

Đầy đủ ở `specs/011-vnpay-hoan-tien-qua-han/research.md` D145–D160 và mục "Lệch so với spec" của `plan.md`. Các điểm cần nhớ:

| Mã | Quyết định |
| --- | --- |
| D145 | Chữ ký và tham số theo tài liệu VNPay hiện hành; các điểm tài liệu còn mơ hồ ghi thành U1–U8 trong `ket-qua.md` mục 5 (U1, U2, U5 là giả định chờ T126) |
| D146 | Bí mật chỉ đọc từ biến môi trường; `vnpay_ipn_logs.query_params` chỉ giữ tham số `vnp_`, tối đa 30, mỗi giá trị cắt 200 ký tự, `vnp_TmnCode` che thành `***`; `last_error` của lệnh hoàn chỉ ghi mã hoặc tên lớp lỗi |
| D147 | Ba điểm nối cho phần củng cố sau 011 (`cat-giam-pham-vi` mục 7.3.1): `PaymentGateway.queryTransaction`, `PaymentResultService.apply`, `RefundService.execute` và `executeDue`; Mock dùng cùng `VnpaySigner` với VNPay |
| D148 | Một lớp thuần `VnpaySigner`: chuỗi truy vấn mã hóa bằng `URLEncoder` (US_ASCII) cho `pay` và IPN, chuỗi nối `\|` cho `refund` và `querydr`; kiểm chữ ký so sánh thời gian không đổi |
| D149 | Mỗi lần lấy liên kết là một giao dịch mới; liên kết hết hạn đúng `payment_deadline`, **không** cộng ân hạn G; chưa có bản ghi `payments` thì `200 PREPARING`, không phải `404` |
| D150, D151 | IPN chỉ kiểm chữ ký, tìm giao dịch, đối chiếu số tiền rồi gọi `PaymentResultService.apply`; thành công là **AND** của `vnp_ResponseCode` và `vnp_TransactionStatus` (lệch so với spec, ghi ở `plan.md`); IPN thành công đến sau khi đơn đã hủy thì hoàn tiền toàn bộ với lý do `LATE_PAYMENT` |
| D152 | payment-service nhận `order-events` của đơn VNPAY và tạo `payments` (kèm `payment_deadline` chép từ `OrderCreated`); `OrderCancelled` đến trước `OrderCreated` thì tạo `payments` `CANCELLED` không có hạn; `V2` thêm `LATE_PAYMENT` và `payment_deadline` |
| D153 | `retry_count` **tính cả lần gọi đầu**: `N = 5` nghĩa là Adapter bị gọi đúng 5 lần, rồi `FAILED`, `payments` giữ `PAID`. Lịch **tuyệt đối**: lần thứ `k` đến hạn tại `requested_at + (k−1)×T`; `T` là nhịp của lịch, không phải khoảng chờ tối thiểu giữa hai lần thử (đo thật có khoảng cách thấp hơn `T`). Không tự tạo lại lệnh hoàn đã `FAILED` |
| D154, D155 | Hợp đồng `payment-events` và bộ phát outbox của payment-service; order-service nhận bằng Idempotent Consumer, đơn không tồn tại thì bỏ qua có cảnh báo |
| D156 | Máy trạng thái thêm `SystemAction`; mọi bước là một câu `UPDATE ... WHERE status = :cũ AND version = :v`; `PaymentRefunded` chỉ đổi `payment_status`; đơn đã hủy không được hồi sinh (M14) |
| D157 | Bộ hủy đơn quá hạn: mỗi đơn một giao dịch, chọn từng đơn bằng `ORDER BY deadline LIMIT 1 FOR UPDATE SKIP LOCKED`; ngưỡng `now ≥ payment_deadline + G` (G mặc định 30 giây, `ORDER_PAYMENT_GRACE`), **ân hạn G chỉ cho `PAYMENT_TIMEOUT`**; `CONFIRMATION_TIMEOUT` dùng hạn lưu trên đơn, không G; X và Y đọc lúc tạo đơn rồi lưu thành hạn trên đơn; đơn lỗi không tính vào `batch-size` và bị loại khỏi lượt chạy đó (M15a) |
| D158 | Gateway: bỏ `/vnpay/return` khỏi route và đường công khai; giữ không giới hạn tốc độ cho IPN (rủi ro: `vnpay_ipn_logs` đầy, ghi ở hạn chế); thêm luật vai trò cho payment-service |
| D159 | Chiến lược kiểm thử, đột biến M1–M14 (và M15a), smoke hai chế độ, dọn dữ liệu |
| D160 | Mọi test hoặc script cũ bị sửa đều nằm trong bảng D160; phụ thuộc mới không có phiên bản nào ngoài BOM (tra ở `docs/phien-ban-cong-nghe.md` mục 10 và 12) |
| Thêm | Pool lập lịch order-service đặt `spring.task.scheduling.pool.size: 2` để một lượt quét chậm của bộ hủy đơn không làm bộ phát outbox chậm theo (`SchedulingPoolTest`); `ErrorCode.PAYMENT_METHOD_NOT_SUPPORTED` giữ trong enum nhưng không còn phát |

### 21.3 Hạn chế đã biết

Ghi đầy đủ ở `specs/011-vnpay-hoan-tien-qua-han/ket-qua.md` mục 7. Tóm tắt:

- **Lưu ý khi triển khai:** lần đầu bộ hủy đơn quá hạn được bật trên một database đang có đơn tồn đọng, nó hủy **hết** đơn quá hạn trong một lượt. Đã quan sát ngày 2026-12-15 lúc 12:45 UTC: đơn 59 và 66 bị hủy `PAYMENT_TIMEOUT`, đơn 60 và 69 bị hủy `CONFIRMATION_TIMEOUT` (đơn tạo từ 06:20 đến 07:51 UTC). payment-service nhận `OrderCancelled` và tạo bốn `payments` `CANCELLED` không có hạn vì chưa có bản ghi nào. Trước khi bật ở môi trường có dữ liệu cũ, kiểm số đơn quá hạn hoặc chấp nhận hủy hàng loạt.
- Lệnh hoàn `FAILED` không tự tạo lại và chưa có công cụ chạy lại; trong lúc đó `payments` vẫn `PAID`.
- Không theo dõi tình trạng tất toán sau khi VNPay nhận lệnh hoàn.
- Lịch hoàn theo mốc tuyệt đối: sau khi payment-service ngừng lâu hơn `(N−1)×T` khi còn lệnh `PENDING`, các lần thử còn lại nối nhau theo chu kỳ quét (5 giây) rồi `FAILED` nhanh, không có khoảng chờ `T` giữa chúng.
- Route IPN không giới hạn tốc độ nên `vnpay_ipn_logs` có thể đầy; dọn bằng `clean-test-data.ps1` ở dev, Nginx và giới hạn ở tuần 11.
- Trang giả lập Mock thuộc 012; `paymentDeadline` chưa có trong `OrderDetail` (012 lấy từ `GET /payments/orders/{orderId}`). **Cập nhật 2026-12-17:** Trang giả lập Mock và giao diện thanh toán đã làm ở 012, xem mục 22; `paymentDeadline` vẫn không có trong `OrderDetail` (012 lấy từ `GET /payments/orders/{orderId}`).
- Bộ hủy đơn quá hạn: một lượt có thể thử lại mỗi đơn lỗi một lần, nên chi phí tăng theo số đơn lỗi; hai luồng của pool lập lịch chỉ đủ cho hai bộ `@Scheduled` hiện có, thêm bộ thứ ba chạy lâu thì phải tăng.
- Bộ hủy đơn quá hạn chỉ hủy đơn; hoàn kho Flash Sale (UC40.1) chưa làm ở 011.
- Dữ liệu thử còn lại: `scripts/clean-test-data.ps1` không dọn `order_db` (đơn 59–79 của các khách thử đã xóa khỏi `identity_db`) và `vouchers.used_count`; còn 7 bản ghi `payments` của 5 khách không còn trong `identity_db` (321, 330, 332, 333, 334) và 2 nhật ký IPN mồ côi (ca mã lạ ở smoke V4, không xóa được theo `txn_ref` theo thiết kế).
- T126 (thử VNPay sandbox thật: `refund`, `querydr`, U1, U2, U5) do sinh viên làm, **chưa xác nhận**; `refund` và `queryTransaction` của cổng VNPay thật chưa tính là xong.

### 21.4 Việc để lại

- **Giao diện thanh toán** (012) và `notification-service`: chưa làm. **Cập nhật 2026-12-17:** giao diện thanh toán (012) đã làm, xem mục 22; `notification-service` vẫn chưa làm.
- **Ba việc củng cố sau 011** (`docs/cat-giam-pham-vi.md` mục 7.3; làm sau khi 011 gộp vào `main`, trước 012): (1) `Idempotency-Key` cùng khóa khác thân thì trả `409` (order-service); (2) job đối soát giao dịch treo, dùng lại `PaymentGateway.queryTransaction` và `PaymentResultService.apply` (payment-service); (3) API Admin chạy lại hoàn tiền `FAILED`, dùng lại `RefundService.execute` (payment-service). Ba điểm nối cần cho các việc này đã có ở 011 (mục 7.3.1).
- **Số migration kế tiếp:** order-service vẫn ở `V2` (011 không thêm), payment-service ở `V3`.

#### Ứng viên bổ sung (chưa vào 7.3)

Hai việc dưới đây là **đề xuất của quá trình review 011**, **chưa** có trong `docs/cat-giam-pham-vi.md` mục 7.3; sinh viên quyết định có đưa vào hay không:

1. **Cột "lần thử kế tiếp" cho lịch hoàn tiền (cần `V4` của payment-service):** tính mốc kế từ lần thử trước (`last_attempt_at + T`) thay vì mốc tuyệt đối `requested_at + (k−1)×T`, hoặc chấp nhận hành vi hiện tại. Cùng nhóm với việc chạy lại hoàn tiền `FAILED`.
2. **Dọn `order_db` và `vouchers.used_count`** của các khách thử đã xóa khỏi `identity_db` (mở rộng `scripts/clean-test-data.ps1` hoặc làm bằng SQL có sao lưu).

## 22. Tính năng 012-giao-dien-thanh-toan: đã xong phần cài đặt, kiểm thử, smoke và ảnh duyệt (2026-12-17)

Đặc tả, kế hoạch, hợp đồng và quickstart nằm ở `specs/012-giao-dien-thanh-toan/` (`spec.md`, `plan.md`, `research.md` D161–D185, `data-model.md`, `contracts/payment-api-delta.md`, `contracts/error-messages-delta.md`, `contracts/ui-routes-delta.md`, `quickstart.md`, `tasks.md`). Số liệu thật, bảng SC-001 đến SC-012, hạn chế và các điểm lệch so với ảnh tham chiếu: `specs/012-giao-dien-thanh-toan/ket-qua.md` (mục 16 là bản tổng hợp, mục 17 là kết quả `speckit-converge`, mục 18 là kiểm cuối). 012 là tính năng **giao diện** cho khách hàng; backend chỉ đổi đúng hai chỗ ghi ở mục 22.1. Không có migration mới (012 không thêm tệp `V*.sql` nào; theo `research.md` D183, nếu về sau cần thì payment-service kế tiếp là `V5`), không thêm gói npm, Gateway, order-service và database không đổi, hợp đồng của 008 đến 011 không đổi. Chưa thử trên cổng VNPay thật: giao diện chạy với Mock; chế độ `PAYMENT_PROVIDER=vnpay` chỉ có test tự động và `smoke-012 -ExpectNoMock`, sinh viên chưa kiểm tay.

### 22.1 Đã làm

| Hạng mục | Sản phẩm |
| --- | --- |
| Thay đổi backend 1: đường Mock (payment-service) | `POST /payments/orders/{orderId}/mock-result` (thân `outcome` là `SUCCESS` hoặc `FAILED`), **chỉ tồn tại khi `PAYMENT_PROVIDER=mock`** (`ConditionalOnMockPayment`, `MockPaymentController`, `MockPaymentService`); tự dựng tham số IPN, ký rồi gọi `PaymentResultService.apply` trong tiến trình (không gọi HTTP vòng ngoài), nên cùng luồng với IPN có chữ ký; chủ đơn mới gọi được (người khác nhận `404 PAYMENT_NOT_FOUND`); giao dịch đã xử lý thì `409 PAYMENT_NOT_PENDING`; khi `vnpay` đường này trả `404 NOT_FOUND`. Luật vai trò `CUSTOMER` của Gateway cho `/payments/**` phủ sẵn đường này (D163) |
| Thay đổi backend 2: `paymentRemainingSeconds` | Trường mới của `GET /payments/orders/{orderId}`, đặt ngay sau `paymentDeadline`; số giây còn lại đến hạn do server tính (cắt phần thập phân, tối thiểu 0), `null` khi không còn chờ thanh toán hoặc đơn COD; theo mẫu `confirmRemainingSeconds` của 008 (D166). Không đổi trường cũ, mã lỗi hay `OrderDetail` |
| Giao diện P1: trả tiền VNPay đến trang kết quả | Chọn COD hoặc VNPay ở trang đặt hàng (COD chọn sẵn); `PaymentStartPanel` lấy liên kết đúng một lần rồi chuyển cả trang sang cổng, liên kết chỉ nằm trong biến cục bộ (D170, D172); trang kết quả `/thanh-toan/ket-qua` quyết kết quả từ `GET /payments/orders/{orderId}`, bỏ qua mọi tham số `vnp_*` trên địa chỉ, hỏi lại mỗi 2 giây trong 60 giây, dừng khi tab ẩn, có "Kiểm tra lại"; trang Mock `/thanh-toan/cong-gia-lap` (mã đơn từ `sessionStorage`, số tiền và đồng hồ từ server); mã đơn chờ kết quả chỉ ở `sessionStorage` khóa `giaodoan.payment.pendingOrder.v1` (D171) |
| Giao diện P2: đơn chờ thanh toán | Chip "Chờ thanh toán" và hàng nổi bật ở "Đơn của tôi"; `PaymentCountdown` (hạn từ `paymentRemainingSeconds`), `PayButton` ("Thanh toán" lấy liên kết mới), `CancelOrderDialog` cho đơn chờ thanh toán, tiến trình đơn VNPAY bảy bước có giờ "Đã thanh toán" lấy từ `paidAt` của payment-service, tự chuyển "Đã hủy" khi quá hạn mà khách không cần thao tác; `useOrders` và `usePayment` làm mới có điều kiện (D169, D173, D174, D175) |
| Giao diện P3: trạng thái thanh toán và hoàn tiền | Khối `RefundCard` với ba trạng thái "Đang hoàn tiền", "Đã hoàn tiền", "Chưa hoàn được" (nhãn chỉ ở `lib/status.ts`), câu giải thích thanh toán đến muộn, "Chưa hoàn được" chỉ là chữ không liên kết; làm mới payments 5 giây đến khi lệnh hoàn ở trạng thái cuối; đơn COD không bao giờ gọi payment-service (D176) |
| Câu lỗi và hợp đồng | Năm mã `PAYMENT_*` (`PAYMENT_NOT_ONLINE`, `PAYMENT_NOT_PENDING`, `PAYMENT_EXPIRED`, `PAYMENT_NOT_CONFIGURED`, `PAYMENT_NOT_FOUND`) có câu tiếng Việt riêng ở `lib/commerceErrors.ts` (D177); ba hợp đồng bổ sung ở `contracts/`; hai tuyến mới có ở `router.tsx` và ở bảng trang của `docs/frontend-quy-luat-giao-dien.md` |
| Sửa nhỏ sau khi chụp ảnh (mục 14 của `ket-qua.md`) | Khi đơn VNPAY tự sang trạng thái cuối lúc khách đang xem, trang chi tiết hỏi lại payments đúng một lần, nên câu "Đơn đã bị hủy và bạn chưa bị trừ tiền." và kết quả hoàn tiền hiện ngay; thêm 5 test (cụm F) |
| Script | `scripts/smoke-012.ps1` (V0–V7; `-ExpectNoMock` chạy V0 và V7 khi `PAYMENT_PROVIDER=vnpay`); `scripts/seed-payment-states.ps1` (7 đơn VNPAY mẫu ở các trạng thái thanh toán qua Gateway, in lệnh dọn chứ không tự chạy); `smoke-011.ps1` giữ nguyên, vẫn đạt |
| Kiểm thử tự động | Frontend **542 → 921 test** (34 → 57 tệp; +155 ở Phase 2, +78 ở Phase 3, +86 ở Phase 4, +17 sửa nhỏ, +38 ở Phase 5, +5 sau sửa ở mục 14), lint 0 cảnh báo, `tsc` sạch, build đạt; payment-service **560 → 623 test** (+63), 0 lỗi, 3 bỏ qua như trước. Số của lần chạy kiểm cuối (T081) ở `ket-qua.md` mục 18 |
| Đột biến (SC-011) | Đúng một đột biến **M1** (`ConditionalOnMockPayment`, `havingValue = "mock"` đổi thành `"vnpay"`): 40 test chạy, **28 đỏ** (26 ở `MockPaymentControllerTest`, 2 ở `MockEndpointAbsentWhenVnpayTest`), không ca nào sống sót; hoàn nguyên đúng mã băm, chạy lại 40 test xanh |
| `EXPLAIN` (T024) | `findLatestPending` dùng `Index Scan using idx_payment_transactions_payment`, thực thi 0,047 ms, 11 buffer, trên 30.000 dòng `payment_transactions`; không quét tuần tự; không cần `V5` |
| Smoke | `smoke-011.ps1` **44/44** (32 giây) và `-Expiry` **70/70** (471 giây; V9a hạn thanh toán đến `CANCELLED` 16,8 giây, cận 35 giây); `smoke-012.ps1` **26/26** (21 giây) ở `mock`, `-ExpectNoMock` **12/12** (10 giây) ở `vnpay`; `seed-payment-states.ps1` hai lần, mỗi lần 32 bước, 0 trượt |
| Ảnh chụp và duyệt | 33 ảnh 1280×800 ở `specs/012-giao-dien-thanh-toan/anh/`, đã mở xem từng ảnh, sinh viên duyệt (T074); đối chiếu số tiền với JSON của server (T075) 13 hàng, 0 chỗ lệch |
| Tiêu chí thành công | SC-001 đến SC-012: kết quả và bằng chứng từng tiêu chí ở `ket-qua.md` mục 16.4 (đếm cuối cập nhật ở mục 18) |

### 22.2 Quyết định mới

Đầy đủ ở `specs/012-giao-dien-thanh-toan/research.md` D161–D185. Các điểm cần nhớ:

| Mã | Quyết định |
| --- | --- |
| D161, D162 | Đường Mock là `POST /payments/orders/{orderId}/mock-result` dưới `/payments/**`; chỉ tồn tại khi `PAYMENT_PROVIDER=mock`, kiểm bằng điều kiện bean có điều kiện theo thuộc tính |
| D163 | Gateway, order-service, database và hợp đồng cũ không đổi; luật vai trò `CUSTOMER` hiện có của Gateway phủ sẵn đường Mock |
| D164 | Đường Mock tự dựng tham số IPN, ký và gọi đúng dịch vụ xử lý IPN trong tiến trình |
| D165 | Biến `PAYMENT_MOCK_PAY_URL` đổi địa chỉ gốc của liên kết Mock (xem D185 bên dưới) |
| D166 | `paymentRemainingSeconds` theo mẫu `confirmRemainingSeconds` của 008 |
| D167 | Trang Mock ở `/thanh-toan/cong-gia-lap`; lấy mã đơn từ `sessionStorage` và số tiền từ `GET /payments/orders/{orderId}`, không phân tích `vnp_*` |
| D168 | Trang kết quả ghép hai lời gọi: payments quyết kết quả, `GET /orders/{orderId}` chỉ để hiển thị (lỗi thì bỏ các dòng đó) |
| D169 | Nhịp hỏi và ngân sách yêu cầu: kết quả 2 giây trong 60 giây, thử lại `PREPARING` tối đa 15 giây, đơn 5 giây; thấp hơn nhiều giới hạn khoảng 10 yêu cầu mỗi giây của Gateway (đo ở `OrdersPage`: 10 hàng chờ thanh toán, một chu kỳ 5 giây có đúng 10 lời gọi payments và 1 lời gọi danh sách, 2,2 yêu cầu mỗi giây) |
| D170, D172 | Chuyển cả trang sang liên kết thanh toán mà liên kết không vào `sessionStorage`, `localStorage`, bộ nhớ đệm truy vấn, trạng thái định tuyến hay nhật ký; `useStartPayment` không dùng `useMutation`; khóa nút trong lúc chờ |
| D171 | Mã đơn chờ kết quả ở `sessionStorage` (khóa `giaodoan.payment.pendingOrder.v1`) |
| D173 đến D176 | "Đơn của tôi" và chi tiết đơn VNPAY (chip, hàng chờ, đếm ngược, bảy bước, hủy đơn chờ thanh toán), khối hoàn tiền và nhãn |
| D177 | Câu lỗi tiếng Việt của năm mã `PAYMENT_*` và ba ngữ cảnh `payment`, `paymentStatus`, `mockPayment` |
| D178, D179 | Danh sách sửa nhỏ ở mã 009 và chiến lược kiểm thử |
| D180, D181 | Một đột biến duy nhất M1; dữ liệu cho ảnh chụp, script và smoke |
| D182, D183 | Chia Phase và ngưỡng tách; danh sách không đổi và không thêm (không migration, không gói npm, giao diện không viết cứng số phút) |
| D184 | Hạn chế đã biết (mục 22.3) |
| D185 | Mặc định `PAYMENT_MOCK_PAY_URL` **khác nhau giữa `application.yml` và `docker-compose.yml`**: `application.yml` giữ `https://mock.vnpay.invalid/paymentv2/vpcpay.html` (hai test của 011 khẳng định giá trị này); `docker-compose.yml` đặt mặc định `http://localhost:5173/thanh-toan/cong-gia-lap`. Chạy bằng container thì liên kết Mock trỏ thẳng tới trang Mock của giao diện, không cần đặt biến. **Chạy payment-service từ IDE phải tự đặt biến `PAYMENT_MOCK_PAY_URL=http://localhost:5173/thanh-toan/cong-gia-lap` (nếu muốn thử với giao diện), cùng VM option `-Duser.timezone=UTC` (mục 5.6)**; không đặt thì giữ địa chỉ `.invalid` đúng hành vi của 011. Biến chỉ có tác dụng khi `PAYMENT_PROVIDER=mock`; `.env.example` ghi chú cả hai mặc định |

Thêm: câu "chưa bị trừ tiền" có hai dạng cùng tồn tại ở chi tiết đơn ("Đơn đã bị hủy và bạn chưa bị trừ tiền." cho `PAYMENT_FAILED` và `PAYMENT_TIMEOUT`; "Bạn chưa bị trừ tiền cho đơn này." cho lý do hủy khác), không bao giờ hiện cả hai.

### 22.3 Hạn chế đã biết

Ghi đầy đủ ở `specs/012-giao-dien-thanh-toan/ket-qua.md` mục 16.5 (D184). Tóm tắt:

- **Trả hai lần ở hai liên kết:** mỗi lần "Thanh toán" là một giao dịch mới (FR-121 của 011); VNPay có thể trừ tiền hai lần, hệ thống chỉ ghi nhận một và ghi cảnh báo, không tự hoàn.
- Mã đơn chỉ ở `sessionStorage` của một tab: mở trang kết quả ở tab hay trình duyệt khác thì thấy "Không xác định được đơn".
- Đồng hồ đếm ngược chỉ chính xác đến lần hỏi gần nhất (tối đa 5 giây khi tab vừa hiện lại); server vẫn quyết định hủy.
- Sau khi đơn hủy mà payments `CANCELLED` hoặc `FAILED`, giao diện ngừng hỏi: tiền về muộn sau đó chỉ hiện khối hoàn tiền khi khách tải lại trang.
- Mock chọn giao dịch `PENDING` mới nhất nếu khách có hai liên kết (chỉ ở Mock).
- Bản phát hành chạy `vnpay` vẫn chứa trang Mock (không hoạt động: backend trả `404`, trang nói cổng thử nghiệm không bật).
- Tám chip lọc đơn có thể xuống hàng ở cửa sổ hẹp hơn 1280px (ngoài phạm vi).
- Hạn thanh toán, ân hạn và hạn quán xác nhận là cấu hình backend; giao diện không biết giá trị.
- Khóa ký ban đầu 64 ký tự của sinh viên chưa khôi phục: lúc chạy smoke, payment-service được dựng lại bằng khóa 32 ký tự của cửa sổ làm việc (`ket-qua.md` mục 12).
- Chế độ `PAYMENT_PROVIDER=vnpay` chưa được sinh viên kiểm tay; `refund` và `querydr` của VNPay thật vẫn chưa xác nhận (T126 của 011).
- Một số kịch bản chưa có bằng chứng trình duyệt với dữ liệu thật (quán không xác nhận kịp, khách hủy sau khi đã trả; chỉ có test tự động và `smoke-011` V9b) và chưa đo đầu cuối "10 giây" của SC-004 (`ket-qua.md` mục 16.4).
- Lệch có chủ đích so với ảnh tham chiếu và hai lệch đã biết ("Chưa hoàn được": huy hiệu hòa vào nền thẻ; khối lỗi tải của trang kết quả căn lề trái hơn): `ket-qua.md` mục 16.6.
- Test hết giờ 5 giây của Vitest khi máy bận: ba lần ghi lại, đều xanh khi chạy lại.
- Dữ liệu thử còn lại ở `order_db` và `payment_db` (khách `mau.khach01` và các khách `smoke*`); lệnh dọn đã in trong `ket-qua.md` mục 12, 13, 15; chưa chạy.

### 22.4 Việc để lại

- Các việc ghi ở mục 21.4 (ba việc củng cố sau 011 và hai ứng viên bổ sung): 012 không đụng đến. Mục 21.4 viết lúc 011 xong nên có thể đã lỗi thời so với mã hiện tại (payment-service hiện có thêm `V4__payment_transactions_reconcile.sql` và gói `reconcile`, order-service có `V3__order_request_fingerprint.sql`); phần đó không thuộc 012 và chưa được cập nhật ở đây.
- `notification-service`: chưa làm.
- **Số migration kế tiếp:** 012 không thêm migration; `research.md` D183 ghi payment-service kế tiếp là `V5`.
- Sinh viên kiểm tay chế độ `PAYMENT_PROVIDER=vnpay` và thử VNPay sandbox thật (T126 của 011) khi có điều kiện.

## 23. Tính năng 013-fs-phien: đã xong phần cài đặt, kiểm thử và tài liệu (2026-12-22)

Đặc tả, kế hoạch, hợp đồng và quickstart nằm ở `specs/013-fs-phien/` (`spec.md`, `plan.md`, `research.md` D186–D204, `data-model.md`, `contracts/`, `quickstart.md`, `tasks.md`). Số liệu thật, đối chiếu FR/SC, đột biến và hạn chế đã biết: `specs/013-fs-phien/tinh-nang-013-ket-qua.md`; cách kiểm thử và bảng truy vết SC: `specs/013-fs-phien/giai-thich-kiem-thu.md`.

### 23.1 Đã làm

- Module mới `flashsale-service` (cổng ứng dụng 8092, cổng quản trị 8093 không publish ra ngoài Docker; `flashsale_db` do Flyway `V1` tạo sẵn từ trước).
- Admin: tạo, sửa, hủy, xem phiên, kèm chống chồng khung giờ ở hai tầng (UC34); duyệt và từ chối đăng ký (UC35.1, UC35.2). Merchant: xem phiên mở đăng ký, đăng ký món, xem đăng ký của mình (UC27).
- Nạp suất vào Redis bằng hai script Lua chỉ tạo khóa còn thiếu (`fs:session`, `fs:item`, `fs:stock`), không bao giờ ghi đè tồn kho; bỏ qua món đã nạp; kiểm lại qua `order-lookup` theo lô tối đa 31 mã (UC39).
- Bộ lập lịch mở, đóng, đóng bù và dọn khóa mồ côi; mở phiên ghi dòng outbox `FlashSaleSessionStarted` cùng giao dịch (UC39, UC39.1).
- Đường công khai `GET /sessions` cho khách, không đăng nhập (UC05).
- Gateway thêm hai luật vai trò (`/admin` cho ADMIN, `/merchant` cho MERCHANT) và một đường công khai; `specs/008-order-service/contracts/restaurant-internal-api.md` cập nhật hai thao tác theo FR-402.
- Script `scripts/smoke-013.ps1` (đã viết và đã chạy một lần ở chế độ Docker ngày 2026-12-23: 34 bước kiểm, 34 đạt, 0 trượt); `docker-compose.yml` thêm hai biến `FLASHSALE_LIFECYCLE_INTERVAL` và `FLASHSALE_PRELOAD_WINDOW`.

### 23.2 Quyết định đã chốt

- Cổng 8092 và 8093; `interval` 5 giây, `preload-window` 5 phút, `batch-size` 20, `lookup-batch-size` 31, `scheduled-limit` 10 (D186, D187, D191, D204: sinh viên đã duyệt).
- **Không `V2`** và không sửa `V1` (D203). Các truy vấn nóng dùng chỉ mục có sẵn (đã kiểm bằng `EXPLAIN`).
- Đường công khai chỉ `GET /sessions` (đúng một mẫu ở Gateway, không ký tự đại diện); các phương thức khác trả `405`.
- Quyết định kỹ thuật chính: cập nhật có điều kiện thay cho khóa dòng khi hai bản service cùng chạy (D190, D192); giao dịch mở theo thứ tự cập nhật có điều kiện, ghi outbox, kiểm lại tập đăng ký `APPROVED` (D196); khi Redis lỗi, phiên `ACTIVE` trả `itemsAvailable: false` và `items: []` (D200).
- Không Kafka ở 013: không `spring-kafka`, không bộ phát outbox.

### 23.3 Quy ước cho spec 014 (chép từ `contracts/redis-keys.md` mục 4)

1. `fs:session` **không có `status`**: 014 quyết trạng thái phiên bằng thời gian (`startAt <= now < endAt`) và/hoặc database; không giả định `fs:session` của phiên đã hủy đã bị xóa (có thể tồn tại tối đa một nhịp quét).
2. **Không tin `fs:item` đứng một mình**: kiểm phiên của món còn trong khung giờ trước khi trừ suất.
3. `fs:stock` ≥ 0; 014 không để về âm; khóa vẫn tồn tại khi về `0` (013 coi `"0"` là đã nạp).
4. Đường mua của 014 **không được** nằm dưới `/sessions` hay trùng mẫu công khai của Gateway.
5. Khóa mất giữa phiên `ACTIVE` là **sự cố vận hành** (013 không nạp lại sau khi phiên mở): 014 phải từ chối mua, không tự tạo lại khóa.

### 23.4 Việc sinh viên chạy tay (trạng thái hiện tại)

- Đột biến M1 đến M8: đã chạy và ghi kết quả (2026-12-22; M5 chỉ biến thể (a) bắt buộc, biến thể (b) tùy chọn chưa làm).
- `scripts/smoke-013.ps1`: đã chạy một lần (2026-12-23), 34 bước kiểm, 34 đạt, 0 trượt; dữ liệu thử còn giữ lại (phiên 1, đăng ký 1 và 2).

### 23.5 Hạn chế đã biết và việc để lại

Hạn chế đã biết (ảnh món không phải bản chụp, món đã nạp không bị rút khỏi Redis nếu sau đó bị gỡ, khóa mồ côi tối đa một nhịp quét, dòng outbox tích lại tới 014, mạch `order-lookup` dùng chung, `fs:session` không có `status`, nạp trước có thể bỏ đói phiên xa hơn khi có hơn `batch-size` phiên trong cửa sổ) nằm ở mục 9 của `specs/013-fs-phien/tinh-nang-013-ket-qua.md`. Việc để cho 014: bộ phát outbox lên topic `flashsale-events`, xử lý các dòng `FlashSaleSessionStarted` đã tích lại, giữ suất và đường mua. **Số migration kế tiếp của flashsale-service:** `V2` (013 không thêm migration).

## 24. Tính năng 014-fs-giu-suat: đã xong phần cài đặt, kiểm thử và smoke (2026-12-25)

Đặc tả, kế hoạch, hợp đồng và quickstart nằm ở `specs/014-fs-giu-suat/`. Số liệu, đột biến và hạn chế: `tinh-nang-014-ket-qua.md`; bảng truy vết yêu cầu: `giai-thich-kiem-thu.md` (cùng thư mục). Rà yêu cầu T092 đã xong. Còn mở: `/speckit-converge`.

### 24.1 Đã làm

- Khách giữ suất qua `POST /reservations` (Gateway: `/api/flashsale-service/reservations`, chỉ `CUSTOMER`): script Lua kiểm và trừ suất trong một lần gọi, rồi một giao dịch ghi lượt giữ, tăng `sold_quantity` và ghi outbox `FlashSaleReserved` (UC16, phần flashsale-service).
- Lỗi ghi cơ sở dữ liệu: đọc lại lượt giữ có hàng rào khóa dòng, chỉ hoàn tác Redis khi chắc chắn không có lượt giữ.
- Bảo vệ khi tải cao: Gateway giới hạn 2 yêu cầu/giây, dồn 5, theo từng khách; Bulkhead 20 yêu cầu đồng thời mỗi bản service.
- Bộ phát outbox lên topic `flashsale-events` (3 partition). Dòng `FlashSaleSessionStarted` tồn từ 013 đã được phát.
- Smoke `scripts/smoke-014.ps1 -StopKafka` do sinh viên chạy tay (2026-12-25): 31 bước kiểm, 31 đạt; chạy trước D223, với giới hạn mặc định 2 và 5. Mọi đột biến đã chạy và làm test đỏ.

### 24.2 Quyết định đã chốt (D205–D223)

- **Khung giờ kiểm trong Lua, phiên `ACTIVE` kiểm lại trong giao dịch** (D207, D209); phiên không `ACTIVE` thì hoàn tác Redis và từ chối.
- **Đọc lại trước khi hoàn tác** (D210, D211); không đọc lại được thì không hoàn tác, chấp nhận suất kẹt tạm thời thay vì bán vượt.
- **`FlashSaleReserved` mang đủ dữ liệu tạo đơn, trừ phí giao**; 015 tự tra phí giao (D213).
- **Bộ phát sao mẫu từ order-service**, nhưng nhật ký không in nội dung thông điệp vì có dữ liệu cá nhân (D215).
- **Không có `V2`** (D216): câu chọn lô 61,0 đến 90,3 ms ở 200.000 dòng, dưới ngưỡng 150 ms. **Số migration kế tiếp của flashsale-service vẫn là `V2`.**
- **Gateway kiểm giới hạn đường mua lúc khởi động** (D223): cần `FLASHSALE_PURCHASE_RATE` ≥ 1 và `FLASHSALE_PURCHASE_BURST` ≥ `FLASHSALE_PURCHASE_RATE`, sai thì không khởi động. Trước đó `rate` 5, `burst` 2 làm mất hẳn giới hạn mà không có cảnh báo.
- Dependency mới: `spring-boot-starter-kafka` và `testcontainers-kafka`, phiên bản theo BOM (D220; `docs/phien-ban-cong-nghe.md` mục 14).

### 24.3 Hạn chế đã biết

Chi tiết ở mục 6 của `tinh-nang-014-ket-qua.md`: suất có thể kẹt trên Redis khi service chết giữa chừng (A10); khoảng 5 giây đầu phiên khách có thể nhận "phiên chưa mở"; lượt giữ quá hạn chưa được hoàn kho; service khởi động lại giữa phiên đang `ACTIVE` có thể trả `503` cho lượt mua đầu (chưa đo trên service thật); câu chọn lô outbox chậm dần theo số dòng `SENT`.

### 24.4 Việc chuyển sang 015

- Bên nhận `FlashSaleReserved` ở order-service theo mục 4 của `contracts/flashsale-reserved-event.md` (FR-131): bỏ qua lượt giữ có `expiresAt` đã qua; chống trùng theo `eventId` và mã giữ chỗ; bỏ qua loại sự kiện không biết; không giả định thứ tự; tự tra phí giao.
- Hoàn kho, xử lý lượt giữ quá hạn, chuyển trạng thái `ORDERED`, đối soát khi đóng phiên, xóa khóa Redis (D222).

## 25. Tính năng 015-fs-don-hoan-kho: xong P1 và P2, chưa làm đối soát (2026-12-26) (đối soát: xem mục 26)

Đặc tả, kế hoạch, hợp đồng và quickstart nằm ở `specs/015-fs-don-hoan-kho/`. Số liệu, đột biến và hạn chế: `tinh-nang-015-ket-qua.md`; bảng truy vết: `giai-thich-kiem-thu.md` (cùng thư mục).

### 25.1 Đã làm

- order-service tạo đơn Flash Sale từ `FlashSaleReserved`: đúng một đơn cho một lượt giữ, bỏ qua lượt đã quá hạn, thanh toán VNPay như đơn thường. Thêm đường nội bộ tra đơn theo mã giữ chỗ.
- flashsale-service nhận `order-events`: lượt giữ sang `ORDERED`, `COMPLETED` hoặc `RELEASED`; khách xem được trạng thái lượt giữ.
- Hoàn kho khi đơn bị hủy, và job dự phòng cho lượt quá hạn: hỏi order-service, chỉ hoàn khi chắc chắn không có đơn hoặc đơn đã hủy.
- Biến cấu hình mới của flashsale-service: `FLASHSALE_ORDER_EVENTS_RETRY_INTERVAL` (3 giây), `FLASHSALE_SWEEP_INTERVAL` (10 giây), `FLASHSALE_SWEEP_GRACE` (30 giây).
- **Không có migration mới.** Số migration kế tiếp của flashsale-service vẫn là `V2`.
- Sinh viên chạy ngày 2026-12-27: đột biến J2 đỏ rồi xanh lại; smoke `scripts/smoke-015.ps1` đạt 30/30 (SC-006: 3,6 giây; SC-007 đường đơn hủy: 40 giây sau hạn giữ chỗ; SC-011 đạt).

### 25.2 Quyết định đã chốt (D224 trở đi)

- Hoàn kho đúng một lần bằng khóa dòng món rồi `UPDATE` có điều kiện trạng thái, script Redis chạy cuối giao dịch (D234).
- Redis hoặc cơ sở dữ liệu không dùng được thì bên nhận thử lại không giới hạn, không đẩy vào topic thông điệp hỏng (D232, D244).
- "Không hỏi được order-service" khác "không có đơn": mọi trường hợp không chắc chắn thì giữ nguyên lượt giữ (D236).
- Đóng ĐM-04, ĐM-14, ĐC-12: hủy muộn vẫn hoàn kho; khách được mua lại nếu phiên còn mở.

### 25.3 Còn mở

- P3 đối soát (FR-301 đến FR-308): đã làm, xem mục 26.
- SC-007 đường job dự phòng (lượt không có đơn) chưa đo trên hệ thống thật: không nằm trong smoke, chỉ có test tự động và `TimingBudgetTest`.
- Cổng P2 đạt ngày 2026-12-26: `flashsale-service` 896 test xanh sau khi đổi đồng hồ ghim của bốn lớp test sang 2030 và sửa `OrderEventListener` (FR-209, đứt kết nối giữa giao dịch).
- Chỗ cần sửa trong `dac-ta-use-case-chi-tiet-p4.md` và `-p5.md`: mục 8 của cùng tệp.
- Hạn chế: A10, A11, A12, D226, D235; đứt kết nối đúng lúc ghi `processed_events` vẫn bị tính là lỗi thường (mục 6 của `tinh-nang-015-ket-qua.md`, muốn sửa phải sửa `event-consumer-common`).

## 26. Tính năng 015, P3: đối soát tồn kho khi đóng phiên (2026-12-27)

Số liệu, đột biến và hạn chế: `specs/015-fs-don-hoan-kho/tinh-nang-015-ket-qua.md`; bảng truy vết: `giai-thich-kiem-thu.md` (cùng thư mục).

### 26.1 Đã làm

- Job đối soát của flashsale-service (nhịp 30 giây): phiên `ENDED` qua giờ kết thúc + thời hạn giữ chỗ + khoảng đệm và không còn lượt giữ dở thì mỗi món `APPROVED` hoặc `REMOVED` có một dòng `flash_sale_reconciliations`.
- Phiên khớp: xóa mọi khóa Redis của phiên. Phiên lệch hoặc mất khóa: cảnh báo `Đối soát lệch` hoặc `Không đối soát được`, giữ khóa; không tự sửa số liệu.
- Migration `V2__session_reconciled_at.sql`: cột `flash_sale_sessions.reconciled_at`; phiên `ENDED` trước `V2` được đánh dấu là đã xử lý. **Số migration kế tiếp của flashsale-service là `V3`.**
- Biến cấu hình mới: `FLASHSALE_RECONCILE_BUFFER` (2 phút; ít nhất ân hạn + nhịp job dự phòng + 30 giây, nếu không service không khởi động).
- Cổng P3 đạt ngày 2026-12-27: `flashsale-service` 930 test xanh. Đột biến D2 đến D5 đỏ rồi xanh lại.
- Sinh viên chạy ngày 2026-12-27: đột biến D1 đỏ rồi xanh lại; smoke `scripts/smoke-015.ps1` 39/39 đạt, 470 giây (SC-006: 3,5 giây; SC-007 đường đơn hủy: 32 giây; SC-008 trường hợp khớp: một dòng lệch 0, khóa đã dọn; SC-011 đạt). `V2` đã áp lên cơ sở dữ liệu dev.

### 26.2 Còn mở

- SC-008 trường hợp lệch chỉ có test tự động, chưa đo trên hệ thống thật.
- SC-007 đường job dự phòng (lượt không có đơn) chưa đo trên hệ thống thật.
- Món chưa từng có lượt giữ mà mất hết khóa thì không phân biệt được với món chưa từng nạp (D239).

## 27. Tính năng 016-trang-mua-flash-sale: giao diện khách mua Flash Sale (2026-12-27)

Làm bằng prompt trực tiếp, không qua Spec Kit. Số liệu, ảnh và hạn chế: `docs/016-trang-mua-flash-sale/ket-qua.md`.

### 27.1 Đã làm

- Dải Flash Sale ở trang chủ và ba trang: `/flash-sale`, `/flash-sale/mua/:itemId`, `/flash-sale/giu-suat/:reservationId`. Hai trang sau cần đăng nhập khách hàng.
- Đồng hồ đếm theo giờ máy chủ; frontend không tự tính tiền; trang hỏi lại định kỳ và ngừng khi tab ẩn.
- Tách khối "Thông tin nhận hàng" khỏi trang đặt hàng để dùng chung; hành vi trang đặt hàng không đổi.
- Script `scripts/seed-flash-sale.ps1` tạo hai phiên mẫu. **Chạy lại sẽ hủy phiên mẫu đang chờ mở của lần trước.**
- Backend, migration, Gateway và `docker-compose.yml` không đổi; không thêm gói npm.
- Kiểm thử: 1110 test frontend đạt, lint sạch, build thành công. Hai lần mua thật đạt: một đơn trả tiền rồi tự hủy và được hoàn tiền, một đơn không trả tiền rồi hết hạn; số suất về như cũ.

### 27.2 Còn mở

- ~~`OrderDetailPage.test.tsx`, ca `PAYMENT_TIMEOUT`, đỏ chập chờn từ trước 016.~~ Đã sửa ở tính năng 017 (mục 29).
- `scripts/clean-test-data.ps1` chưa xóa đơn, lượt giữ và phiên mẫu của khách tạm.
- Hết suất, Redis lỗi và mất mạng khi giữ suất chỉ có test tự động, chưa kiểm trên hệ thống thật.

## 28. Load test đường mua Flash Sale (2026-12-27)

Làm bằng prompt trực tiếp, không qua Spec Kit. Số liệu, nhận xét và hạn chế: `docs/load-test/bao-cao.md`; kết quả thô: `docs/load-test/ket-qua/20261227-170732/`.

### 28.1 Đã làm

- Bộ script `scripts/load-test/` (k6 2.4.0 chạy bằng container): `run.ps1`, `purchase.js`, `mint-tokens.mjs`. Script tạo phiên, bắn tải, kiểm tính đúng và in lệnh dọn; **không tự xóa dữ liệu**.
- Sinh viên chạy bản đầy đủ: 92/92 điểm kiểm đạt. Không bán vượt, mỗi khách một lượt giữ, mỗi lượt giữ một đơn, đối soát lệch 0.
- 1.000 khách tranh 100 suất, ba lần: bán hết sau 2,4, 1,7 và 9,0 giây; khách chờ lâu nhất 6,3, 5,5 và 16,4 giây.
- Ở mức 1.000 khách, 55% đến 73% yêu cầu nhận `503 SERVICE_UNAVAILABLE` từ api-gateway; `503 PURCHASE_BUSY` của flashsale-service chỉ chiếm 3% đến 9%.
- Không sửa mã service, cấu hình, `docker-compose.yml`, giới hạn tốc độ hay Bulkhead.

### 28.2 Còn mở

- `503 SERVICE_UNAVAILABLE`: nhật ký api-gateway xác nhận cả 9.031 lần là bước kiểm token hết 500 ms chờ Redis (`gateway-dem-loi.txt` trong thư mục kết quả thô). Nguyên nhân sâu hơn (Gateway quá tải, không phải Redis chậm) vẫn là suy luận.
- Khi quá tải, bộ giới hạn tốc độ của Gateway hết giờ chờ Redis và cho yêu cầu qua: 122 lần. Tính đúng không bị ảnh hưởng.
- flashsale-service ghi cảnh báo "suất có thể bị kẹt" khi một khách gửi nhiều yêu cầu cùng lúc: 13 lần ở lần C, không suất nào kẹt. Chưa sửa.
- Chưa rõ vì sao lần B3 chậm hơn hẳn B1 và B2.
- Giới hạn tốc độ của đường mua chưa được chứng minh bằng load test (lần C chỉ có một 429).
- Đề xuất chưa làm: chạy nhiều bản api-gateway, giảm chi phí kiểm token ở Gateway.
- Dữ liệu của các lần chạy còn trong hệ thống, chưa dọn.

## 29. Tính năng 017-giao-dien-chu-quan: giao diện chủ quán (2026-12-28)

Làm bằng prompt trực tiếp, không qua Spec Kit, chia bốn lượt. Số liệu, ảnh và hạn chế: `docs/017-giao-dien-chu-quan/ket-qua.md`.

### 29.1 Đã làm

- Khu `/nha-hang` cho chủ quán: đơn hàng, món ăn và danh mục, đăng ký Flash Sale, hồ sơ quán, công tắc nhận đơn ở thanh trên.
- Trang hỏi lại định kỳ (đơn hàng 5 giây, các trang khác 15 giây) và ngừng khi tab ẩn. Thao tác ghi không tự gửi lại. Gặp `STALE_VERSION` thì giữ nội dung đang nhập và tải lại dữ liệu.
- Sửa lỗi dùng chung của frontend: thao tác ghi bị treo khi ngoại tuyến; token không được làm mới khi tải ảnh hoặc giấy tờ.
- Backend, migration, Gateway và `docker-compose.yml` không đổi; không thêm gói npm, không thêm màu.
- Kiểm thử: 1953 test frontend, 115 tệp; lint sạch, build thành công. Chạy đủ bộ hai lần: lần đầu đỏ một ca chập chờn có từ trước (`useOrderDetail.test.tsx`, chưa sửa), lần hai đạt hết. Cả bốn lượt đã thử trên hệ thống thật.

### 29.2 Còn mở

- Backend chưa có cho chủ quán: danh sách đơn đã hoàn tất hoặc đã hủy, doanh thu, số suất Flash Sale đã bán, tìm kiếm món.
- Hoàn tiền thất bại thì trang đơn của quán vẫn hiện "Đang hoàn tiền".
- Hai tab cùng sửa hồ sơ quán: sau `STALE_VERSION`, lần lưu kế tiếp ghi đè thay đổi của tab kia mà trang không chỉ ra ô nào đã đổi.
- Các trường hợp chưa thử trên hệ thống thật được liệt kê ở mục 5 của `ket-qua.md`.
- Quán thử id 206 (tài khoản `chu.thu017`) còn trong hệ thống, đang tạm ngưng nhận đơn; dọn bằng `scripts/clean-test-data.ps1`.

## 30. Tính năng 018-giao-dien-admin: giao diện quản trị viên (2026-12-28)

Làm bằng prompt trực tiếp, không qua Spec Kit, chia ba lượt. Số liệu, ảnh và hạn chế: `docs/018-giao-dien-admin/ket-qua.md`.

### 30.1 Đã làm

- Khu `/quan-tri` cho quản trị viên: duyệt hồ sơ quán và giấy tờ, duyệt và gỡ món, tạo, sửa, hủy phiên Flash Sale, duyệt món đăng ký, chạy lại lệnh hoàn tiền. Thanh trên có số việc chờ.
- Trang hỏi lại mỗi 15 giây và ngừng khi tab ẩn. Quyết định không hoàn tác được đều hỏi lại. Thao tác ghi không tự gửi lại.
- Giờ phiên Flash Sale luôn nhập và hiện theo giờ Việt Nam. Kết quả chạy lại hoàn tiền đọc từ `status`, vì API trả `200` cả khi cổng từ chối.
- Backend, migration, Gateway và `docker-compose.yml` không đổi; không thêm gói npm, không thêm màu.
- Cập nhật mục 2.3 của `docs/frontend-quy-luat-giao-dien.md` theo các trang đã làm.
- Kiểm thử: 2538 test frontend, 144 tệp; lint sạch, build thành công. Cả ba lượt đã thử trên hệ thống thật, không tìm thấy lỗi phải sửa mã.

### 30.2 Còn mở

- Backend chưa có cho quản trị viên: quản lý người dùng, giám sát đơn, thống kê, quản lý loại hình quán, ẩn đánh giá, gỡ món khỏi phiên, đọc một phiên theo mã, danh sách mọi quán.
- API duyệt món không nhận phiên bản: quản trị viên có thể duyệt nội dung vừa gửi lại mà chưa xem.
- Hai tab cùng sửa một phiên: sau `VERSION_CONFLICT`, lần lưu kế tiếp ghi đè thay đổi của tab kia.
- Gỡ món không tự hủy đăng ký Flash Sale của món đó.
- Hoàn tiền chưa thử với sandbox VNPay. Các trường hợp khác chưa thử được liệt kê ở mục 5 của `ket-qua.md`.
- Quán thử id 207 (tài khoản `chu.thu018`, `khach.thu018`) còn trong hệ thống, đang tạm ngưng nhận đơn; dọn bằng `scripts/clean-test-data.ps1`.
- Hai tài khoản trống id 358 và 359 (đăng ký nhầm email lúc thử) script trên không nhận ra; phải dọn riêng.
