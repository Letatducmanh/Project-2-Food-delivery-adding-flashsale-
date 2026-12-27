# Đặc tả use case chi tiết – Đồ án 2: Hệ thống giao đồ ăn trực tuyến tích hợp Flash Sale

> **Tài liệu ngữ cảnh cho phiên viết code / Spec Kit.** Cập nhật: 2026-11-19 (nội dung gốc 2026-11-09; mục 5 sắp lại mức ưu tiên A/B/C ngày 2026-11-10; ĐM-08 phần 1 và mục "Đã chốt sau khi viết" cập nhật ngày 2026-11-17; **ĐM-08 chốt hoàn toàn ngày 2026-11-18, ghi vào tài liệu ngày 2026-11-19**). Nguồn: bản đặc tả PDF của sinh viên (`Dac-ta-use-case-Do-an-2-final.pdf`, 22/10/2026) **đã đối chiếu và chỉnh theo** các quyết định 2026-10-28 và tính năng 001 (2026-11-07).
> **Tài liệu gồm 5 phần** (tách vì giới hạn kích thước ghi file): phần 1 (file này) = quy ước, đối chiếu với PDF, điểm còn mở, danh mục sự kiện, chỉ mục; `-p2` = tài khoản và đối tác; `-p3` = nhà hàng, thực đơn, kiểm duyệt, đánh giá; `-p4` = đặt hàng, thanh toán, theo dõi đơn, báo cáo; `-p5` = Flash Sale và tác vụ tự động.
> **Claude / Claude Code:** đọc kèm `claude/use-case-tong-hop.md` (danh sách 42 UC, phân rã «include»/«extend», quy tắc), `claude/tien-do-thiet-ke-csdl.md` (quyết định, quy ước code) và `claude/ma-sql-tao-database*.md` (cấu trúc bảng). **Khi lệch nhau: file SQL > `tien-do-thiet-ke-csdl.md` > `thiet-ke-csdl*.md` > file này > `ke-hoach-do-an-2.md`** (file này chỉ mô tả hành vi, không thiết kế lại data model). Điểm ở mục 3 là **điểm còn mở: không tự chọn thay sinh viên**, gặp thì dừng và hỏi.

## 1. Quy ước đọc đặc tả

**Mẫu mỗi use case** (theo mục 9 của `use-case-tong-hop.md`): tác nhân, mô tả, ưu tiên/service, tiền điều kiện, hậu điều kiện, luồng chính, luồng thay thế, luồng ngoại lệ, quan hệ «include»/«extend», quy tắc nghiệp vụ, ghi chú kỹ thuật. Use case mức C (đơn giản) viết gọn trong cùng khuôn.

**Cách ghi bước.**
- Bước do hệ thống thực hiện ghi tên service chịu trách nhiệm (`order-service`…). Sự kiện Kafka viết dạng `OrderCreated`, kèm topic ở lần đầu.
- «include» là bước **bắt buộc** trong luồng chính; «extend» ghi ngay tại bước rẽ nhánh, kèm điều kiện kích hoạt.
- Luồng thay thế đánh số theo bước rẽ nhánh (`3a`, `4b`…); luồng ngoại lệ đánh `E1`, `E2`… (lỗi hệ thống, dữ liệu sai, service phụ thuộc không phản hồi).
- Client chỉ gọi API Gateway; Gateway xác thực JWT, kiểm tra Redis (`auth:blacklist:{jti}`, `auth:user-revoked:{userId}`), gắn `X-User-Id`, `X-User-Roles`, rồi chuyển tới service. Service phía sau **không tự giải mã JWT**. Tiền điều kiện "đã đăng nhập" nghĩa là request đã qua Gateway với header này.
- Thẻ **[ĐC-nn]** nghĩa là chỗ này khác bản PDF 22/10, giải thích ở mục 2. Thẻ **[ĐM-nn]** trỏ tới điểm còn mở ở mục 3.
- Mã VND là `BIGINT` (đồng); thời gian `TIMESTAMPTZ` UTC.

**Trạng thái và nhãn** (mã đúng như CHECK trong SQL; nhãn tiếng Việt theo `claude/frontend-quy-luat-giao-dien.md` mục 6, dùng thống nhất, không tự đặt nhãn khác).

| `orders.status` | Nhãn | Khi nào |
| --- | --- | --- |
| `PENDING_PAYMENT` | Chờ thanh toán | Đơn VNPay vừa tạo, chưa có kết quả thanh toán (đơn COD không qua trạng thái này) |
| `PENDING_CONFIRMATION` | Chờ quán xác nhận | Đơn COD vừa tạo, hoặc đơn VNPay đã thanh toán thành công |
| `CONFIRMED` | Quán đã xác nhận | Quán nhận đơn (UC25) |
| `PREPARING` | Đang chuẩn bị | UC26.1 |
| `DELIVERING` | Đang giao | UC26.2 |
| `COMPLETED` | Hoàn tất | UC26.3 (PDF gọi là "Đã giao") |
| `CANCELLED` | Đã hủy | Kèm `cancel_reason`: `CUSTOMER_CANCELLED` (khách hủy), `RESTAURANT_REJECTED` (quán từ chối), `PAYMENT_FAILED` (thanh toán thất bại), `PAYMENT_TIMEOUT` (quá hạn thanh toán), `CONFIRMATION_TIMEOUT` (quán không xác nhận kịp) |

Các trạng thái khác dùng trong đặc tả: `payments.status` = `PENDING`, `PAID`, `FAILED`, `CANCELLED`, `REFUNDED`; `orders.payment_status` = `UNPAID`, `PAID`, `REFUNDED`; duyệt nhà hàng/món = `PENDING`, `APPROVED`, `REJECTED`, (`REMOVED` với món); `flash_sale_items.status` = `PENDING`, `APPROVED`, `REJECTED`, `REMOVED`; `flash_sale_sessions.status` = `SCHEDULED`, `ACTIVE`, `ENDED`, `CANCELLED`; `flash_sale_reservations.status` = `RESERVED`, `ORDERED`, `COMPLETED`, `RELEASED` (kèm `release_reason` = `PAYMENT_TIMEOUT`, `ORDER_CANCELLED`, `ORDER_NOT_CREATED`); `users.status` = `UNVERIFIED`, `ACTIVE`, `LOCKED`.

**Giá trị đã chốt dùng trong mọi use case:** X = 10 phút (thanh toán VNPay đơn thường), Y = 7 phút (quán xác nhận), H = 5 phút (giữ chỗ Flash Sale; PDF gọi là T). Nằm trong cấu hình, đổi được; hạn chót tính lúc ghi và lưu trên bản ghi (`orders.payment_deadline`, `orders.confirm_deadline`, `flash_sale_reservations.expires_at`). Access token 15 phút, refresh token 7 ngày.

## 2. Đối chiếu với bản PDF 22/10/2026

PDF viết **trước** các quyết định ngày 28/10, nên một số chỗ cũ. Bản này giữ nguyên cấu trúc luồng của PDF, chỉ sửa các điểm dưới đây theo thứ tự ưu tiên tài liệu (SQL > tiến độ CSDL > thiết kế CSDL > kế hoạch). Mục "Căn cứ" cho biết nguồn quyết định.

| Mã | PDF nói gì | Bản này làm gì | Căn cứ |
| --- | --- | --- | --- |
| ĐC-01 | Dùng ký hiệu X, Y, T; "chưa chốt" | X = 10, Y = 7, **H = 5** phút (đổi T thành H); nằm trong cấu hình | Quyết định 2026-10-28 |
| ĐC-02 | "1 suất/khách", Lua trừ 1, `SADD` rồi coi như mỗi khách một suất | **Hướng B:** mỗi khách tối đa **một lượt giữ cho mỗi món**; lượt gồm `quantity` suất (1–99) không vượt `max_per_customer` (quán đặt khi đăng ký, mặc định 1). Lua: kiểm `status` → `quantity ≤ maxPerCustomer` → `SISMEMBER fs:buyers` → `GET fs:stock ≥ quantity` → `DECRBY quantity` + `SADD`. Hoàn kho cộng lại đúng `quantity`. Đơn Flash Sale vẫn **một món**, một dòng món có số lượng = `quantity`. UC27.2 thêm hạn mức; UC39.2 đối soát theo **tổng `quantity`** | 2026-10-28, `flash_sale_items.max_per_customer`, `flash_sale_reservations.quantity` |
| ĐC-03 | Không có gỡ món khỏi phiên | Thêm **UC35.3 Gỡ món khỏi phiên** «extend» UC35 (3C): chặn lượt giữ mới, lượt đã giữ vẫn hợp lệ; `status = REMOVED`; ghi Redis trước, DB sau. UC39.1 chỉ nạp món `APPROVED`; Lua kiểm `status` | 2026-10-28 |
| ĐC-04 | UC06/UC07: tạo tài khoản "chưa xác thực email", bắt buộc «include» C01, đăng nhập đòi đã xác thực email | **3A:** tài khoản tạo `ACTIVE` ngay; C01 là **giai đoạn 2** (tuần 7 nếu còn thời gian). Mỗi use case ghi cả hai giai đoạn. `UserRegistered` vẫn phát ngay khi đăng ký vì notification-service cần nó để tạo `user_contacts` | 3A, `use-case-tong-hop.md` mục 5.1 |
| ĐC-05 | C01 lưu mã trong **Redis** kèm hạn, xóa khỏi Redis sau khi dùng | Lưu **SHA-256 của mã** trong bảng `verification_tokens` (`purpose` = `VERIFY_EMAIL` hoặc `RESET_PASSWORD`, `expires_at`, `used_at`); dùng xong đặt `used_at`. Hạn gợi ý trong SQL: xác thực email 24 giờ, đặt lại mật khẩu 15 phút | File SQL identity V1 |
| ĐC-06 | UC14 không tính phí giao; tổng = tiền món | `total_amount = subtotal + shipping_fee − discount_amount`; `shipping_fee` = `restaurants.delivery_fee` (cố định do quán đặt, mặc định 0) lấy qua Feign lúc kiểm tra; **đơn Flash Sale cũng tính phí giao** | QĐ5, 3B, `ck_orders_amounts` |
| ĐC-07 | Nhãn "Chờ xác nhận / Đã xác nhận / Đã giao" | Dùng nhãn chuẩn của frontend: "Chờ quán xác nhận / Quán đã xác nhận / Hoàn tất" và kèm mã DB | `frontend-quy-luat-giao-dien.md` mục 6 |
| ĐC-08 | Khóa tài khoản: "ghi mã người dùng vào danh sách thu hồi"; mở khóa "xóa mục thu hồi" | QĐ6 cụ thể: key `auth:user-revoked:{userId}` chứa epoch giây thời điểm khóa, TTL = thời hạn access token (15 phút); Gateway từ chối token có `iat` nhỏ hơn. Đặt `refresh_tokens.revoked_at`. **Mở khóa không nên xóa key** (xem ĐM-07). Thêm luồng **làm mới access token** vào UC08 vì refresh token 7 ngày đã chốt | QĐ6, SQL, ĐM-07 |
| ĐC-09 | UC07 "hai bước tuần tự" ở giả định 2 | Khớp QĐ8: **frontend điều phối**; bước 1 tạo tài khoản Merchant (identity-service), bước 2 nộp hồ sơ + giấy tờ (restaurant-service, `owner_id` = `X-User-Id`). Bước 2 lỗi thì Merchant đăng nhập và nộp lại ("hồ sơ chưa hoàn tất"). Tuần 3 chỉ làm bước 1 | QĐ8 |
| ĐC-10 | UC34 chỉ kiểm giờ tương lai và giờ kết thúc sau giờ bắt đầu | Thêm **không chồng khung giờ** (QĐ2, `EXCLUDE` trên `tstzrange`, phiên `CANCELLED` không tính) và **lý do hủy bắt buộc** (`ck_flash_sale_sessions_cancel`) | QĐ2, SQL flashsale V1 |
| ĐC-11 | UC15/UC41 chung chung | Bổ sung theo SQL payment: `payments` một dòng/đơn; `payment_transactions.txn_ref` duy nhất, số tiền gửi VNPay **nhân 100**; `vnpay_ipn_logs.result` (`PROCESSED`, `DUPLICATE`, `INVALID_SIGNATURE`, `NOT_FOUND`, `INVALID_AMOUNT`, `ERROR`) và `rsp_code` (`00`, `01`, `02`, `04`, `97`, `99`); ánh xạ "chờ thu tiền" của COD = `payments.PENDING` | SQL payment V1 |
| ĐC-12 | Giả định 5: "khách tự hủy đơn Flash Sale có hoàn suất về kho và mua lại không" chưa chốt | Thiết kế CSDL hiện hành đã trả lời: **mọi `OrderCancelled`** (khách hủy, quán từ chối, quá hạn…) chuyển lượt giữ sang `RELEASED`, hoàn kho Redis đúng `quantity`, xóa khách khỏi `fs:buyers` nên **được mua lại** nếu phiên còn mở (chỉ mục `uq_…_one_per_customer` loại trừ `RELEASED`). Bản này theo thiết kế đó, **nhờ sinh viên xác nhận** (ĐM-14) **Đã chốt ở spec 015 (2026-12-25):** sinh viên xác nhận; khách được mua lại nếu phiên còn mở. | `thiet-ke-csdl.md` mục 4.5 và 3.5 |
| ĐC-13 | `OrderCompleted` chỉ tới payment, restaurant, notification | Thêm **flashsale-service** nhận `OrderCompleted` (lượt giữ → `COMPLETED`) | `thiet-ke-csdl.md` mục 4.5 |
| ĐC-14 | Hoàn tiền không nêu lý do | `refunds.reason` chỉ nhận `CUSTOMER_CANCELLED`, `RESTAURANT_REJECTED`, `CONFIRMATION_TIMEOUT`; mỗi thanh toán tối đa một lệnh `PENDING`/`SUCCESS`; lệnh lỗi thử lại (`retry_count`), quá số lần thì `FAILED` và Admin xử lý tay. Hệ quả cho IPN muộn: xem ĐM-05 | SQL payment V1 |
| ĐC-15 | UC39.1 nạp "số suất và giá sale" | Nạp đủ `fs:session`, `fs:item` (có `maxPerCustomer`, `status`), `fs:stock`, `fs:buyers` (tập rỗng); TTL = `end_at` + 1 ngày; thông báo mở phiên đẩy chung qua WebSocket `/topic/flash-sale` | `thiet-ke-csdl.md` mục 5 |
| ĐC-16 | Giả định 6: thiếu sự kiện từ chối nhà hàng và kết quả duyệt Flash Sale | **Giữ nguyên là điểm còn mở** (ĐM-03). Luồng cơ sở không phụ thuộc sự kiện mới: Merchant thấy kết quả khi mở trang trạng thái hồ sơ / danh sách đăng ký. Thông báo chỉ viết như "nếu bổ sung sự kiện" | `ke-hoach-do-an-2.md` mục 6 |
| ĐC-17 | Cổng vào | Theo tính năng 001: route `/api/<service-name>/...` (StripPrefix=2), WebSocket `/api/notification-service/ws/**` kèm `?access_token=`; rate limit mặc định 10 req/s, burst 20 theo (người dùng, route); Redis lỗi thì route cần đăng nhập trả **503**; lỗi trả JSON `code/message/timestamp/traceId`. Chi tiết URL thuộc API spec, không ghi ở đây | `claude/tinh-nang-001-nen-tang-he-thong.md` |

## 3. Điểm còn mở (cần sinh viên chốt, không tự quyết)

| Mã | Vấn đề | Ảnh hưởng | Phương án gợi ý (chưa phải quyết định) |
| --- | --- | --- | --- |
| ĐM-01 | **COD bùng hàng:** có thêm trạng thái "giao thất bại" và khóa quyền đặt COD sau N lần không | UC26, UC14 | Giữ nguyên (không làm) nếu thiếu thời gian |
| ĐM-02 | **Thanh toán lại đơn VNPay chưa trả**, và khi VNPay báo thất bại có hủy đơn ngay hay cho thử lại trong hạn X | UC15, UC19.1, UC41 | Bản này theo PDF: `PaymentFailed` hủy đơn ngay (`PAYMENT_FAILED`), không thanh toán lại |
| ĐM-03 | **Sự kiện còn thiếu** trong danh sách topic: từ chối nhà hàng (UC31.2), kết quả duyệt/từ chối/gỡ đăng ký Flash Sale (UC35), gỡ món vi phạm (UC32.3), `OrderPreparing` (UC18 không đẩy được bước "Đang chuẩn bị" real-time), `DishRemoved` (Could) | UC11, UC18, UC31, UC32, UC35 | Luồng cơ sở dùng "xem trong trang trạng thái/danh sách"; thêm sự kiện nếu còn thời gian |
| ĐM-04 | **Hủy muộn sau khi phiên đóng và đã đối soát:** đơn Flash Sale đã trả tiền vẫn có thể bị hủy sau khi hết H (quán từ chối, `CONFIRMATION_TIMEOUT` sau Y = 7 phút, khách hủy). Khi đó Redis của phiên có thể đã bị xóa (UC39 bước 8); `INCRBY fs:stock` trên key không tồn tại sẽ **tạo lại key không TTL**; đối soát đã ghi xong | UC39.2, UC40.1, UC17, UC25 | (a) Hoàn kho chỉ khi phiên còn `ACTIVE`, ngược lại chỉ cập nhật DB; hoặc (b) đối soát và xóa Redis sau `end_at + H + Y` **Đã chốt ở spec 015 (2026-12-25):** vẫn chuyển lượt giữ sang `RELEASED`, giảm `sold_quantity` và gọi `ROLLBACK` (khóa không còn thì script bỏ qua, không tạo lại); dòng đối soát đã ghi không sửa. Phần hoàn kho đã làm ở P2; phần đối soát (mốc giờ kết thúc + H + khoảng đệm, dọn khóa) đã làm ở P3 của 015. |
| ĐM-05 | **Lý do hoàn tiền cho IPN thành công đến muộn** sau khi đơn bị hủy `PAYMENT_TIMEOUT`: `ck_refunds_reason` chỉ có 3 giá trị, không có giá trị phù hợp | UC41, UC40.2 | Thêm giá trị vào CHECK (sửa `V1` được vì chưa có database thật) |
| ĐM-06 | **Mốc tính hạn Y:** từ lúc đơn vào `PENDING_CONFIRMATION` (COD: lúc tạo; VNPay: lúc thanh toán xong). Mốc X tính từ lúc tạo đơn. Bản này viết theo cách đó | UC14, UC41, UC40 | Xác nhận để khớp `confirm_deadline` |
| ĐM-07 | **Mở khóa tài khoản và `auth:user-revoked`:** nếu xóa key ngay khi mở khóa, token cấp trước thời điểm khóa (còn dưới 15 phút) hợp lệ trở lại | UC30.2 | Không xóa; để TTL tự hết (token mới có `iat` sau thời điểm khóa nên hợp lệ) |
| ĐM-09 | **Nộp lại sau khi bị từ chối:** hồ sơ nhà hàng `REJECTED` (Merchant chỉ xem trạng thái) và đăng ký Flash Sale `REJECTED`/`REMOVED` (chỉ mục duy nhất món–phiên) chưa có luồng sửa/đăng ký lại *(Cập nhật 2026-11-25, tính năng 004: **đã xử lý cho hồ sơ nhà hàng** — hồ sơ `REJECTED` được sửa, tải lại giấy không đạt và gửi lại; xem "Quy tắc bổ sung từ 004" của UC22 trong `docs/dac-ta-use-case-chi-tiet-p3.md`. **Phần đăng ký Flash Sale `REJECTED`/`REMOVED` vẫn còn mở.**)* | UC07, UC22, UC27, UC31 | Hồ sơ: cho sửa và gửi lại; Flash Sale: không đăng ký lại cùng món trong cùng phiên |
| ĐM-10 | **Địa chỉ mặc định:** địa chỉ đầu tiên có tự là mặc định không; xóa địa chỉ mặc định thì sao (UC16 cần địa chỉ mặc định) | UC12, UC16 | Địa chỉ đầu tiên tự mặc định; không cho xóa mặc định khi còn địa chỉ khác |
| ĐM-11 | **Thu hồi phiên khác** khi đổi mật khẩu (UC10.2) hoặc đặt lại mật khẩu (UC09) | UC09, UC10 | Đặt `revoked_at` cho mọi refresh token của người dùng |
| ĐM-12 | **Đồng bộ `orders.payment_status` của đơn COD** khi thu tiền: payment-service chỉ nhận `OrderCompleted` nên order-service tự đặt `PAID` khi hoàn tất, hay có sự kiện riêng | UC26.3 | order-service tự đặt `PAID` khi `COMPLETED` đối với COD |
| ĐM-13 | Mốc **24 giờ** tự xóa giỏ là mặc định, đổi được | UC13 | Giữ 24 giờ |
| ĐM-14 | **Xác nhận ĐC-12:** khách hủy / quán từ chối đơn Flash Sale thì hoàn suất và được mua lại | UC16, UC17, UC25 | Áp dụng như thiết kế CSDL **Đã chốt ở spec 015 (2026-12-25):** hoàn suất và được mua lại nếu phiên còn mở. |

**Đã chốt sau khi viết (2026-11-17, phạm vi tính năng `002-tai-khoan`; nguồn: `claude/tinh-nang-002-tai-khoan-dau-vao.md` mục 1):**

- Phạm vi 002 chỉ gồm UC06 (giai đoạn 1), UC07 bước 1 (tạo tài khoản Merchant) và UC08 (đăng nhập, làm mới access token, đăng xuất). UC09, UC10, UC12, UC30 và C01 không nằm trong 002, làm thành tính năng riêng sau. Hệ quả: ở 002 identity-service chưa ghi `auth:user-revoked:{userId}` (ĐM-07 chưa cần chốt); đăng nhập và làm mới vẫn từ chối tài khoản `LOCKED` (kiểm thử bằng dữ liệu đặt tay).
- Refresh token **không xoay vòng**: làm mới chỉ cấp access token mới; refresh token giữ nguyên tới khi hết hạn 7 ngày hoặc bị thu hồi (đăng xuất, khóa).
- Đăng ký (khách hàng và đối tác) **không trả token** (phần 1 của ĐM-08).

**ĐM-08 đã chốt hoàn toàn (2026-11-18, tính năng `003-giao-dien-xac-thuc`; hàng ĐM-08 đã chuyển khỏi bảng điểm còn mở ở trên):**

- Phần 1 (2026-11-17): đăng ký (khách hàng và đối tác) **không trả token**; frontend gọi đăng nhập (UC08) sau đó.
- Phần 2 (2026-11-18): **access token chỉ giữ trong bộ nhớ** của trang (biến của mô-đun kho phiên; không `localStorage`, không cookie, không URL, không trạng thái điều hướng). **Refresh token và bản chụp người dùng** (`id`, `email`, `fullName`, `roles`) lưu ở **`localStorage`, khóa `giaodoan.session.v1`**, để tải lại trang hoặc mở tab mới vẫn đăng nhập và frontend biết vai trò để chặn trang. Mật khẩu không bao giờ được lưu. Chấp nhận rủi ro: refresh token ở `localStorage` có thể bị đánh cắp nếu trang có lỗ hổng chèn mã (đồ án chấp nhận). Chi tiết: `specs/003-giao-dien-xac-thuc/research.md` D3 và `data-model.md` mục 2–3.

## 4. Danh mục sự kiện Kafka dùng trong đặc tả

Nguồn: `ke-hoach-do-an-2.md` mục 6 và `thiet-ke-csdl.md` mục 4.5. Mọi service phát sự kiện ghi `outbox_events` **cùng giao dịch** với thay đổi nghiệp vụ; mọi service nhận ghi `processed_events(event_id, …)` cùng giao dịch (bỏ qua nếu trùng khóa).

| Topic | Sự kiện | Service phát | Service nhận (việc làm) |
| --- | --- | --- | --- |
| `user-events` | `UserRegistered` | identity | notification (tạo `user_contacts`; giai đoạn 2: gửi mã xác thực) |
| `user-events` | `PasswordResetRequested` | identity | notification (gửi mã đặt lại mật khẩu) |
| `restaurant-events` | `RestaurantApproved`, `DishApproved`, `DishRejected` | restaurant | notification (thông báo Merchant) |
| `order-events` | `OrderCreated` | order | payment (tạo `payments`); flashsale (lượt giữ → `ORDERED`); notification |
| `order-events` | `OrderConfirmed`, `OrderDelivering` | order | notification |
| `order-events` | `OrderCompleted` | order | restaurant (tạo `completed_orders`); payment (COD → `PAID`); flashsale (lượt giữ → `COMPLETED`); notification |
| `order-events` | `OrderCancelled` (kèm `cancel_reason`) | order | payment (`CANCELLED` hoặc hoàn tiền → `REFUNDED`); flashsale (lượt giữ → `RELEASED`, hoàn kho); notification |
| `payment-events` | `PaymentCompleted`, `PaymentFailed`, `PaymentRefunded` | payment | order (cập nhật trạng thái và `payment_status`); notification |
| `flashsale-events` | `FlashSaleReserved` (mã giữ chỗ, khách, món, giá sale, **số lượng**, hạn giữ chỗ) | flashsale | order (tạo đơn Flash Sale) |
| `flashsale-events` | `FlashSaleSessionStarted` | flashsale | notification (đẩy `/topic/flash-sale`, không ghi bảng) |

**Chưa có (xem ĐM-03):** từ chối nhà hàng, kết quả duyệt Flash Sale, `OrderPreparing`, `DishRemoved`.

**Gọi đồng bộ (OpenFeign, có Circuit Breaker + Retry + Timeout + Bulkhead):** order → restaurant (kiểm tra món/giá/quán mở/phí giao khi đặt hàng); order → identity (địa chỉ giao hàng); flashsale → restaurant (món đã duyệt khi đăng ký Flash Sale).

**Kênh real-time:** thông báo cá nhân `/user/{id}/queue/notifications`; thông báo mở phiên `/topic/flash-sale`.

## 5. Chỉ mục 42 use case

**Mức ưu tiên (sắp lại 2026-11-10, theo đề xuất của Claude được sinh viên giao toàn quyền):** mức dùng để quyết định use case nào đọc kỹ, kiểm thử kỹ và đưa vào demo trước; không đổi phạm vi (vẫn 31 Must / 7 Should / 4 Could). Tiêu chí mức A: use case nằm trên luồng tiền, trạng thái đơn hoặc Flash Sale, nơi lỗi gây sai nghiệp vụ cốt lõi (hủy, hoàn tiền, oversell) và là phần giáo viên dễ hỏi khi bảo vệ.

| Mức | Use case | Nằm ở |
| --- | --- | --- |
| A (trọng tâm) | UC08, UC14, UC15, UC41, UC17, UC25, UC26, UC40, UC39, UC16, UC35 (kèm UC35.3) | p2: UC08; p4: UC14, UC15, UC41, UC17, UC25, UC26; p5: UC40, UC39, UC16, UC35 |
| B (quan trọng, viết rút gọn được) | UC06, UC07, UC13, UC18, UC24, UC27, UC30, UC31, UC32, UC34 | p2: UC06, UC07, UC30, UC31; p3: UC24, UC32; p4: UC13, UC18; p5: UC27, UC34 |
| C (đơn giản, viết gọn) | UC01–UC05, UC09–UC12, C01, UC19–UC23, UC28, UC29, UC33, UC36–UC38, UC42 | p2: UC09, UC10, UC11, UC12, C01, UC42; p3: UC01–UC04, UC20, UC22, UC23, UC29, UC33, UC36; p4: UC19, UC21, UC28, UC37, UC38; p5: UC05 |

(Số lượng: A 11, B 10, C 21 use case + C01 = đủ 42 use case.)

**So với bản đầu (2026-11-09):** UC35 lên A; UC24, UC32 và UC07 từ A xuống B; C01 từ A xuống C; UC09 vẫn C. **Lưu ý độ sâu nội dung đã viết ở p2–p5 theo mức cũ**: bản đầu viết sâu UC07, UC08, C01, UC24, UC32, UC14, UC15, UC41, UC25, UC26, UC17, UC39, UC16, UC40 và viết rút gọn UC06, UC13, UC18, UC27, UC30, UC31, UC34, UC35. Hệ quả: UC35 nay là mức A nhưng đang viết rút gọn, nên **bổ sung chi tiết (Lua, thứ tự Redis → DB, thông báo, các luồng ngoại lệ của UC35.3) trước khi làm tuần 8**; UC07, UC24, UC32 và C01 đã viết sâu thì giữ nguyên, không cần cắt bớt.

Thứ tự đặc tả ưu tiên (theo luồng nghiệp vụ): 1 tài khoản (UC06, UC08, UC10, C01, UC07, UC31); 2 nhà hàng, thực đơn (UC01–UC03, UC22–UC24, UC32); 3 đặt hàng, thanh toán (UC12–UC15, UC17–UC19, UC25, UC26, UC41, UC40); 4 Flash Sale (UC05, UC34, UC27, UC35 kèm UC35.3, UC39, UC16); 5 còn lại (UC11, UC30, rồi Should/Could).


