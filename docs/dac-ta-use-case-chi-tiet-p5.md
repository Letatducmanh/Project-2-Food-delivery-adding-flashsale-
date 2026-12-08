# Đặc tả use case chi tiết – Phần 5: Flash Sale và tác vụ tự động

> Phần 5/5 của `claude/dac-ta-use-case-chi-tiet.md` (đọc phần 1 trước: quy ước, bảng đối chiếu ĐC, điểm mở ĐM, danh mục sự kiện). Cập nhật: 2026-11-09.
> Gồm: UC05, UC34 (UC34.1–34.3), UC27 (UC27.1–27.2), UC35 (UC35.1–35.3), UC39 (UC39.1–39.2), UC16, UC40 (UC40.1–40.2). Đây là trọng tâm kỹ thuật của đề tài: suất bán nạp sẵn vào Redis, trừ kho nguyên tử khi tải tăng đột biến, tạo đơn bất đồng bộ qua Kafka, tự hoàn kho khi quá hạn.
> **Quy tắc Flash Sale đã chốt (hướng B + 3C):** mỗi khách tối đa **một lượt giữ cho mỗi món**; lượt gồm `quantity` suất (1–99) không vượt `max_per_customer` của món (quán đặt khi đăng ký, mặc định 1, không vượt `total_quantity`); đơn Flash Sale **chỉ một món**, chỉ VNPay, thời hạn giữ chỗ H = 5 phút, tính phí giao như đơn thường; các phiên không chồng khung giờ; Admin gỡ món khỏi phiên thì chặn lượt giữ mới nhưng lượt đã giữ vẫn hợp lệ.
> **Khóa Redis** (nguồn: `thiet-ke-csdl.md` mục 5; TTL = `end_at` + 1 ngày): `fs:session:{sessionId}` HASH; `fs:item:{itemId}` HASH (`sessionId`, `dishId`, `dishName`, `restaurantId`, `salePrice`, `originalPrice`, `totalQuantity`, `maxPerCustomer`, `status` = `APPROVED`/`REMOVED`); `fs:stock:{itemId}` số suất còn lại; `fs:buyers:{itemId}` SET khách đã có lượt giữ.

---

## UC05 – Xem phiên Flash Sale

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Khách vãng lai (và mọi tác nhân kế thừa) |
| Ưu tiên, service | Must; flashsale-service |
| Tiền điều kiện | Không cần đăng nhập (mua thì cần: UC16) |

**Luồng chính:** (1) Khách mở trang Flash Sale. (2) flashsale-service trả các phiên `ACTIVE` và `SCHEDULED` (sắp diễn ra), mỗi phiên kèm giờ bắt đầu/kết thúc và các món `APPROVED` (tên, ảnh, giá gốc, giá sale, mức giảm, hạn mức mỗi khách). (3) Phiên `ACTIVE`: số suất còn lại đọc từ Redis (`fs:stock`), đồng hồ đếm ngược tới giờ kết thúc, nút "Mua ngay". Phiên `SCHEDULED`: đồng hồ đếm ngược tới giờ bắt đầu, chưa mua được. (4) Khi phiên mở, frontend nhận thông báo chung qua WebSocket `/topic/flash-sale` (`FlashSaleSessionStarted`) và chuyển từ đếm ngược sang cho phép mua (UC16).
**Quy tắc / ghi chú:** món `REMOVED` không cho mua (ẩn hoặc hiển thị "đã ngừng bán", chọn khi làm giao diện); món `PENDING`/`REJECTED` không hiển thị; phiên `CANCELLED` không hiển thị. Số suất còn lại chỉ để tham khảo, kết quả chính thức do UC16.

---

## UC34 – Quản lý phiên Flash Sale

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Quản trị viên |
| Mô tả | Tạo, sửa, hủy phiên Flash Sale theo khung giờ |
| Ưu tiên, service | Must; flashsale-service |
| Tiền điều kiện | Admin đã đăng nhập |
| Hậu điều kiện | Phiên được lưu `SCHEDULED`, hoặc cập nhật, hoặc `CANCELLED` kèm lý do |
| Quan hệ | «extend» UC34.1 Tạo phiên; UC34.2 Sửa phiên; UC34.3 Hủy phiên |

**Luồng chính:**
1. Admin mở "Phiên Flash Sale". flashsale-service trả danh sách phiên theo trạng thái: "Sắp diễn ra" (`SCHEDULED`), "Đang diễn ra" (`ACTIVE`), "Đã kết thúc" (`ENDED`), "Đã hủy" (`CANCELLED`).
2. «extend» UC34.1 Tạo phiên: Admin nhập tên phiên, giờ bắt đầu, giờ kết thúc. Hệ thống kiểm tra giờ bắt đầu ở tương lai, giờ kết thúc sau giờ bắt đầu, và **khung giờ không chồng** với phiên khác chưa hủy (QĐ2; database chặn bằng `EXCLUDE`).
3. flashsale-service lưu phiên `SCHEDULED`. Merchant thấy phiên để đăng ký món (UC27), khách thấy ở mục sắp diễn ra (UC05).
4. «extend» UC34.2 Sửa và «extend» UC34.3 Hủy phiên chỉ được phép khi phiên **chưa diễn ra** (`SCHEDULED`). Hủy phiên bắt buộc nhập lý do (`cancel_reason`); sau khi hủy, các đăng ký món của phiên không còn hiệu lực (phiên `CANCELLED`, không mở, không nạp Redis).
5. Bộ lập lịch tự mở và đóng phiên theo khung giờ đã lưu (UC39).

**Luồng ngoại lệ:** 2a. Chồng khung giờ hoặc giờ không hợp lệ: báo lỗi, nêu phiên bị chồng. 4a. Phiên đã `ACTIVE`/`ENDED`: không sửa/hủy. 4b. Admin sửa đúng lúc Scheduler mở phiên: khóa lạc quan `version`, một trong hai thắng, bên thua được báo thử lại.
**Ghi chú kỹ thuật:** nếu Scheduler đã **nạp sẵn Redis** (UC39.1) rồi mà phiên còn `SCHEDULED`, việc sửa giờ hoặc hủy phải đồng thời làm mới/xóa dữ liệu Redis của phiên; cách xử lý chốt khi viết plan. Phiên tạo từ Admin không có tác nhân khác.

---

## UC27 – Đăng ký món Flash Sale

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Chủ nhà hàng |
| Mô tả | Merchant đăng ký một món đã duyệt vào phiên sắp diễn ra với giá sale, số suất và hạn mức mỗi khách |
| Ưu tiên, service | Must; flashsale-service; Feign restaurant-service |
| Tiền điều kiện | Merchant đã đăng nhập; quán `APPROVED`; có phiên `SCHEDULED`; món `APPROVED` |
| Hậu điều kiện | Có `flash_sale_items` `PENDING` (snapshot tên món, ảnh, giá gốc, tên quán), chờ Admin duyệt |
| Quan hệ | «include» UC27.1 Chọn phiên Flash Sale; «include» UC27.2 Khai báo giá sale, số suất, hạn mức mỗi khách [ĐC-02] |

**Luồng chính:**
1. Merchant mở "Flash Sale". «include» UC27.1 Chọn phiên: chọn một phiên chưa diễn ra (`SCHEDULED`, UC34).
2. Merchant chọn món của quán. flashsale-service gọi restaurant-service (Feign) lấy thông tin món và kiểm tra món `APPROVED`, chưa xóa mềm; lấy tên, ảnh, **giá gốc**.
3. «include» UC27.2 Khai báo giá sale, số suất, hạn mức mỗi khách: Merchant nhập giá sale, tổng số suất, và hạn mức mỗi khách (mặc định 1). Hệ thống kiểm tra: giá sale **nhỏ hơn** giá gốc; số suất ≥ 1; hạn mức từ 1 đến 99 và **không vượt tổng số suất**; món chưa được đăng ký trong phiên này (mỗi món một lần mỗi phiên).
4. flashsale-service lưu đăng ký `PENDING` (ghi `merchant_id` = `X-User-Id`, `restaurant_id`, snapshot tên món, ảnh, giá gốc tại thời điểm đăng ký).
5. Đăng ký vào hàng chờ của Admin (UC35); Merchant theo dõi kết quả trong danh sách đăng ký của mình: "Chờ duyệt", "Được bán" (`APPROVED`), "Bị từ chối" (kèm lý do), "Đã gỡ khỏi phiên" (kèm lý do).

**Luồng thay thế / ngoại lệ:**
- 2a. Món chưa duyệt, đã gỡ, hoặc không thuộc quán của Merchant: từ chối.
- 3a. Vi phạm kiểm tra (giá sale ≥ giá gốc, hạn mức > số suất…): báo lỗi từng trường.
- 3b. Món đã đăng ký trong phiên (kể cả đã bị từ chối/gỡ): từ chối; đăng ký lại sau khi bị từ chối: ĐM-09.
- 1a. Phiên đã `ACTIVE`/`ENDED`/`CANCELLED`: không chọn được.
- E1. restaurant-service không phản hồi: báo lỗi, không lưu.
**Quy tắc:** chỉ món đã duyệt đăng ký được; sau khi lưu, giá sale/số suất/hạn mức không có luồng sửa trong đặc tả này (Merchant muốn đổi phải nhờ Admin từ chối rồi đăng ký lại, xem ĐM-09).

---

## UC35 – Duyệt món tham gia Flash Sale

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Quản trị viên |
| Mô tả | Duyệt, từ chối đăng ký Flash Sale; gỡ món đã duyệt khỏi phiên |
| Ưu tiên, service | Must; flashsale-service; Redis (khi gỡ) |
| Tiền điều kiện | Admin đã đăng nhập; phiên `SCHEDULED` (duyệt, từ chối) hoặc `SCHEDULED`/`ACTIVE` (gỡ) |
| Hậu điều kiện | `APPROVED`, `REJECTED` hoặc `REMOVED`, ghi `reviewed_by`, `reviewed_at`, `review_note` |
| Quan hệ | «include» UC35.1 Xem danh sách đăng ký; «extend» UC35.2 Từ chối đăng ký Flash Sale; «extend» **UC35.3 Gỡ món khỏi phiên Flash Sale** [ĐC-03] |

**Luồng chính:**
1. Admin đã đăng nhập, chọn một phiên chưa diễn ra.
2. «include» UC35.1 Xem danh sách đăng ký: hiển thị món, quán, giá gốc, giá sale, mức giảm, số suất, **hạn mức mỗi khách** của các đăng ký `PENDING`.
3. Admin bấm "Duyệt". «extend» UC35.2 Từ chối đăng ký khi không đạt: **bắt buộc nhập lý do**.
4. flashsale-service chuyển đăng ký sang `APPROVED`. Chỉ đăng ký đã duyệt mới được nạp vào Redis khi mở phiên (UC39.1).
5. Merchant xem kết quả trong danh sách đăng ký của mình (UC27). Thông báo chủ động cho Merchant cần sự kiện chưa có (ĐM-03).

**UC35.3 Gỡ món khỏi phiên Flash Sale (extend, mới):**
- Điều kiện kích hoạt: Admin phát hiện món đã duyệt cần ngừng bán trong phiên (vi phạm, sự cố…) khi phiên còn `SCHEDULED` hoặc đang `ACTIVE`.
- a. Admin chọn đăng ký `APPROVED`, bấm "Gỡ khỏi phiên", **bắt buộc nhập lý do**.
- b. flashsale-service kiểm tra đăng ký đang `APPROVED` và phiên `SCHEDULED`/`ACTIVE`.
- c. Nếu dữ liệu của món **đã có trong Redis** (phiên đã nạp sẵn hoặc đang `ACTIVE`): ghi **Redis trước** `HSET fs:item:{itemId} status REMOVED`. Từ lúc này Lua script từ chối mọi lượt giữ mới của món.
- d. Ghi **database sau**: `flash_sale_items.status = REMOVED`, `review_note` = lý do, `reviewed_by`, `reviewed_at`. Nếu ghi DB lỗi thì **hoàn tác Redis** (đặt lại `APPROVED`) và báo lỗi.
- e. **Lượt giữ đã có trước thời điểm gỡ vẫn hợp lệ:** khách vẫn thanh toán, đơn đi tiếp như thường; hết hạn giữ chỗ thì hoàn kho như thường (hoàn kho không bị chặn bởi `REMOVED`, nhưng khách không mua lại được vì món đã bị chặn).
- f. Thông báo Merchant là mục Should và cần sự kiện chưa có (ĐM-03); mặc định Merchant thấy trạng thái "Đã gỡ khỏi phiên" kèm lý do trong UC27.
- Tự động gỡ khi món bị gỡ toàn nền tảng ở UC32.3 cần `DishRemoved`: Could (ĐM-03). Hiện Admin gỡ thủ công bằng UC35.3.

**Luồng ngoại lệ:** hai Admin xử lý cùng đăng ký: khóa lạc quan/cập nhật có điều kiện, người sau được báo "đã được xử lý". Duyệt/từ chối khi phiên đã `ACTIVE`/`ENDED`/`CANCELLED`: từ chối.
**Ghi chú kỹ thuật:** đăng ký được duyệt **sau khi** Scheduler đã nạp sẵn Redis sẽ không được nạp; cần chặn duyệt trong khoảng đó hoặc nạp bổ sung riêng món đó, chốt khi viết plan. Nếu món bị gỡ khi phiên còn `SCHEDULED` và chưa nạp Redis, chỉ cần ghi DB (UC39.1 chỉ nạp `APPROVED`).

---

## UC39 – Mở/đóng phiên Flash Sale

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Bộ lập lịch (Scheduler) của flashsale-service |
| Mô tả | Tự nạp suất bán vào Redis trước giờ, mở phiên đúng giờ, đóng phiên và đối soát tồn kho |
| Ưu tiên, service | Must; flashsale-service; notification-service nhận sự kiện |
| Tiền điều kiện | Có phiên `SCHEDULED` với các đăng ký `APPROVED` |
| Hậu điều kiện | Mở: phiên `ACTIVE`, Redis sẵn sàng. Đóng: phiên `ENDED`, có bản ghi đối soát, Redis của phiên bị xóa |
| Quan hệ | «include» UC39.1 Nạp suất bán vào Redis; «include» UC39.2 Đối soát tồn kho |

**Luồng chính – mở phiên:**
1. Bộ lập lịch của flashsale-service chạy định kỳ, tìm các phiên `SCHEDULED` sắp tới giờ bắt đầu.
2. «include» **UC39.1 Nạp suất bán vào Redis** (Cache Pre-warming): trước giờ bắt đầu một khoảng ngắn, flashsale-service đọc các đăng ký **`APPROVED`** của phiên từ database và nạp vào Redis: `fs:session:{sessionId}`; với từng món `fs:item:{itemId}` (có `maxPerCustomer`, `status = APPROVED`), `fs:stock:{itemId}` = số suất còn lại (bằng `total_quantity` khi chưa bán); `fs:buyers:{itemId}` bắt đầu là tập rỗng (trong Redis một SET rỗng chính là key chưa tồn tại, không cần tạo). TTL = `end_at` + 1 ngày [ĐC-15].
3. Đúng giờ bắt đầu, flashsale-service chuyển phiên sang `ACTIVE` (cập nhật có điều kiện/`version` để không đụng Admin đang sửa) và phát `FlashSaleSessionStarted` lên `flashsale-events`.
4. notification-service nhận sự kiện và đẩy thông báo chung qua `/topic/flash-sale`. Trang Flash Sale (UC05) chuyển từ đếm ngược sang cho phép mua (UC16).

**Luồng chính – đóng phiên:**
5. Đến giờ kết thúc, flashsale-service chuyển phiên sang `ENDED` và từ chối mọi yêu cầu mua mới (Lua/kiểm tra phiên không còn `ACTIVE`).
6. «include» **UC39.2 Đối soát tồn kho Redis ↔ DB:** sau khi hết thời hạn giữ chỗ H của lượt giữ cuối cùng, flashsale-service với từng món lấy số suất còn lại trên Redis (`redis_remaining`) và tính **tổng `quantity` của các lượt giữ chưa hoàn kho** trong DB (`db_active_count`). Hai số này cùng với `total_quantity` phải khớp: `difference` (cột tính sẵn của `flash_sale_reconciliations`) phải bằng 0 [ĐC-02].
7. flashsale-service ghi bản ghi đối soát và số suất đã bán chính thức vào database. Nếu hai bên lệch nhau, ghi cảnh báo vào log để kiểm tra; tổng đã bán không bao giờ vượt số suất (CHECK `sold_quantity BETWEEN 0 AND total_quantity` là lớp chặn thứ hai sau Redis).
8. flashsale-service xóa dữ liệu của phiên khỏi Redis.

**Luồng thay thế / ngoại lệ:**
- 2a. **Chạy lặp hoặc Scheduler khởi động lại:** việc nạp phải **không ghi đè** tồn kho đang có (chỉ nạp khi key chưa tồn tại), nếu không `fs:stock` bị đặt lại về đầy và gây bán vượt.
- 2b. Phiên không có đăng ký `APPROVED`: vẫn mở, không có món (hoặc bỏ qua, chốt khi code).
- 3a. Redis lỗi khi nạp: không mở phiên, cảnh báo log, thử lại ở lần quét kế tiếp trước giờ bắt đầu.
- 6a. Đóng phiên nhưng còn lượt giữ `RESERVED` chưa hết hạn: chờ qua H rồi mới đối soát. Hủy đơn Flash Sale xảy ra **sau** khi đã đối soát và xóa Redis (quán từ chối, `CONFIRMATION_TIMEOUT`, khách hủy): ĐM-04.
- Nhật ký `flash_sale_reconciliations` là minh chứng sau load test (1.000 người tranh 100 suất, tồn kho cuối khớp).

---

## UC16 – Săn mua món Flash Sale

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Khách hàng |
| Mô tả | Giữ suất món Flash Sale bằng trừ kho nguyên tử trên Redis rồi tạo đơn bất đồng bộ |
| Ưu tiên, service | Must; flashsale-service (giữ suất), order-service (tạo đơn), notification-service |
| Tiền điều kiện | Khách đã đăng nhập; có địa chỉ giao hàng mặc định (UC12); phiên `ACTIVE`; món `APPROVED` trong phiên |
| Hậu điều kiện | Thành công: có `flash_sale_reservations` (`RESERVED`, sau đó `ORDERED`), kho Redis đã trừ `quantity`, có đơn `FLASH_SALE` ở `PENDING_PAYMENT`. Thất bại: không đổi kho |
| Quan hệ | «include» UC15 Thanh toán đơn hàng (VNPay trong hạn giữ chỗ) |

**Luồng chính:**
1. Khách mở phiên đang diễn ra (UC05), chọn món, **chọn số lượng** (từ 1 đến `maxPerCustomer` của món, mặc định 1) và bấm "Mua ngay" [ĐC-02].
2. API Gateway xác thực JWT và áp dụng **rate limit theo mã người dùng** (đếm trên Redis, chặt hơn ở route mua Flash Sale). Vượt ngưỡng thì trả lỗi 429, yêu cầu không tới flashsale-service.
3. flashsale-service (có **Bulkhead** giới hạn số yêu cầu xử lý đồng thời) kiểm tra phiên đang `ACTIVE` và món thuộc phiên, chỉ đọc Redis.
4. flashsale-service chạy **Lua script** trên Redis, toàn bộ trong một lần thực thi nguyên tử, không yêu cầu nào chen giữa:
   - Kiểm tra món chưa bị gỡ (`status` = `APPROVED`).
   - Kiểm tra `quantity` ≤ `maxPerCustomer`.
   - Kiểm tra khách chưa có trong tập `fs:buyers`.
   - Kiểm tra số suất còn lại ≥ `quantity`.
   - Nếu tất cả đạt: `DECRBY fs:stock quantity` và `SADD fs:buyers khách`. Nếu không đạt: trả ngay kết quả "đã ngừng bán" (món bị gỡ), "vượt hạn mức", "đã mua" hoặc "hết suất".
5. Khi giữ suất thành công, flashsale-service tạo mã giữ chỗ (UUID) và, trong **một giao dịch database**, ghi `flash_sale_reservations` (`RESERVED`, `quantity`, `unit_price` = giá sale, `expires_at` = bây giờ + H), tăng `sold_quantity` đúng `quantity`, và ghi outbox. Job outbox phát `FlashSaleReserved` (mã giữ chỗ, khách, món, giá sale, số lượng, hạn giữ chỗ H) lên `flashsale-events`.
6. flashsale-service trả ngay cho khách "Đã giữ suất, đang tạo đơn" kèm giờ hết hạn, **không chờ tạo đơn xong**.
7. order-service đọc sự kiện theo tốc độ xử lý của mình (**Queue-Based Load Leveling**). order-service kiểm tra mã giữ chỗ chưa được dùng để tránh tạo đơn trùng (`processed_events` và `uq_orders_reservation`).
8. order-service lấy địa chỉ mặc định của khách từ identity-service (Feign) và tạo **đơn Flash Sale riêng, không qua giỏ hàng**: `order_type = FLASH_SALE`, `flash_sale_reservation_id`, đúng **một dòng món** (giá sale, `original_price`, số lượng = `quantity` của lượt giữ), `shipping_fee` = phí giao của quán như đơn thường (3B; lấy qua Feign restaurant-service hoặc payload sự kiện, chốt khi viết plan), thanh toán VNPay, trạng thái `PENDING_PAYMENT`, `payment_deadline` = hạn giữ chỗ (`expires_at`).
9. order-service phát `OrderCreated`. flashsale-service nhận và chuyển lượt giữ sang `ORDERED` (ghi `order_id`). notification-service báo cho khách qua WebSocket rằng đơn đã sẵn sàng thanh toán.
10. «include» UC15 Thanh toán đơn hàng qua VNPay trong thời hạn giữ chỗ H. Sau khi thanh toán thành công, đơn đi tiếp như đơn thường (UC25, UC26). Nếu quá hạn mà chưa trả, UC40 hủy đơn và hoàn suất.

**Luồng thay thế / ngoại lệ:**
- 2a. Rate limit: 429, khách thử lại.
- 4a. Từ chối bởi Lua: hết suất, đã mua (khách bấm lại hoặc bấm trên hai thiết bị), vượt hạn mức, món đã gỡ, phiên không còn `ACTIVE`: trả mã rõ ràng, không đổi kho.
- 5a. Ghi DB hoặc outbox ở bước 5 lỗi sau khi đã trừ kho Redis: **hoàn tác Redis** (`INCRBY` lại `quantity` và `SREM` khách) rồi trả lỗi để khách thử lại (đề xuất kỹ thuật theo cùng cách xử lý của UC35.3; xác nhận khi viết plan).
- 8a. order-service không tạo được đơn (khách chưa có địa chỉ mặc định, Feign lỗi, Circuit Breaker mở): lượt giữ vẫn `RESERVED` tới `expires_at`; **job dự phòng** của flashsale-service (chỉ mục `idx_flash_sale_reservations_expiring`) chuyển `RELEASED` (`ORDER_NOT_CREATED`) và hoàn kho. Khách được báo qua giao diện (không có đơn tạo ra).
- E1. Redis lỗi: Gateway trả 503 cho route cần đăng nhập; không giữ suất nào.
- E2. Kafka chậm: khách đã được báo "đang tạo đơn"; giao diện kiểm tra lại đơn trong vài giây.
- 10a. Khách hủy đơn trước khi thanh toán (UC17) hoặc quán từ chối sau khi thanh toán (UC25): lượt giữ `RELEASED` (`ORDER_CANCELLED`), hoàn kho, khách được mua lại nếu phiên còn mở [ĐC-12, ĐM-14].

**Quy tắc nghiệp vụ:** mỗi khách tối đa một lượt giữ cho mỗi món (lớp thứ nhất: Redis SET; lớp thứ hai: chỉ mục `uq_flash_sale_reservations_one_per_customer` loại trừ `RELEASED`); chỉ VNPay; không vượt tổng số suất ở cả Redis và DB; đơn một món. **Ghi chú kỹ thuật:** đơn Flash Sale giao tới **địa chỉ mặc định** của khách; hạn thanh toán = H, không dùng X.

---

## UC40 – Hủy đơn quá hạn

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Bộ lập lịch (Scheduler) của order-service. Phụ: Cổng thanh toán VNPay |
| Mô tả | Tự hủy đơn chưa thanh toán đúng hạn hoặc quán chưa xác nhận đúng hạn; hoàn tiền và hoàn kho |
| Ưu tiên, service | Must; order-service, payment-service, flashsale-service |
| Tiền điều kiện | Có đơn quá `payment_deadline` hoặc `confirm_deadline` |
| Hậu điều kiện | Đơn `CANCELLED` với lý do tương ứng; đã trả VNPay thì được hoàn toàn bộ; đơn Flash Sale trả suất về kho |
| Quan hệ | «extend» UC40.1 Hoàn kho suất Flash Sale; «extend» UC40.2 Hoàn tiền qua VNPay |

**Luồng chính:**
1. Bộ lập lịch của order-service chạy định kỳ theo chu kỳ cấu hình.
2. order-service tìm hai loại đơn quá hạn (hai chỉ mục có điều kiện): đơn `PENDING_PAYMENT` quá `payment_deadline` (X = 10 phút; đơn Flash Sale: H = 5 phút); đơn `PENDING_CONFIRMATION` quá `confirm_deadline` (Y = 7 phút) mà quán chưa xác nhận.
3. Với từng đơn, order-service chuyển sang `CANCELLED` kèm lý do `PAYMENT_TIMEOUT` hoặc `CONFIRMATION_TIMEOUT` bằng **cập nhật có điều kiện** (và `version`). Đơn nào vừa đổi trạng thái (khách vừa thanh toán, quán vừa xác nhận) thì bỏ qua.
4. order-service phát `OrderCancelled` kèm lý do cho từng đơn đã hủy.
5. «extend» UC40.2 Hoàn tiền qua VNPay: chỉ khi đơn đã trả VNPay mà quán chưa xác nhận (tức `CONFIRMATION_TIMEOUT`). payment-service gọi API hoàn tiền VNPay qua Adapter với toàn bộ số tiền, ghi `refunds` (`CONFIRMATION_TIMEOUT`) và phát `PaymentRefunded`. Đơn `PAYMENT_TIMEOUT` chưa thanh toán thì `payments` chuyển `CANCELLED`, không có gì để hoàn.
6. «extend» UC40.1 Hoàn kho suất Flash Sale: chỉ với đơn Flash Sale. flashsale-service chuyển lượt giữ sang `RELEASED` (`release_reason` = `PAYMENT_TIMEOUT` khi đơn hủy vì quá hạn thanh toán; `ORDER_CANCELLED` với các lý do hủy khác), cộng lại đúng `quantity` suất cho món trên Redis bằng lệnh nguyên tử (`INCRBY fs:stock` và `SREM fs:buyers`) và giảm `sold_quantity` tương ứng (số suất đang giữ hoặc đã bán), ghi nhận số suất đã hoàn để đối soát (UC39.2). Trường hợp muộn sau khi phiên đóng: ĐM-04.
7. notification-service báo khách đơn đã bị hủy do quá hạn (kèm thông tin hoàn tiền nếu có). Với đơn quá hạn xác nhận, hệ thống báo cả quán.
8. **IPN thành công tới sau khi đơn đã bị hủy:** payment-service hoàn tiền ngay cho giao dịch đó (chi tiết ở UC41 bước 5a; lý do hoàn tiền: ĐM-05).

**Luồng thay thế / ngoại lệ:**
- 3a. Đơn đã đổi trạng thái giữa lúc quét và lúc cập nhật: bỏ qua (không lỗi).
- 6a. **Job dự phòng của flashsale-service** (độc lập với UC40): lượt giữ còn `RESERVED` quá `expires_at` mà chưa có đơn (order-service chậm hoặc lỗi) thì chuyển `RELEASED` (`ORDER_NOT_CREATED`) và hoàn kho. Khóa lạc quan `version` của lượt giữ bảo đảm hai đường hoàn kho (`OrderCancelled` và job dự phòng) **không hoàn hai lần**.
- E1. VNPay hoàn tiền lỗi: `refunds` ở `PENDING`, thử lại; quá số lần thì `FAILED`, Admin xử lý tay. Đơn vẫn đã hủy.
- E2. Scheduler chạy hai instance: cập nhật có điều kiện bảo đảm mỗi đơn chỉ hủy một lần.
**Quy tắc:** X, Y, H đọc từ cấu hình lúc **tạo bản ghi** và lưu thành hạn chót trên bản ghi; đổi cấu hình không ảnh hưởng đơn cũ. Khi demo đặt 1–2 phút để thấy hủy tự động và hoàn kho.
