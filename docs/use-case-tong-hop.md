# Tổng hợp use case – Đồ án 2: Hệ thống giao đồ ăn trực tuyến tích hợp Flash Sale

> **Tài liệu ngữ cảnh cho phiên đặc tả use case.** Cập nhật: 2026-10-28 (bản trước: 2026-10-07). **Đồng bộ tính năng 011 (2026-12-15):** chỉ sửa các dòng tóm tắt UC14, UC15, UC17, UC40, UC41 (và UC40.2, UC41.1, UC41.2), hai quy tắc ở mục 6 và điểm mở số 3 ở mục 7; đặc tả chi tiết (`dac-ta-use-case-chi-tiet-p4.md`, `p5.md`) chưa sửa.
> Claude / AI đọc file này: đây là kết quả của phiên phân tích use case (đã chốt với sinh viên). Đọc kèm `ke-hoach-do-an-2.md` (phạm vi, kiến trúc, Nhật ký quyết định đến 2026-10-07) **và `docs/tien-do-thiet-ke-csdl.md` (quyết định từ 2026-10-20 trở đi; khi lệch kế hoạch thì theo file tiến độ)**. Khi phạm vi use case thay đổi, cập nhật các file liên quan.
> **Thay đổi so với bản 2026-10-07 (đã chốt 2026-10-28):** thêm use case con **UC35.3 Gỡ món khỏi phiên Flash Sale**; Flash Sale chuyển sang hạn mức mua nhiều suất (UC16, UC27); giá trị thời hạn X, Y, H đã chốt; các quy tắc ở mục 6 và điểm còn mở ở mục 7 đã cập nhật. **Biểu đồ phân rã đã vẽ UC35.3 (trang 5, phân hệ Quản trị) và đổi tên UC27.2 (trang 3, phân hệ Nhà hàng) ngày 2026-10-28**; file `use-case-phan-ra.drawio` nằm trên máy sinh viên, PDF `use-case-hinh-ve.pdf` chưa xuất lại.

## 1. Bối cảnh ngắn

- Đồ án đại học, 1 sinh viên, 12 tuần. Mục tiêu: làm nổi bật kiến trúc microservices (Spring Boot/Cloud, Kafka, PostgreSQL mỗi service một DB, Redis) và Flash Sale không bán vượt số suất.
- 9 service: `api-gateway`, `discovery-server`, `config-server`, `identity-service`, `restaurant-service`, `order-service`, `payment-service`, `flashsale-service`, `notification-service`.
- Phiên bản: Java 21, **Spring Boot 4.x + Spring Cloud 2025.1.x** (chốt 2026-10-28).
- Không có tác nhân Tài xế: nhà hàng tự giao và tự cập nhật trạng thái giao.
- Mỗi đơn chỉ thuộc một nhà hàng. VNPay trả trước, quán xác nhận sau; COD trả khi nhận. Đơn Flash Sale chỉ thanh toán VNPay và **chỉ chứa một món**.

## 2. Trạng thái công việc

| Việc | Trạng thái | Sản phẩm |
| --- | --- | --- |
| Chốt tác nhân, 42 use case, MoSCoW | Xong | Bảng ở mục 4 file này và mục 4 file kế hoạch |
| Biểu đồ use case tổng quát (theo phân hệ) | Xong | `use-case-tong-quat-theo-phan-he.drawio` – Hình 1 trong `use-case-hinh-ve.pdf` (file nằm trên máy sinh viên) |
| Biểu đồ phân rã 6 phân hệ | Xong, **đã có UC35.3** (2026-10-28) | `use-case-phan-ra.drawio` (6 trang) – Hình 2–7 trong `use-case-hinh-ve.pdf` (**chưa xuất lại PDF**) |
| **Đặc tả chi tiết từng use case** | **Việc tiếp theo** | Theo mẫu ở mục 9 |
| ERD, thiết kế CSDL | Xong (2026-10-20, cập nhật 2026-10-28) | `csdl-erd.drawio`, `database/*.sql`, `docs/thiet-ke-csdl.md`, `docs/ma-sql-tao-database.md` |
| Sequence diagram, API (OpenAPI), wireframe | Chưa làm; làm sát tuần cần dùng | – |

## 3. Tác nhân

| Tác nhân | Loại | Ghi chú mô hình hóa |
| --- | --- | --- |
| Khách vãng lai (Guest) | Chính | Chưa đăng nhập. Tra cứu, đăng ký tài khoản khách hàng hoặc đăng ký đối tác |
| Người dùng đã đăng ký | Chính, **trừu tượng** | Kế thừa Guest. Giữ use case tài khoản dùng chung (UC08–UC11) |
| Khách hàng (Customer) | Chính | Kế thừa Người dùng đã đăng ký (gián tiếp kế thừa Guest) |
| Chủ nhà hàng (Merchant) | Chính | Kế thừa Người dùng đã đăng ký. **Mỗi Merchant sở hữu đúng một nhà hàng** (chốt 2026-10-28) |
| Quản trị viên (Admin) | Chính | **Không kế thừa** ai. Tài khoản tạo sẵn bằng dữ liệu khởi tạo, không tự đăng ký, không có Quên mật khẩu. Chỉ nối trực tiếp UC08, UC10 và Phân hệ Quản trị |
| Cổng thanh toán VNPay | Phụ, hệ thống ngoài | Khởi phát IPN (UC41); tham gia thanh toán (UC15) và hoàn tiền (UC40.2) |
| Dịch vụ Email (SMTP) | Phụ, hệ thống ngoài | Xác thực email (C01), gửi email thông báo (UC42) |
| Bộ lập lịch (Scheduler) | Phụ, tác vụ tự động | Khởi phát UC39, UC40 |

Chuỗi kế thừa trên biểu đồ: Khách hàng → Người dùng đã đăng ký → Khách vãng lai; Chủ nhà hàng → Người dùng đã đăng ký.

## 4. Danh sách 42 use case

42 use case: **31 Must, 7 Should, 4 Could** (không đổi; UC35.3 là use case con nên không tính thêm). Cột "Tên trên biểu đồ" là tên dùng thống nhất trong mọi hình vẽ và nên dùng làm tên chính khi đặc tả; cột "Phạm vi" ghi phần chi tiết đi kèm.

| Mã | Tên trên biểu đồ | Phạm vi | Tác nhân | Service | Ưu tiên | Phân hệ |
| --- | --- | --- | --- | --- | --- | --- |
| UC01 | Xem danh sách nhà hàng | | Guest | restaurant | Must | Khách vãng lai |
| UC02 | Tìm kiếm nhà hàng, món ăn | Kèm lọc theo loại hình, giá, điểm đánh giá | Guest | restaurant | Must | Khách vãng lai |
| UC03 | Xem chi tiết nhà hàng, thực đơn | | Guest | restaurant | Must | Khách vãng lai |
| UC04 | Đọc đánh giá | Đánh giá nhà hàng, món ăn | Guest | restaurant | Should | Khách vãng lai |
| UC05 | Xem phiên Flash Sale | Phiên đang và sắp diễn ra | Guest | flashsale | Must | Khách vãng lai |
| UC06 | Đăng ký tài khoản khách hàng | | Guest | identity | Must | Khách vãng lai |
| UC07 | Đăng ký đối tác nhà hàng | Kèm thông tin quán, giấy tờ cơ sở | Guest | identity, restaurant | Must | Khách vãng lai |
| UC08 | Đăng nhập, đăng xuất | Đăng xuất thu hồi token | Người dùng đã đăng ký, Admin | identity | Must | Tài khoản dùng chung |
| UC09 | Quên mật khẩu | Đặt lại qua email | Người dùng đã đăng ký (Customer, Merchant) | identity, notification | Should | Tài khoản dùng chung |
| UC10 | Quản lý hồ sơ cá nhân | Cập nhật thông tin, đổi mật khẩu | Người dùng đã đăng ký, Admin | identity | Must | Tài khoản dùng chung |
| UC11 | Nhận thông báo | | Người dùng đã đăng ký (Customer, Merchant) | notification | Must | Tài khoản dùng chung |
| UC12 | Quản lý địa chỉ giao hàng | | Customer | identity | Must | Khách hàng |
| UC13 | Quản lý giỏ hàng | Một quán mỗi giỏ, ghi chú từng món | Customer | order | Must | Khách hàng |
| UC14 | Đặt hàng | Đơn COD bắt đầu ở "chờ quán xác nhận"; đơn VNPay bắt đầu ở "chờ thanh toán" với hạn thanh toán `payment_deadline` = lúc tạo + X | Customer | order | Must | Khách hàng |
| UC15 | Thanh toán đơn hàng | COD/VNPay; kết quả VNPay do IPN (UC41) quyết định, không lấy từ trang quay về | Customer, VNPay | payment | Must | Khách hàng |
| UC16 | Săn mua món Flash Sale | Một lượt giữ mỗi món, gồm nhiều suất (≤ hạn mức) | Customer | flashsale, order | Must | Khách hàng |
| UC17 | Hủy đơn hàng | Hủy được khi đơn "chờ thanh toán" hoặc "chờ quán xác nhận"; đơn VNPay đã trả thì hoàn toàn bộ | Customer | order, payment | Must | Khách hàng |
| UC18 | Theo dõi trạng thái đơn | Real-time (WebSocket) | Customer | order, notification | Must | Khách hàng |
| UC19 | Xem lịch sử đơn hàng | Kèm xem chi tiết đơn | Customer | order | Must | Khách hàng |
| UC20 | Viết đánh giá | Món ăn, nhà hàng | Customer | restaurant | Should | Khách hàng |
| UC21 | Áp dụng mã giảm giá | | Customer | order | Could | Khách hàng |
| UC22 | Quản lý thông tin nhà hàng | Kèm cập nhật giấy tờ cơ sở, loại hình quán | Merchant | restaurant | Must | Nhà hàng |
| UC23 | Cập nhật trạng thái hoạt động | Mở/tạm ngưng nhận đơn, còn/hết món | Merchant | restaurant | Must | Nhà hàng |
| UC24 | Quản lý thực đơn | Danh mục, món ăn; gửi món để duyệt | Merchant | restaurant | Must | Nhà hàng |
| UC25 | Xác nhận, từ chối đơn hàng | | Merchant | order, payment | Must | Nhà hàng |
| UC26 | Cập nhật trạng thái đơn | Chuẩn bị, đang giao, đã giao | Merchant | order | Must | Nhà hàng |
| UC27 | Đăng ký món Flash Sale | Kèm giá sale, số suất, hạn mức mỗi khách | Merchant | flashsale | Must | Nhà hàng |
| UC28 | Xem báo cáo kinh doanh | | Merchant | order | Should | Nhà hàng |
| UC29 | Xem đánh giá của quán | Kèm phản hồi đánh giá | Merchant | restaurant | Could | Nhà hàng |
| UC30 | Quản lý người dùng | Khóa/mở khóa | Admin | identity | Must | Quản trị |
| UC31 | Duyệt nhà hàng | Xem giấy tờ cơ sở | Admin | restaurant | Must | Quản trị |
| UC32 | Kiểm duyệt món ăn | Duyệt, từ chối, gỡ món vi phạm | Admin | restaurant | Must | Quản trị |
| UC33 | Quản lý loại hình quán | Danh sách đang nạp sẵn; giao diện quản lý là Could | Admin | restaurant | Could | Quản trị |
| UC34 | Quản lý phiên Flash Sale | Khung giờ | Admin | flashsale | Must | Quản trị |
| UC35 | Duyệt món tham gia Flash Sale | Kèm từ chối đăng ký, **gỡ món khỏi phiên** | Admin | flashsale | Must | Quản trị |
| UC36 | Ẩn đánh giá vi phạm | | Admin | restaurant | Could | Quản trị |
| UC37 | Giám sát đơn hàng | Toàn hệ thống | Admin | order | Should | Quản trị |
| UC38 | Xem dashboard thống kê | | Admin | order, flashsale | Should | Quản trị |
| UC39 | Mở/đóng phiên Flash Sale | Tự động | Scheduler | flashsale | Must | Tác vụ tự động |
| UC40 | Hủy đơn quá hạn | Chưa thanh toán (có ân hạn G), quán chưa xác nhận; hoàn kho, hoàn tiền. Từ 011: bộ lập lịch của order-service hủy đơn và hoàn tiền; hoàn kho Flash Sale (UC40.1) chưa làm | Scheduler | order, flashsale, payment | Must | Tác vụ tự động |
| UC41 | Xử lý kết quả thanh toán (IPN) | Thành công khi `vnp_ResponseCode` và `vnp_TransactionStatus` cùng bằng `00`; IPN thành công đến sau khi đơn đã hủy thì hoàn tiền (lý do `LATE_PAYMENT`) | VNPay | payment | Must | Tác vụ tự động |
| UC42 | Gửi email thông báo | | Email (SMTP) | notification | Should | Tác vụ tự động |

## 5. Phân rã theo phân hệ

Quy ước mã use case con: `UCxx.n` thuộc use case gốc UCxx; `C01` là use case con dùng chung cho nhiều use case gốc.
- «include»: bước **bắt buộc** – use case gốc luôn gọi use case con; mũi tên đi từ gốc sang con.
- «extend»: bước **tùy chọn**, chỉ xảy ra khi có điều kiện; mũi tên đi từ con về gốc.

### 5.1 Phân hệ Khách vãng lai (trang 1, Hình 2)

Tác nhân: Khách vãng lai nối 7 use case gốc UC01–UC07; Dịch vụ Email nối C01.

| Mã | Use case con | Quan hệ | Ghi chú |
| --- | --- | --- | --- |
| UC02.1 | Lọc theo loại hình quán | «extend» UC02 | Loại hình là danh sách nạp sẵn (mục 6) |
| UC02.2 | Lọc theo khoảng giá | «extend» UC02 | |
| UC02.3 | Lọc theo điểm đánh giá | «extend» UC02 | Chỉ có khi đã làm phần đánh giá (Should) |
| C01 | Xác thực email | UC06, UC07 «include» | Dùng chung với UC09; tác nhân phụ Dịch vụ Email. **Triển khai (chốt 2026-10-28, điểm 3A):** tuần 3 chưa gửi được email nên tài khoản tạo ở trạng thái `ACTIVE` ngay; bật xác thực email ở tuần 7 nếu còn thời gian |
| UC07.1 | Khai báo thông tin nhà hàng | UC07 «include» | Tên, địa chỉ, số điện thoại, chọn 1–2 loại hình |
| UC07.2 | Tải lên giấy tờ cơ sở | UC07 «include» | Giấy phép kinh doanh, giấy chứng nhận cơ sở đủ điều kiện an toàn thực phẩm |

**Cách thực hiện UC07 (chốt 2026-10-28, QĐ8):** frontend điều phối hai bước: tạo tài khoản Merchant ở identity-service trước, rồi nộp hồ sơ quán và giấy tờ ở restaurant-service. Bước hai lỗi thì Merchant đăng nhập và nộp lại ("hồ sơ chưa hoàn tất"). Tuần 3 chỉ làm phần tài khoản.

### 5.2 Phân hệ Khách hàng (trang 2, Hình 3)

Tác nhân: Khách hàng nối 8 use case gốc UC12, UC13, UC14, UC16, UC17, UC18, UC19, UC20. **UC15 và UC21 nằm ở cột use case con** (không nối thẳng với Khách hàng) vì bản chất là một phần của use case khác. VNPay nối UC15.

| Mã | Use case con | Quan hệ | Ghi chú |
| --- | --- | --- | --- |
| UC12.1 | Thêm địa chỉ | «extend» UC12 | |
| UC12.2 | Sửa địa chỉ | «extend» UC12 | Có thể đặt làm địa chỉ mặc định |
| UC12.3 | Xóa địa chỉ | «extend» UC12 | |
| UC13.1 | Thêm món vào giỏ | «extend» UC13 | Guest bấm thêm thì phải đăng nhập |
| UC13.2 | Cập nhật số lượng, ghi chú | «extend» UC13 | Ghi chú tự do, không đổi giá |
| UC13.3 | Xóa món khỏi giỏ | «extend» UC13 | |
| UC14.1 | Chọn địa chỉ giao hàng | UC14 «include» | Lấy từ UC12 |
| UC15 | Thanh toán đơn hàng | UC14, UC16 «include» | Hai nhánh: COD (chỉ chọn trả khi nhận) và VNPay (chuyển sang cổng). Đơn Flash Sale chỉ VNPay. Nhánh VNPay (011): payment-service tạo thanh toán khi nhận `OrderCreated`; khách lấy liên kết thanh toán của đơn (mỗi lần một giao dịch, hết hạn đúng hạn thanh toán của đơn); thanh toán thành công thì đơn sang "chờ quán xác nhận", thất bại thì đơn bị hủy `PAYMENT_FAILED` |
| UC21 | Áp dụng mã giảm giá | «extend» UC14 | Could |
| UC19.1 | Xem chi tiết đơn hàng | «extend» UC19 | |

### 5.3 Phân hệ Nhà hàng (trang 3, Hình 4)

Tác nhân: Chủ nhà hàng nối 8 use case gốc UC22–UC29.

| Mã | Use case con | Quan hệ | Ghi chú |
| --- | --- | --- | --- |
| UC22.1 | Cập nhật giấy tờ cơ sở | «extend» UC22 | Giấy mới được Admin xem lại; trong lúc chờ quán vẫn hoạt động |
| UC23.1 | Mở/tạm ngưng nhận đơn | «extend» UC23 | order-service kiểm tra trạng thái này khi đặt hàng |
| UC23.2 | Đánh dấu còn/hết món | «extend» UC23 | Không cần duyệt lại |
| UC24.1 | Quản lý danh mục món | «extend» UC24 | Nhóm món do quán tự đặt (Món chính, Đồ uống…), khác loại hình quán |
| UC24.2 | Thêm món mới | «extend» UC24 | Món mới ở trạng thái chờ duyệt |
| UC24.3 | Sửa thông tin món | «extend» UC24 | Sửa tên/mô tả/ảnh/giấy tờ → chờ duyệt lại, tạm ẩn; đổi giá → không cần duyệt |
| UC24.4 | Xóa món | «extend» UC24 | Nên là xóa mềm (ẩn) vì đơn cũ còn tham chiếu |
| UC24.5 | Tải lên giấy tờ của món | «extend» UC24.2 và UC24.3 | **Tùy chọn** (ví dụ giấy nguồn gốc nguyên liệu); nhánh cấp 2 |
| UC25.1 | Xem chi tiết đơn hàng | UC25 «include» | Phải thấy ghi chú từng món trước khi xác nhận |
| UC26.1 | Chuyển sang đang chuẩn bị | «extend» UC26 | |
| UC26.2 | Chuyển sang đang giao | «extend» UC26 | Phát `OrderDelivering` |
| UC26.3 | Xác nhận đã giao | «extend» UC26 | Phát `OrderCompleted`; với COD đồng thời ghi nhận đã thu tiền |
| UC27.1 | Chọn phiên Flash Sale | UC27 «include» | Chỉ món đã được duyệt |
| UC27.2 | Khai báo giá sale, số suất, hạn mức mỗi khách | UC27 «include» | **Hạn mức** = số suất tối đa một khách mua trong một lượt (mặc định 1, từ 1 đến 99, không vượt tổng số suất); cột `max_per_customer` |
| UC28.1 | Lọc theo khoảng thời gian | «extend» UC28 | |
| UC29.1 | Phản hồi đánh giá | «extend» UC29 | Could |

### 5.4 Tài khoản dùng chung (trang 4, Hình 5)

Tác nhân: Người dùng đã đăng ký nối UC08, UC09, UC10, UC11; Quản trị viên chỉ nối UC08, UC10; Dịch vụ Email nối C01. Trên biểu đồ có một chỗ hai đường bắt chéo (khó tránh vì hai tác nhân cùng nối hai use case).

| Mã | Use case con | Quan hệ | Ghi chú |
| --- | --- | --- | --- |
| C01 | Xác thực email | UC09 «include» | Gửi liên kết/mã đặt lại mật khẩu |
| UC08.1 | Đăng nhập bằng Google | «extend» UC08 | Could (OAuth2) |
| UC10.1 | Cập nhật thông tin cá nhân | «extend» UC10 | |
| UC10.2 | Đổi mật khẩu | «extend» UC10 | Admin dùng được khi đã đăng nhập |

### 5.5 Phân hệ Quản trị (trang 5, Hình 6)

Tác nhân: Quản trị viên nối 9 use case gốc UC30–UC38. Ở các use case duyệt, **phê duyệt là luồng chính** nên không tách riêng; xem hồ sơ là «include», từ chối là «extend».

| Mã | Use case con | Quan hệ | Ghi chú |
| --- | --- | --- | --- |
| UC30.1 | Khóa tài khoản | «extend» UC30 | Thu hồi **ngay** mọi token đang dùng: identity ghi Redis `auth:user-revoked:{userId}`, Gateway từ chối token cấp trước thời điểm khóa (chốt 2026-10-28, QĐ6) |
| UC30.2 | Mở khóa tài khoản | «extend» UC30 | |
| UC31.1 | Xem hồ sơ, giấy tờ cơ sở | UC31 «include» | |
| UC31.2 | Từ chối hồ sơ nhà hàng | «extend» UC31 | Bắt buộc nhập lý do; thông báo Merchant |
| UC32.1 | Xem thông tin, giấy tờ món | UC32 «include» | Giấy tờ món có thể không có |
| UC32.2 | Từ chối món ăn | «extend» UC32 | Bắt buộc nhập lý do |
| UC32.3 | Gỡ món vi phạm | «extend» UC32 | Áp dụng cho món đã duyệt. `REMOVED` là trạng thái cuối: muốn bán lại thì tạo món mới (QĐ3) |
| UC34.1 | Tạo phiên Flash Sale | «extend» UC34 | Khung giờ bắt đầu, kết thúc; các phiên không chồng khung giờ (QĐ2) |
| UC34.2 | Sửa phiên Flash Sale | «extend» UC34 | Chỉ khi phiên chưa diễn ra |
| UC34.3 | Hủy phiên Flash Sale | «extend» UC34 | Chỉ khi phiên chưa diễn ra |
| UC35.1 | Xem danh sách đăng ký | UC35 «include» | Món, giá sale, số suất, hạn mức mỗi khách |
| UC35.2 | Từ chối đăng ký Flash Sale | «extend» UC35 | Bắt buộc nhập lý do |
| **UC35.3** | **Gỡ món khỏi phiên Flash Sale** | «extend» UC35 | **Mới (2026-10-28, điểm 3C).** Áp dụng cho món đã duyệt, khi phiên đang `SCHEDULED` hoặc `ACTIVE`; bắt buộc nhập lý do. **Gỡ = chặn lượt giữ mới; lượt đã giữ trước thời điểm gỡ vẫn hợp lệ** (khách vẫn thanh toán, hết hạn giữ chỗ thì hoàn kho như thường). Món chuyển sang `REMOVED` trong `flash_sale_items`; Redis `fs:item:{itemId}.status = REMOVED` (ghi Redis trước, rồi mới ghi DB). Thông báo Merchant là mục Should |
| UC37.1 | Lọc đơn theo trạng thái | «extend» UC37 | |
| UC37.2 | Xem chi tiết đơn hàng | «extend» UC37 | |
| UC38.1 | Lọc theo khoảng thời gian | «extend» UC38 | |

UC33 (Could) và UC36 (Could) không có use case con.

### 5.6 Tác vụ tự động, hệ thống ngoài (trang 6, Hình 7)

Tác nhân: Bộ lập lịch nối UC39, UC40; VNPay (bên trái) nối UC41; VNPay (bản sao bên phải) nối UC40.2; Dịch vụ Email nối UC42.

| Mã | Use case con | Quan hệ | Ghi chú |
| --- | --- | --- | --- |
| UC39.1 | Nạp suất bán vào Redis | UC39 «include» | Khi mở phiên (Cache Pre-warming); nạp cả `maxPerCustomer` và `status` của món |
| UC39.2 | Đối soát tồn kho | UC39 «include» | Khi đóng phiên, đối soát Redis ↔ DB theo **tổng `quantity`** của các lượt giữ chưa hoàn kho |
| UC40.1 | Hoàn kho suất Flash Sale | «extend» UC40 | Chỉ với đơn Flash Sale; hoàn đúng `quantity` của lượt giữ |
| UC40.2 | Hoàn tiền qua VNPay | «extend» UC40 | Chỉ khi đơn đã trả VNPay mà quán chưa xác nhận. Từ 011, lý do hoàn tiền có bốn giá trị: `CUSTOMER_CANCELLED`, `RESTAURANT_REJECTED`, `CONFIRMATION_TIMEOUT`, `LATE_PAYMENT` (IPN thành công đến sau khi đơn đã hủy) |
| UC41.1 | Kiểm tra chữ ký giao dịch | UC41 «include» | Kiểm trước mọi bước khác; chữ ký sai trả `97` và không đổi dữ liệu; mọi lần gọi đều ghi nhật ký |
| UC41.2 | Bỏ qua thông báo trùng | «extend» UC41 | Idempotent Consumer; IPN lặp lại trả `02`, nhật ký `DUPLICATE`, không đổi dữ liệu |

UC42 không có use case con.

## 6. Quy tắc nghiệp vụ dùng khi đặc tả (tóm tắt)

Bản đầy đủ ở mục 4 file kế hoạch ("Quy tắc nghiệp vụ đã chốt"); các quyết định từ 2026-10-20 ở `docs/tien-do-thiet-ke-csdl.md` (mục 2.1) và lý do ở `docs/quyet-dinh-con-treo.md`.

- **Tài khoản:** đăng xuất thu hồi token bằng Redis blacklist; Admin khóa tài khoản thu hồi ngay mọi token đang dùng; Gateway từ chối token đã thu hồi. Access token 15 phút, refresh token 7 ngày. Tài khoản Admin tạo sẵn, không đăng ký qua giao diện, không có Quên mật khẩu. Đăng ký tài khoản tạo ở trạng thái `ACTIVE` ngay (xem C01 ở mục 5.1).
- **Đối tác:** đăng ký đối tác tạo tài khoản Merchant ở trạng thái chờ duyệt, kèm thông tin quán và giấy tờ cơ sở. Merchant đăng nhập được nhưng chỉ xem trạng thái hồ sơ cho tới khi Admin duyệt. Mỗi Merchant một nhà hàng.
- **Loại hình quán:** 12 loại nạp sẵn – Cơm; Bún, phở, miến; Bánh mì, xôi; Đồ ăn vặt; Trà sữa, đồ uống; Cà phê; Lẩu, nướng; Gà rán, đồ ăn nhanh; Pizza, món Âu; Món chay; Bánh ngọt, tráng miệng; Hải sản. Quán chọn 1–2 loại. Món cụ thể (ví dụ bánh đa) tìm bằng từ khóa.
- **Kiểm duyệt món:** món chỉ hiển thị khi Admin đã duyệt; giấy tờ của món là tùy chọn; món bị gỡ vì vi phạm là trạng thái cuối.
- **Giỏ hàng:** một quán mỗi giỏ (thêm món quán khác thì hỏi xóa giỏ); ghi chú tự do từng món, không có size/topping; cùng món cùng ghi chú thì tăng số lượng; lưu Redis, tự xóa sau 24 giờ; khi đặt hàng kiểm tra lại quán mở, món còn bán, giá.
- **Phí giao hàng:** do quán đặt một mức cố định (mặc định 0); đơn Flash Sale tính phí giao như đơn thường.
- **Thanh toán:** VNPay trả trước → quán xác nhận hoặc từ chối (từ chối thì tự hoàn tiền). COD: quán xác nhận → chuẩn bị → giao → thu tiền.
- **Thời hạn (chốt 2026-10-28):** đơn VNPay chưa trả sau **X = 10 phút** thì hủy; đơn chưa được quán xác nhận sau **Y = 7 phút** thì hủy và hoàn tiền nếu đã trả; lượt giữ suất Flash Sale hết hạn sau **H = 5 phút** thì hoàn kho. Nằm trong cấu hình, đổi được. **Từ 011:** X và Y đọc từ `ORDER_PAYMENT_TIMEOUT` và `ORDER_CONFIRM_TIMEOUT` lúc tạo đơn rồi lưu thành hạn chót trên đơn; thêm **ân hạn G = 30 giây** (`ORDER_PAYMENT_GRACE`) chỉ cho việc hủy đơn quá hạn thanh toán (`PAYMENT_TIMEOUT`), để IPN sát hạn kịp tới; hủy đơn quá hạn xác nhận (`CONFIRMATION_TIMEOUT`) không có ân hạn.
- **Hủy đơn:** khách chỉ hủy được khi quán chưa xác nhận; đã trả VNPay thì hoàn toàn bộ. **Từ 011:** lý do hoàn tiền có thêm `LATE_PAYMENT`: tiền về muộn so với việc đơn đã hủy (IPN thành công đến sau khi đơn bị hủy, hoặc đơn hủy vì `PAYMENT_TIMEOUT`/`PAYMENT_FAILED` mà thanh toán đã `PAID`) cũng được hoàn toàn bộ.
- **Flash Sale:** chỉ VNPay trong thời hạn giữ chỗ H; **mỗi khách tối đa một lượt giữ cho mỗi món, mỗi lượt gồm `quantity` suất không vượt hạn mức `max_per_customer` của món** (quán đặt khi đăng ký, mặc định 1); đơn tạo riêng, **chỉ một món**, không qua giỏ, tạo bất đồng bộ qua Kafka; quá hạn hoàn kho; chỉ món đã duyệt mới đăng ký được; các phiên không chồng khung giờ; Admin gỡ món khỏi phiên (UC35.3) thì chặn lượt giữ mới nhưng lượt đã giữ vẫn hợp lệ.
- **Đánh giá:** chỉ đơn đã hoàn tất, mỗi đơn một lần; chấm sao từng món kèm nhận xét chung; điểm quán = trung bình điểm các món.

## 7. Điểm còn mở (cần hỏi sinh viên khi đặc tả tới)

1. ~~Giá trị X, Y phút và thời hạn giữ chỗ Flash Sale~~ **Đã chốt 2026-10-28:** X = 10, Y = 7, H = 5 phút.
2. **COD bị bùng hàng:** có thêm trạng thái "giao thất bại" và tự khóa quyền đặt COD sau N lần không – chưa chốt.
3. ~~**Thanh toán lại đơn VNPay chưa trả** từ trang chi tiết đơn (thêm «extend» từ UC15 vào UC19.1)~~ **Đã chốt ở spec 011 (ĐM-02):** không làm thanh toán lại. VNPay báo thất bại thì hủy đơn ngay (`PAYMENT_FAILED`), không có đường thử lại và không có nút "thanh toán lại"; khách muốn mua lại thì đặt đơn mới.
4. Mốc **24 giờ** tự xóa giỏ là giá trị mặc định, có thể đổi.
5. **Tự động gỡ món khỏi phiên Flash Sale** khi món bị gỡ trên toàn nền tảng (UC32.3) cần sự kiện `DishRemoved` từ restaurant-service sang flashsale-service; chưa có trong danh sách sự kiện (Could). Hiện Admin gỡ thủ công bằng UC35.3.

## 8. Lưu ý khi đặc tả

- Viết đặc tả cho **42 use case gốc**. Use case con mô tả ngay trong use case gốc: «include» là bước của luồng chính; «extend» là luồng mở rộng, ghi rõ điều kiện kích hoạt.
- Use case con dùng chung (C01 Xác thực email) viết một đặc tả ngắn riêng. UC15 là use case gốc trong bảng nên có đặc tả riêng dù trên biểu đồ nằm ở cột use case con.
- **Không** dùng «include» Đăng nhập cho mọi use case; ghi "Người dùng đã đăng nhập với vai trò …" ở tiền điều kiện.
- Ghi rõ service chịu trách nhiệm và sự kiện Kafka phát ra ở các bước liên service (xem mục 6 file kế hoạch: `order-events`, `payment-events`, `flashsale-events`, `user-events`, `restaurant-events`).
- Thứ tự đề xuất (nhóm Must, theo luồng nghiệp vụ):
  1. Tài khoản: UC06, UC08, UC10, C01, UC07, UC31.
  2. Nhà hàng, thực đơn: UC01–UC03, UC22–UC24, UC32.
  3. Đặt hàng, thanh toán: UC12–UC15, UC17–UC19, UC25, UC26, UC41, UC40.
  4. Flash Sale: UC05, UC34, UC27, UC35 (kèm UC35.3), UC39, UC16.
  5. Còn lại: UC11, UC30, rồi tới Should/Could.

## 9. Mẫu đặc tả đề xuất

| Mục | Nội dung |
| --- | --- |
| Mã, tên use case | UCxx – tên trên biểu đồ |
| Tác nhân chính / phụ | |
| Mô tả | 1–2 câu về mục tiêu |
| Mức ưu tiên, service | Must/Should/Could; service chính |
| Tiền điều kiện | Vai trò đăng nhập, trạng thái dữ liệu cần có |
| Hậu điều kiện | Khi thành công / khi thất bại |
| Luồng sự kiện chính | Các bước đánh số, tác nhân ↔ hệ thống |
| Luồng thay thế | Đánh số theo bước rẽ nhánh (ví dụ 3a), gồm các «extend» |
| Luồng ngoại lệ | Lỗi hệ thống, dữ liệu không hợp lệ, service phụ thuộc không phản hồi |
| Quan hệ | «include»/«extend» với mã use case con |
| Quy tắc nghiệp vụ | Trích từ mục 6 |
| Ghi chú kỹ thuật | Sự kiện Kafka, lời gọi Feign, cache, idempotency (nếu có) |

## 10. Quy ước hình vẽ (khi chỉnh sửa)

- Biểu đồ tổng quát: 6 phân hệ trong khung hệ thống; tác nhân chính nối một đường vào khung phân hệ của mình (cách viết tắt nghĩa là dùng mọi use case trong phân hệ); Admin nối thẳng UC08, UC10; tác nhân phụ nối thẳng use case.
- Biểu đồ phân rã: tác nhân chính bên trái nối use case gốc bằng đường gom; use case con ở cột phải; tác nhân phụ bên phải. Tác nhân được phép vẽ hai lần để tránh đường cắt ngang hình (Người dùng đã đăng ký ở biểu đồ tổng quát, VNPay ở trang 6).
- Tên use case phải giống nhau giữa biểu đồ tổng quát, biểu đồ phân rã và đặc tả.
- **Đã vẽ (2026-10-28):** UC35.3 «extend» UC35 ở trang 5 (Hình 6), tên "Gỡ món khỏi phiên Flash Sale"; UC27.2 đổi thành "Khai báo giá sale, số suất, hạn mức mỗi khách" ở trang 3 (Hình 4). Còn lại: xuất lại `use-case-hinh-ve.pdf`.
