# Cắt giảm phạm vi để kịp hạn – Đồ án 2 (DishDy)

> **Tạo 2026-12-06, 23:00.** Lý do: thời gian còn lại không đủ cho toàn bộ phạm vi gốc. Sinh viên yêu cầu cắt tạm những phần không quá quan trọng để giữ khoảng **80% kết quả đầu ra** của đồ án.
> **Sửa lần 1 (2026-12-06, 23:20):** sinh viên chọn **làm tiếp 007 (ảnh quán và mô tả quán) như bình thường**, không hoãn. 007 chuyển từ Tầng 2 lên Tầng 1, lịch dời theo (mục 7), bước git đổi (mục 9.1).
> **Sửa lần 2 (2026-12-07):** chia spec nhỏ, ưu tiên chất lượng (mục 6A, 16 spec).
> **Sửa lần 3 (2026-12-07, 01:30):** sinh viên cho biết sức chứa token là **khoảng 3 spec mỗi tuần** và muốn ít spec hơn, đánh đúng trọng tâm. Mục 6A và mục 7 viết lại thành 10 spec sau 007 (008–017) + 1 suất load test và demo; **bản đó đã bị thay ở lần 4.** Tuần 5 (4–10/1) dành cho sửa lỗi và báo cáo. Mốc nộp thật vẫn cần xác nhận với GVHD.
> **Sửa lần 4 (2026-12-07, 13:50):** sinh viên hỏi gộp backend mỗi service còn một spec. Kết quả: **order-service gộp thành 1 spec backend (008)**, **payment-service 2 spec backend (010 nền Kafka; 011 VNPay + hoàn tiền + hủy quá hạn)**, **giao diện thanh toán tách thành spec riêng (012)**, trang mua Flash Sale làm bằng prompt (016). **Còn 8 spec Spec Kit sau 007 (008–015) + 1 prompt (016) + load test và demo, đủ 12 suất trong 4 tuần, có 1 suất dự phòng.** Mục 6A, 7, 8, 9.2 và 10 đã đồng bộ.
> **Trạng thái: Claude đề xuất, chờ sinh viên xác nhận** (các điểm ở mục 9). Khi sinh viên đồng ý, file này **thay cho** bảng MoSCoW và thời gian biểu ở `ke-hoach-do-an-2.md` (mục 1 và mục 7). Khi lệch nhau thì theo file này.
> **Hạn dùng để tính:** hạn nộp dự kiến 4/1–10/1/2027, mốc nội bộ trước đây là 5/1/2027. Từ 7/12/2026 đến 5/1/2027 còn 29 ngày, đến 10/1 còn 34 ngày, trong đó phải viết cả quyển báo cáo. Lịch ở mục 7 tính theo sức chứa 3 spec mỗi tuần.
> Nguồn đã đọc: `ke-hoach-do-an-2.md`, `claude/ban-giao-phien-moi.md`, `claude/tinh-nang-007-anh-quan-dau-vao.md`, `claude/dan-y-bao-cao.md`, và repo thật (git log, `specs/`, `frontend/src`) lúc 23:00 ngày 6/12.

## 1. Tiến độ thực tế (6/12/2026)

| Hạng mục | Trạng thái |
| --- | --- |
| Phân tích, use case, đặc tả chi tiết, CSDL (42 bảng, 6 database) | Xong |
| 001 nền tảng (Gateway, Eureka, Docker Compose) | Xong, ở `main` |
| 002 tài khoản (đăng ký, đăng nhập, làm mới, đăng xuất) | Xong, ở `main` |
| 003 giao diện xác thực (frontend đầu tiên) | Xong, ở `main` |
| 004 hồ sơ và duyệt nhà hàng | Xong, ở `main` |
| 005 thực đơn và duyệt món | Xong, ở `main` |
| Dữ liệu mẫu (12 quán, 116 món) | Xong, ở `main` |
| 006 khách xem quán (tìm, lọc, đệm Redis) | **Xong code, CHƯA gộp vào `main`** (nhánh `006-khach-xem-quan`, commit `1ab583b`) |
| 007 ảnh quán và mô tả quán | **Đang làm**: có `spec.md` (chờ clarify 4 điểm C1–C4), **chưa có nhánh**, thư mục đang nằm chưa theo dõi trong `main`. Sinh viên làm tiếp như bình thường |
| order-service, payment-service, notification-service, flashsale-service | **Chưa bắt đầu** |
| Giao diện khách xem quán, chủ quán, Admin | **Chưa có màn hình nào** (frontend mới có phần đăng nhập/đăng ký) |
| Load test Flash Sale | Chưa bắt đầu |
| Quyển báo cáo | Đang viết (LaTeX), có dàn ý bản 3 và 23 hình nháp |

**Nhận xét:** phần đã làm (identity + restaurant) chiếm khoảng 35–40% khối lượng code. Phần còn lại chứa **trọng tâm của đề tài** (luồng đặt hàng, Saga, Flash Sale, load test), nên mọi phần cắt phải lấy từ những thứ **không phục vụ trực tiếp** trọng tâm đó. Tốc độ trung bình đến nay khoảng 3–6 ngày cho một tính năng backend, phần lớn thời gian nằm ở quy trình (nhiều vòng converge, đột biến thủ công sau mỗi Phase, đồng bộ tài liệu). Vì vậy cắt gồm hai phần: **cắt phạm vi** và **làm quy trình gọn hơn**.

## 2. "80% kết quả" nghĩa là gì

Giữ nguyên **4 mục tiêu của đồ án** (kế hoạch mục 1), chỉ cắt phần bao quanh:

| Mục tiêu | Giữ được không |
| --- | --- |
| 1. Luồng nghiệp vụ khép kín: đặt món → thanh toán → quán xác nhận → quán tự giao → hoàn tất | **Giữ** (rút gọn địa chỉ giao hàng, xem mục 5) |
| 2. Flash Sale: không oversell, hạn mức mỗi khách, không sập khi tải đột biến | **Giữ đủ** |
| 3. Áp dụng và giải thích các pattern: Gateway, Discovery, Saga, Circuit Breaker, Event-Driven, Outbox, Cache-Aside | **Giữ** (bỏ Config Server và Zipkin) |
| 4. Chứng minh bằng số liệu: load test khoảng 1.000 người tranh 100 suất | **Giữ** |

Tính theo use case (chi tiết ở mục 10):

- Must: giữ **28/31**, cộng 1 use case làm rút gọn (UC12) → khoảng **90%**.
- Should: hoãn cả 7. Could: hoãn cả 4.
- Tổng: khoảng 28–29/42 use case (≈ 68% theo số đếm), nhưng giữ gần trọn phần có giá trị chấm điểm (Must và trọng tâm kỹ thuật).

## 3. Nguyên tắc cắt

1. **Không cắt trọng tâm:** luồng đơn hàng, Saga hoàn tiền, Flash Sale (Lua, rate limit, tạo đơn bất đồng bộ, hoàn kho), load test.
2. **Cắt trước những gì demo bằng dữ liệu mẫu hoặc script thay được** (ví dụ màn hình Admin duyệt món: backend đã xong và có test, demo bằng dữ liệu mẫu).
3. **Cắt mọi hạng mục Should và Could** chưa làm.
4. **Phần hoãn không mất đi:** đưa vào Chương 6 (hạn chế, hướng phát triển); phần nào đã có thiết kế (CSDL, use case) thì vẫn trình bày ở Chương 3 như "đã thiết kế, chưa cài đặt".
5. Có **ngày kiểm tra cố định**; trễ thì áp dụng ngay "cắt khẩn cấp" đã ghi sẵn (mục 7.2), không bàn lại.

## 4. Phân tầng phạm vi

### 4.1 Tầng 1: GIỮ (chia thành 8 spec Spec Kit và 1 prompt ở mục 6A; mốc xong theo mục 7)

| Nhóm | Nội dung | Use case |
| --- | --- | --- |
| Đã xong | Tài khoản, Gateway, Eureka, nhà hàng, thực đơn, kiểm duyệt (backend), khách xem quán | UC01–03, UC06–08, UC22–24, UC31, UC32 |
| 007 ảnh quán (đang làm) | Logo, ảnh bìa, mô tả quán; thêm trường vào phản hồi công khai của 006; xóa đệm chi tiết quán; ảnh giữ chỗ cho 12 quán mẫu. Spec Kit gọn như spec đã ghi | phần còn lại của UC22 |
| order-service | Giỏ hàng Redis (một quán, ghi chú món, TTL 24 giờ); đặt hàng COD và VNPay; kiểm món/giá qua Feign + Circuit Breaker; máy trạng thái đơn; quán xác nhận/từ chối; quán cập nhật chuẩn bị → đang giao → đã giao; khách hủy khi quán chưa xác nhận; lịch sử, chi tiết đơn; Outbox + job phát lên Kafka | UC13, UC14, UC17, UC19, UC25, UC26 |
| payment-service | Thanh toán COD và VNPay sandbox (có Mock Payment dự phòng); xử lý IPN chống trùng; Saga choreography: thanh toán xong → đơn chờ quán; quán từ chối, khách hủy, quá hạn → hoàn tiền | UC15, UC41 |
| Bộ lập lịch | Hủy đơn quá hạn thanh toán (X = 10 phút) và quá hạn xác nhận (Y = 7 phút), kèm hoàn tiền; hết hạn giữ chỗ Flash Sale (H = 5 phút) thì hoàn kho | UC40 |
| notification-service (bỏ khỏi chuỗi lõi) | Nhận sự kiện đơn từ Kafka, đẩy qua WebSocket (STOMP). **Không có spec trong chuỗi 8 spec**: giao diện hỏi lại trạng thái đơn mỗi 5 giây (polling), UC18 vẫn đáp ứng; UC11 (danh sách thông báo) hoãn. Làm sau cùng nếu còn token | UC18 (polling); UC11 hoãn |
| flashsale-service | Admin tạo phiên (không chồng khung giờ); quán đăng ký món đã duyệt (giá sale, số suất, hạn mức); Admin duyệt; tự mở/đóng phiên và nạp tồn kho vào Redis; Lua trừ kho nguyên tử + kiểm hạn mức; rate limit ở Gateway; đẩy Kafka → tạo đơn bất đồng bộ; trả VNPay trong thời hạn H; quá hạn hoàn kho; khách xem phiên | UC05, UC16, UC27, UC34, UC35 (trừ 35.3), UC39 |
| Giao diện khách | Trang chủ (danh sách quán, loại hình), tìm kiếm, chi tiết quán và thực đơn, giỏ hàng, đặt hàng, thanh toán, theo dõi đơn (giao diện hỏi lại mỗi 5 giây), lịch sử đơn, trang Flash Sale có đếm ngược | — |
| Giao diện quán | Màn hình đơn hàng: nhận đơn mới, xác nhận/từ chối, cập nhật trạng thái giao | — |
| Giao diện Flash Sale cho Admin và quán | **Không làm trong chuỗi lõi:** Admin tạo phiên, duyệt món và quán đăng ký món thao tác bằng script hoặc API (spec 013). Làm bản tối giản chỉ khi còn thời gian (như Tầng 2) | — |
| Load test | k6: khoảng 1.000 người dùng ảo tranh 100 suất; kiểm tồn kho cuối khớp (đúng 100, không vượt hạn mức, Redis khớp CSDL) | — |
| Triển khai demo | `docker compose up` chạy đủ hệ thống; dữ liệu mẫu; kịch bản demo; video dự phòng | — |

### 4.2 Tầng 2: LÀM NẾU CÒN THỜI GIAN (theo đúng thứ tự này)

Chỉ đụng tới khi Tầng 1 xong và còn ngày. Mỗi mục làm bằng **một prompt trực tiếp cho Claude Code** (không qua Spec Kit).

1. **UC35.3 Admin gỡ món khỏi phiên Flash Sale** (thêm trạng thái `REMOVED` vào Lua; thiết kế đã có). Có giá trị cho phần bảo vệ Flash Sale.
2. **Job đối soát Redis ↔ CSDL** cho tồn kho Flash Sale.
3. **Giao diện Admin duyệt nhà hàng và duyệt món** (hai bảng danh sách + nút duyệt/từ chối; backend đã xong).
4. **Giao diện chủ quán quản lý thực đơn**, **đặt ảnh và mô tả quán** (backend làm ở 007) và **bước 2 đăng ký đối tác** (nộp hồ sơ quán).
5. **UC30 Admin khóa/mở khóa tài khoản** (dùng khóa Redis `auth:user-revoked` đã thiết kế).
6. **UC10 đổi mật khẩu** (bỏ phần hồ sơ cá nhân).

### 4.3 Tầng 3: HOÃN, đưa vào "hạn chế và hướng phát triển" (Chương 6)

| Hạng mục | Mức gốc | Ghi chú cho báo cáo |
| --- | --- | --- |
| UC04, UC20 đọc và viết đánh giá | Should | Bảng đã có trong `restaurant_db`; lọc theo điểm (UC02) cũng hoãn theo |
| UC09 quên mật khẩu, C01 xác thực email, UC42 gửi email | Should | Không cần SMTP; tài khoản vẫn `ACTIVE` ngay như đã chốt |
| UC28 báo cáo kinh doanh, UC37 giám sát đơn, UC38 dashboard | Should | Chỉ mục covering cho doanh thu vẫn trình bày ở thiết kế CSDL |
| Config Server | Should | Dùng biến môi trường và `.env`; Chương 2 chỉ nhắc một đoạn |
| Distributed Tracing (Zipkin) | Should | Giữ correlation ID trong log nếu đã có; Chương 2 chỉ nhắc một đoạn |
| Swagger tập trung qua Gateway | Should | Hợp đồng API đã có ở `specs/*/contracts/` (đưa vào Phụ lục C) |
| UC21 mã giảm giá, UC29 phản hồi đánh giá, UC33 quản lý loại hình, UC36 ẩn đánh giá | Could | — |
| Đăng nhập Google, Prometheus + Grafana, CI/CD, deploy VPS | Could | Bỏ mục 2.8.3 của báo cáo |
| Tự gỡ món khỏi phiên Flash Sale khi món bị gỡ toàn nền tảng (`DishRemoved`) | Could | flashsale-service và order-service tự kiểm lại món còn `APPROVED` khi đăng ký và khi bán (đã ghi ở 005) |
| UC24.5 giấy tờ của món, giờ mở cửa | Đã hoãn trước | — |
| Danh sách thông báo lưu trữ (`notification_db`) | Một phần UC11 | Chỉ đẩy real-time, không lưu lịch sử thông báo |
| Sổ địa chỉ giao hàng (UC12 đầy đủ) | Must | Thay bằng nhập địa chỉ khi đặt (mục 5) |
| Các việc "spec riêng" còn tồn của 004–006 (`%ZZ` ra 500, độ dài `search_text` sau `unaccent`, kiểm chỉ mục ở dữ liệu lớn, phát outbox của restaurant-service) | Nợ kỹ thuật | Ghi ở mục hạn chế; không ảnh hưởng demo |

## 5. Rút gọn bên trong phần giữ lại

| Chỗ | Bản gốc | Bản rút gọn | Hệ quả |
| --- | --- | --- | --- |
| Địa chỉ giao hàng (UC12) | Sổ địa chỉ trong identity-service, order-service gọi Feign lấy địa chỉ (đơn Flash Sale giao tới địa chỉ mặc định) | Khách **nhập địa chỉ và số điện thoại nhận hàng ngay ở bước đặt hàng**, lưu thẳng vào đơn; với Flash Sale, **địa chỉ gửi kèm yêu cầu mua và đi theo sự kiện `FlashSaleReserved`** (spec 014, 015) | Bớt một service phải sửa và một lời gọi Feign; vẫn còn Feign order → restaurant để trình bày Circuit Breaker |
| Thanh toán VNPay | Sandbox thật, IPN | Làm **Adapter** có hai cài đặt: VNPay sandbox và Mock Payment, chọn bằng cấu hình. Load test và test tự động dùng Mock | IPN của VNPay cần địa chỉ công khai (ví dụ ngrok); nếu không có thì demo bằng trang trả về (return URL) và kiểm chữ ký, IPN giả lập bằng script |
| Thông báo | Email + WebSocket + lưu danh sách | **Polling 5 giây** ở giao diện; không có spec WebSocket trong chuỗi lõi, chỉ làm khi còn token | UC18 vẫn đáp ứng; Chương 2 trình bày WebSocket như phương án đã thiết kế |
| Outbox | Có ở mọi service | Có ở order, payment, flashsale (cần cho Saga); một job đọc định kỳ đơn giản | restaurant-service vẫn chỉ ghi outbox (không ai nhận) |
| Giao diện | Theo ShopeeFood, 5 ảnh tham chiếu, duyệt ảnh 390px/1280px ở mỗi tính năng | Theo `frontend-quy-luat-giao-dien.md` là đủ; **bỏ yêu cầu 5 ảnh tham chiếu**; duyệt ảnh chụp một lần khi xong mỗi tính năng giao diện | Giao diện gọn, không bóng bẩy bằng; chỉnh đẹp ở những ngày cuối nếu còn thời gian |
| Ảnh quán ở thẻ quán | Ảnh thật | Ảnh giữ chỗ từ 007 cho 12 quán mẫu; thay ảnh thật trước khi chụp màn hình cho báo cáo nếu còn thời gian | Quán chưa có ảnh vẫn hiển thị (cờ có logo là `false`) |
| Flash Sale bị từ chối đăng ký | Từ chối kèm lý do, đăng ký lại (ĐM-09 phần Flash Sale) | Admin chỉ duyệt hoặc từ chối (có lý do); **không có luồng đăng ký lại**, muốn thì đăng ký món khác hoặc phiên khác | Chốt luôn điểm mở ĐM-09 phần Flash Sale |

## 6. Quy trình gọn (phần tiết kiệm nhiều thời gian nhất)

Áp dụng cho mọi tính năng từ 008 trở đi. 007 đã định sẵn là Spec Kit gọn trong spec của nó; riêng đột biến thủ công ở 007, đề xuất chỉ làm cho các điểm xóa đệm mới (lỗi đệm khó nhìn thấy bằng mắt), không làm cho phần kiểm dữ liệu đầu vào.

1. **Spec Kit gọn cho mọi tính năng:** lệnh `/speckit-specify` ghi sẵn mọi quyết định; clarify tối đa một vòng ngắn (hoặc bỏ); plan và tasks ngắn; **converge một vòng**.
2. **Đột biến thủ công chỉ làm ở phần lõi:** Lua trừ kho và hạn mức Flash Sale, hoàn kho, Saga hoàn tiền, máy trạng thái đơn, chống trùng IPN. **Không làm** cho CRUD, giao diện, cấu hình.
3. **Điểm dừng ít hơn:** implement chạy liền nhiều Phase; chỉ dừng ở hai chỗ: sau Phase nền tảng và cuối cùng.
4. **Smoke:** mỗi service một script vừa đủ cho luồng chính; chạy chế độ Docker **một lần** ở cuối (khi dựng demo), không chạy hai chế độ cho mỗi tính năng.
5. **`giai-thich-kiem-thu.md`:** chỉ làm cho order, payment, flashsale (dài 1 trang, chủ yếu bảng truy vết); không làm cho tính năng giao diện. Cuối dự án gộp thành Chương 5.
6. **Đồng bộ tài liệu Project:** ngừng cập nhật `ke-hoach-do-an-2.md` và `claude/tien-do-thiet-ke-csdl.md` sau mỗi tính năng; chỉ cập nhật `claude/ban-giao-phien-moi.md` (vài dòng) và **một lần đồng bộ lớn** khi code freeze.
7. **Gộp tính năng chỉ khi cùng service và cùng luồng dữ liệu** (xem mục 6A): order (giỏ hàng, đặt hàng, xử lý đơn); VNPay + hoàn tiền + hủy quá hạn; tạo đơn Flash Sale + hoàn kho. Spec gộp phải chia user story P1/P2/P3 để implement theo Phase. Kafka nền và Lua Redis mỗi cái một spec riêng.
8. Vẫn giữ: test viết trước cho quy tắc nghiệp vụ, nhánh riêng mỗi tính năng, sinh viên tự commit, không dòng đồng tác giả.
9. **Giao diện nhẹ làm bằng prompt trực tiếp được** (sinh viên hỏi và Claude đồng ý 2026-12-07), khi đủ cả 4 điều kiện: (a) chỉ dùng API đã có hợp đồng ở `specs/*/contracts/` và đã chạy được; (b) dùng lại quy luật và thành phần sẵn có (`frontend-quy-luat-giao-dien.md`, theme, đăng nhập, lớp gọi API), không thêm thư viện; (c) tối đa khoảng 3–4 màn hình, không có logic trạng thái phức tạp; (d) không sửa backend. Prompt phải ghi sẵn: danh sách màn hình, đường API dùng, quy luật cần theo, **điểm dừng cho sinh viên duyệt ảnh chụp ở 390px và 1280px**; `npm run build` và các test hiện có phải xanh; Claude Code ghi `specs/<tên>/ket-qua.md` ngắn (tư liệu cho Chương 4 của báo cáo). Không đủ điều kiện thì dùng Spec Kit gọn.
   - Áp dụng: **màn hình đơn của quán trong spec 009** và **spec 016 (trang mua Flash Sale)** làm bằng prompt. **Giao diện khách trong spec 009** (khoảng 6–7 màn hình, bạn chưa có kinh nghiệm frontend) và **giao diện thanh toán 012** (nhiều trạng thái) giữ Spec Kit gọn: bỏ clarify hoặc chỉ một vòng ngắn.

## 6A. Phân chia spec sau 007 (vừa sức token, đánh đúng trọng tâm)

> **Viết lại 2026-12-07 (lần 4).** Sinh viên hỏi có thể gộp backend mỗi service còn một spec hay không. Claude đánh giá: **order-service gộp được thành 1 spec backend** (008); **payment-service giữ 2 spec backend** (nền Kafka riêng, VNPay gộp với hoàn tiền) vì đây là service rủi ro nhất; **giao diện thanh toán tách thành spec riêng**. Bản này **thay** bản 10 spec của lần 3. Dựa trên kịch bản chi tiết UC05, UC13–UC19, UC25–UC27, UC34, UC35, UC39–UC41 (`claude/dac-ta-use-case-chi-tiet-p4.md`, `-p5.md`).

**Phép tính sức chứa**

| Mốc | Số tuần | Số suất (3 mỗi tuần) |
| --- | --- | --- |
| 7/12 đến 3/1 (code freeze) | 4 | **12 suất** |
| 7/12 đến 10/1 (hạn muộn nhất) | khoảng 5 | 15 suất, nhưng tuần cuối dành cho báo cáo và sửa lỗi |

12 suất gồm: 007 (đang làm) + **8 spec Spec Kit (008–015)** + **1 suất nhẹ làm bằng prompt** (016, trang mua Flash Sale) + **1 suất load test và dựng demo** (prompt, không qua Spec Kit) + **1 suất dự phòng**. Số 3 mỗi tuần là ước lượng của sinh viên; spec nặng (008, 009, 011, 014) tốn nhiều token hơn spec nhẹ, nên mục 7.1 có mốc đo lại sau tuần 1.

**Nguyên tắc chia**

1. Mỗi spec một mục tiêu kiểm chứng được bằng một câu.
2. **Gộp khi cùng một service và cùng một luồng dữ liệu** (order: giỏ hàng, đặt hàng, xử lý đơn; payment: VNPay, hoàn tiền, timeout; Flash Sale: tạo đơn, hoàn kho). **Spec gộp phải chia user story theo ưu tiên P1/P2/P3**, implement theo Phase và commit từng Phase, để nếu hết token giữa chừng vẫn còn phần P1 chạy được.
3. **Không gộp hai rủi ro nền mới vào một spec:** Kafka nền (010, cũng là hạ tầng dùng chung của order và flashsale) và Lua Redis (014) mỗi cái một spec riêng. Lý do không nhồi cả payment vào một spec: đây là chỗ xử lý tiền và đồng thời (chữ ký IPN, chống trùng, hoàn tiền, Saga); một lỗi ở lớp nền sẽ lan sang VNPay và hoàn tiền, và spec trên khoảng 100 task làm `analyze` bắt thiếu sót kém đi.
4. **Quy tắc tách lại khi spec gộp quá lớn:** nếu `tasks.md` của 008 hoặc 011 vượt khoảng 80 task (ngưỡng đề xuất, không phải số cứng), tách tại ranh giữa P1 và P2 và dùng suất dự phòng. Quyết định ở bước `tasks`, trước khi implement.
5. Trọng tâm đề tài (Saga, Flash Sale) giữ nguyên mức kiểm thử; **tiết kiệm bằng cách bỏ use case và bỏ giao diện phụ**, không bằng cách kiểm thử ít đi.
6. Giao diện làm ngay sau backend tương ứng, chỉ những màn hình mà demo cần. Giao diện thanh toán (012) làm **trước** Flash Sale để có luồng VNPay hoàn chỉnh cho demo sớm.

### Danh sách spec

| Spec | Tên | Use case | Nặng/nhẹ |
| --- | --- | --- | --- |
| 007 | anh-mo-ta-quan (đang làm) | UC22 phần ảnh, mô tả | vừa |
| **008** | order-service (backend) | UC13, UC14 (COD), UC19, UC25, UC26, UC17 (phần chưa thanh toán) | **nặng** (gộp ba nhóm) |
| 009 | giao-dien-dat-hang-cod | giao diện khách; màn hình đơn của quán làm bằng prompt | **nặng** (giao diện) |
| 010 | kafka-thanh-toan-nen | UC15 (phần COD), hạ tầng Kafka, payment-service nền | vừa |
| **011** | vnpay-hoan-tien-qua-han | UC15 (VNPay), UC41, UC40, UC40.2, hoàn tiền của UC17 và UC25 | **nặng** (Saga) |
| 012 | giao-dien-thanh-toan | giao diện chọn COD/VNPay, trả tiền, kết quả, đếm ngược, hoàn tiền | vừa |
| 013 | fs-phien | UC34, UC27, UC35.1, UC35.2, UC39, UC39.1, UC05 | vừa |
| **014** | fs-giu-suat | UC16 (phần flashsale-service) | **nặng** (trọng tâm) |
| 015 | fs-don-hoan-kho | UC16 (phần order-service), UC40.1, UC39.2 | vừa |
| 016 (prompt) | trang-mua-flash-sale | giao diện khách xem phiên và mua Flash Sale | nhẹ |
| (không Spec Kit) | load test + dựng demo | k6, `docker compose up`, dữ liệu mẫu, video | nhẹ |

**Đã bỏ khỏi chuỗi so với bản đầy đủ:** WebSocket và `notification-service` (giao diện hỏi lại trạng thái đơn mỗi 5 giây, UC18 vẫn đáp ứng; UC11 hoãn); sổ địa chỉ (UC12); giao diện Admin và quán cho Flash Sale (dùng script hoặc API); gỡ món khỏi phiên (UC35.3).

**Đã gộp so với bản 10 spec (lần 3):** giỏ hàng + đặt hàng + xem đơn + xử lý đơn thành một spec order (008, trước là 008 và 009); VNPay + hoàn tiền + timeout thành một spec (011, trước là 012 và 013); giao diện thanh toán tách khỏi trang mua Flash Sale (012 và 016, trước là 017).

### Nội dung từng spec

**008-order-service: nền order-service, giỏ hàng, đặt hàng COD, vòng đời đơn (UC13, UC14 COD, UC19, UC25, UC26, UC17 phần chưa thanh toán)**

Chia theo user story để implement theo Phase:
- **P1: nền, giỏ hàng, đặt hàng COD, xem đơn.**
  - Module `order-service` (Maven, Dockerfile, Eureka, route và luật vai trò ở Gateway); Flyway `V1` của `order_db` lấy từ SQL đã thiết kế, không tự thiết kế lại.
  - Giỏ hàng Redis: một quán mỗi giỏ, hỏi xóa giỏ cũ khi đổi quán, ghi chú tự do, số lượng 1–99, cùng món cùng ghi chú gộp dòng, TTL 24 giờ.
  - Đặt hàng COD: kiểm lại qua Feign (quán `APPROVED` và `OPEN`, món còn bán, giá hiện tại, phí giao) kèm Circuit Breaker và Bulkhead; tính tiền; địa chỉ và số điện thoại nhận hàng nhập ngay khi đặt, lưu thành bản chụp trong đơn; tạo `orders`, `order_items`, `order_status_history` trong một giao dịch; trạng thái `PENDING_CONFIRMATION` với `confirm_deadline`; chống đặt trùng; xóa giỏ; ghi outbox `OrderCreated` (chưa phát).
  - Khách xem danh sách đơn (phân trang, lọc trạng thái) và chi tiết đơn kèm dòng thời gian.
- **P2: quán xử lý đơn (UC25, UC26).** Máy trạng thái `PENDING_CONFIRMATION → CONFIRMED → PREPARING → DELIVERING → COMPLETED` và nhánh `CANCELLED`; mọi lần đổi dùng cập nhật có điều kiện kèm `version`; quán xem đơn chờ (kèm thời gian còn lại) và đơn đang xử lý, chỉ đơn của quán mình (`merchant_id`); xác nhận hoặc từ chối kèm lý do; ba bước chuẩn bị, giao, đã giao; ghi outbox `OrderConfirmed`, `OrderDelivering`, `OrderCompleted`, `OrderCancelled`.
- **P3: khách hủy (UC17 phần chưa thanh toán).** Khách hủy khi quán chưa xác nhận.
- Không gồm: VNPay, hoàn tiền thật và tự hủy quá hạn (spec 011), phát Kafka (spec 010).
- Cần kiểm trong plan: đường công khai của 006 có đủ trạng thái mở cửa và phí giao không; nếu không thì thêm đường nội bộ nhỏ ở restaurant-service (chưa kiểm).
- Hỏi ở clarify: lưu giá trong giỏ hay tra lúc xem; giới hạn số dòng trong giỏ; ĐM-01 (COD bùng hàng): đề xuất không làm, ghi vào hạn chế.
- Đột biến trọng điểm: gộp dòng, luật một quán, TTL, tính tiền, chống đặt trùng, giá đổi thì không tạo đơn, khách chỉ xem được đơn của mình; mọi cặp chuyển trạng thái hợp lệ và không hợp lệ, hai thao tác đồng thời, quán khác xử lý đơn (403), hủy sau khi quán xác nhận.
- **Spec nặng nhất của backend order.** Nếu hết token giữa chừng thì cắt "lọc trạng thái" của danh sách đơn trước, không cắt kiểm thử; nếu `tasks.md` quá lớn thì tách tại ranh P1/P2 (nguyên tắc 4).

**009-giao-dien-dat-hang-cod: giao diện cho luồng COD**
- Gồm (khách, Spec Kit gọn): trang chủ, danh sách quán, tìm và lọc, chi tiết quán và thực đơn (dùng API của 006 và ảnh của 007), giỏ hàng, trang đặt hàng COD (nhập địa chỉ), "Đơn của tôi", chi tiết đơn, nút hủy; trạng thái đơn tự làm mới mỗi 5 giây.
- Gồm (quán, **làm bằng một prompt trực tiếp** sau khi giao diện khách xong, theo mục 6 điều 9): danh sách đơn chờ xác nhận có đếm ngược, chi tiết đơn kèm ghi chú từng món, xác nhận và từ chối kèm lý do, ba nút trạng thái.
- Dừng cho sinh viên duyệt ảnh chụp ở 390px và 1280px sau khi dựng nền.
- Không gồm: màn hình Admin, quản lý thực đơn của quán, VNPay.
- **Spec nặng nhất về token** vì lặp nhiều vòng nhìn và chỉnh.

**010-kafka-thanh-toan-nen: sự kiện Kafka đầu tiên và payment-service nền (UC15 phần COD)**
- Gồm: job đọc bảng outbox của order-service và phát lên `order-events` (ít nhất một lần); khung consumer dùng chung có `processed_events` chống xử lý trùng; Kafka UI; module `payment-service`, `payment_db`; nhận `OrderCreated` thì tạo `payments` (COD `PENDING`), nhận `OrderCompleted` thì `PAID`, nhận `OrderCancelled` thì `CANCELLED`.
- Giữ riêng một spec vì là hạ tầng dùng chung cho order và flashsale; lỗi ở đây lan sang mọi spec sau.
- Đột biến trọng điểm: nhận trùng một thông điệp không xử lý hai lần, Kafka tạm lỗi thì sự kiện không mất.

**011-vnpay-hoan-tien-qua-han: VNPay, IPN, hoàn tiền và hủy quá hạn (UC15 VNPay, UC41, UC40, UC40.2, hoàn tiền của UC17 và UC25)**

Chia theo user story:
- **P1: thanh toán VNPay và IPN (UC15 VNPay, UC41).** Adapter VNPay (sandbox) và Mock Payment, chọn bằng cấu hình; tạo URL thanh toán (HMAC-SHA512, số tiền nhân 100, hạn = X); Return URL chỉ để hiển thị, trạng thái chính thức chỉ lấy từ IPN; đường IPN công khai qua Gateway; kiểm chữ ký, đối chiếu số tiền, chống trùng, ghi `vnpay_ipn_logs`, các mã phản hồi `00`, `01`, `02`, `04`, `97`, `99`; phát `PaymentCompleted` hoặc `PaymentFailed`; order-service nhận và chuyển `PENDING_PAYMENT` sang `PENDING_CONFIRMATION` hoặc hủy `PAYMENT_FAILED`; mở rộng UC14 cho lựa chọn VNPay.
- **P2: hoàn tiền (UC40.2, hoàn tiền của UC17 và UC25).** Bảng `refunds`, hoàn tiền toàn bộ qua Adapter, thử lại khi lỗi và quá số lần thì `FAILED`; hoàn tiền khi khách hủy, quán từ chối; IPN thành công đến sau khi đơn đã hủy thì hoàn ngay; bên đến sau kích hoạt hoàn tiền, không hoàn hai lần (`uq_refunds_active`).
- **P3: hủy đơn quá hạn (UC40).** Bộ lập lịch của order-service hủy `PAYMENT_TIMEOUT` (X) và `CONFIRMATION_TIMEOUT` (Y) bằng cập nhật có điều kiện, kèm hoàn tiền.
- Cần chuẩn bị: tài khoản VNPay sandbox (mã TMN và khóa bí mật) và địa chỉ công khai cho IPN (ví dụ ngrok); hoặc dùng Mock và giả lập IPN bằng script.
- Hỏi ở clarify: ĐM-02 (thanh toán lại sau khi thất bại): đề xuất không làm; ĐM-05 (lý do hoàn tiền khi IPN đến muộn); ĐM-12 (đồng bộ `payment_status` của đơn COD).
- Đột biến trọng điểm: chữ ký sai, số tiền lệch, IPN trùng, từng mã phản hồi; đua giữa hủy và thanh toán, hoàn tiền hai lần, quá hạn đúng ngưỡng.
- **Spec nặng, chứa Saga của đề tài.** Nếu `tasks.md` quá lớn thì tách tại ranh P1/P2 (nguyên tắc 4); thiếu token thì cắt theo 7.2 mục 3 và 5, không cắt kiểm thử của P2 và P3.

**012-giao-dien-thanh-toan: giao diện trả tiền (làm trước Flash Sale)**
- Gồm: chọn COD hoặc VNPay ở trang đặt hàng, chuyển sang cổng (hoặc trang Mock), trang kết quả quay về (hỏi payment-service, không tin tham số URL), đơn chờ thanh toán có đếm ngược hạn X, trạng thái thanh toán và hoàn tiền hiển thị trên chi tiết đơn, các trạng thái thất bại và hết hạn. Nút "thanh toán lại" chỉ làm nếu ĐM-02 được chốt là làm (mặc định không).
- Không gồm: trang mua Flash Sale (spec 016).
- Có nhiều trạng thái (chờ, thành công, thất bại, hết hạn, hoàn tiền) nên giữ Spec Kit gọn, không làm bằng prompt, trừ khi cắt theo 7.2.
- Sau spec này có luồng hoàn chỉnh từ chọn món đến trả tiền VNPay để demo.

**013-fs-phien: flashsale-service nền, quản lý phiên, mở và đóng phiên (UC34, UC27, UC35.1, UC35.2, UC39, UC39.1, UC05)**
- Gồm: module `flashsale-service`, `flashsale_db` từ SQL đã có, route và luật vai trò.
  - Admin tạo, sửa, hủy phiên (chỉ khi `SCHEDULED`, khung giờ không chồng, `version`); quán đăng ký món đã duyệt qua Feign (giá sale nhỏ hơn giá gốc, hạn mức 1–99 không vượt số suất, mỗi món một lần mỗi phiên); Admin duyệt hoặc từ chối kèm lý do.
  - Bộ lập lịch nạp suất bán vào Redis trước giờ (`fs:session`, `fs:item`, `fs:stock`, chỉ nạp khi key chưa tồn tại để chạy lặp không đặt lại tồn kho); đúng giờ chuyển `ACTIVE`; hết giờ chuyển `ENDED` và từ chối mua mới; sửa hoặc hủy phiên đã nạp thì làm mới hoặc xóa Redis; chặn hoặc nạp bổ sung đăng ký duyệt sau khi đã nạp; API khách xem phiên (đường công khai ở Gateway) kèm số suất còn lại từ Redis.
- Không gồm: gỡ món khỏi phiên (UC35.3, Tầng 2). Chốt ĐM-09 phần Flash Sale: không đăng ký lại sau khi bị từ chối.
- Giao diện Admin và quán cho phần này: **không làm**, dùng script gọi API.
- Đột biến trọng điểm: nạp lặp không đặt lại tồn kho, mở và đóng đúng giờ, hai instance cùng chạy, không chồng khung giờ.

**014-fs-giu-suat: giữ suất nguyên tử (UC16, phần flashsale-service)**
- Gồm: rate limit theo người dùng ở route mua của Gateway (429); Bulkhead; Lua script chạy một lần nguyên tử (món chưa gỡ, số lượng không vượt hạn mức, khách chưa mua, đủ suất thì trừ kho và thêm vào tập người mua); một giao dịch database ghi `flash_sale_reservations` (`RESERVED`, hạn H), tăng `sold_quantity`, ghi outbox `FlashSaleReserved`; ghi DB lỗi thì hoàn tác Redis; trả ngay "đã giữ suất". **Địa chỉ nhận hàng gửi kèm yêu cầu mua và đi theo sự kiện** (vì không có sổ địa chỉ).
- Đột biến trọng điểm: mọi nhánh của Lua, hoàn tác Redis khi lỗi DB; thêm test đồng thời ở tầng service (nhiều luồng tranh một suất) trước khi tới k6.
- **Đây là trọng tâm của đồ án: không rút ngắn phần kiểm thử.**

**015-fs-don-hoan-kho: tạo đơn Flash Sale và hoàn kho (UC16 phần order-service, UC40.1, UC39.2)**
- Gồm: order-service nhận `FlashSaleReserved` và tạo đơn `FLASH_SALE` (một món, giá sale, chỉ VNPay, hạn thanh toán = H, phí giao của quán), chống tạo trùng (`processed_events`, `uq_orders_reservation`); flashsale-service chuyển lượt giữ sang `ORDERED`.
  - Hoàn kho: nhận `OrderCancelled` của đơn Flash Sale thì lượt giữ sang `RELEASED`, cộng lại đúng số suất bằng lệnh nguyên tử và bỏ khách khỏi tập người mua; job dự phòng cho lượt giữ quá hạn mà chưa có đơn (`ORDER_NOT_CREATED`); `version` ngăn hai đường hoàn kho cùng chạy.
  - Đối soát Redis với database khi đóng phiên, ghi `flash_sale_reconciliations` (minh chứng cho load test); xóa Redis của phiên.
- Hỏi ở clarify: ĐM-04 (hủy đơn muộn sau khi đã đối soát), ĐM-14 (khách có được mua lại sau khi suất được hoàn).
- Đột biến trọng điểm: hoàn kho hai lần, hoàn kho đúng số lượng, đối soát lệch, không tạo hai đơn cho một lượt giữ.

**016-trang-mua-flash-sale (làm bằng một prompt trực tiếp, nhẹ)**
- Gồm: trang khách xem phiên Flash Sale có đếm ngược, chọn số lượng, nhập địa chỉ, nút mua, hiển thị kết quả giữ suất rồi chuyển sang trang thanh toán đã có từ spec 012. Theo mục 6 điều 9: chỉ dùng API đã chạy được, tối đa 3–4 màn hình, không sửa backend, có điểm dừng duyệt ảnh chụp.
- Không gồm: trang Admin tạo phiên và duyệt, trang quán đăng ký món (dùng script hoặc API).
- Nếu cần thì nâng lên Spec Kit gọn bằng suất dự phòng.

**Load test và dựng demo (không qua Spec Kit, 1 suất)**
- Script k6: khoảng 1.000 người dùng ảo tranh 100 suất, đo thông lượng và độ trễ, kiểm tồn kho cuối khớp (đúng 100, không vượt hạn mức, Redis khớp CSDL).
- Dựng demo: `docker compose up` đủ hệ thống, dữ liệu mẫu, đổi mật khẩu Admin và mật khẩu dev, kịch bản demo, video dự phòng.

## 7. Lịch theo sức chứa 3 suất mỗi tuần

> **Viết lại 2026-12-07 (lần 4).** Thay bảng lịch của lần 3 cho khớp chuỗi 8 spec Spec Kit + 1 prompt.

### 7.1 Lịch dự kiến

| Tuần | Ngày | Suất (3 mỗi tuần) | Kết quả để kiểm cuối tuần |
| --- | --- | --- | --- |
| 1 | 7–13/12 | 007 (đang làm), **008** order-service, **009** giao-dien-dat-hang-cod | Đơn COD đi hết vòng đời qua API (đặt, quán xác nhận, giao, hoàn tất, khách hủy) và có giao diện khách cho luồng COD |
| 2 | 14–20/12 | **010** kafka-thanh-toan-nen, **011** vnpay-hoan-tien-qua-han, **012** giao-dien-thanh-toan | Sự kiện đơn đi qua Kafka; đơn VNPay trả xong sang chờ quán; quán từ chối thì hoàn tiền, quá hạn thì hủy; có luồng trả tiền trên giao diện |
| 3 | 21–27/12 | **013** fs-phien, **014** fs-giu-suat, **015** fs-don-hoan-kho | Phiên Flash Sale tự mở và đóng; giữ suất không bán vượt; đơn Flash Sale và hoàn kho chạy |
| 4 | 28/12–3/1 | **016** trang-mua-flash-sale (prompt), load test + dựng demo, **1 suất dự phòng** | Luồng Flash Sale trên giao diện; số liệu load test. **Code freeze tối 3/1** |
| 5 | 4–10/1 | Không có spec mới | Sửa lỗi, hoàn thiện báo cáo và slide, nộp. Nếu hạn thật là 5/1 thì chỉ còn 2 ngày cho việc này |

**Rủi ro tuần 1 và tuần 2:** tuần 1 có hai spec nặng (008 và 009), tuần 2 có 011 (Saga) và 010 (nền Kafka). Suất dự phòng ở tuần 4 là chỗ hấp thụ **một** spec bị trượt. Trượt hai spec thì áp dụng mục 7.2.

**Báo cáo viết song song** (khoảng 1–1,5 giờ mỗi tối, không tốn token Claude Code): Chương 1–2 xong trước 20/12; Chương 3 xong trước 31/12; Chương 4 viết dần sau mỗi spec backend; Chương 5 sau load test; Chương 6 và Lời mở đầu viết cuối.

**Mốc đo lại sức chứa:** cuối tuần 1 (13/12), đếm số spec thật sự xong.
- Xong 3: giữ nguyên lịch.
- Xong 2 (thường là 007 và 008): 009 sang tuần 2 và dùng suất dự phòng; đồng thời chuyển 012 sang prompt trực tiếp (mục 7.2 mục 2) để tuần 2 vẫn vừa.
- Xong 1 hoặc ít hơn: dừng và bàn lại phạm vi (mục 7.2 từ mục 3 trở đi), đồng thời xác nhận hạn thật với giảng viên hướng dẫn.

### 7.2 Cắt thêm theo thứ tự (khi tuần nào xong ít hơn 3 suất, hoặc cần về sát 5/1)

Cắt từng mục từ trên xuống. Không bỏ kiểm thử của phần lõi (Lua, Saga, máy trạng thái, IPN).

| Thứ tự | Cắt | Còn lại thế nào |
| --- | --- | --- |
| 1 | Màn hình đơn của quán trong 009 làm bằng prompt (đã định sẵn); nếu vẫn thiếu thì bỏ "lọc trạng thái" của danh sách đơn | Vẫn demo được phía quán |
| 2 | Spec 012 làm bằng một prompt trực tiếp thay vì Spec Kit | Giao diện tối giản, ít điểm dừng duyệt |
| 3 | Spec 011 chỉ dùng Mock Payment, VNPay sandbox đưa vào hướng phát triển | Adapter vẫn giữ, giả lập IPN bằng script |
| 4 | Spec 015 bỏ đối soát UC39.2, chỉ giữ hoàn kho và job dự phòng | Minh chứng cuối load test dựa vào tồn kho Redis và số đơn |
| 5 | Spec 011 bỏ thử lại hoàn tiền khi lỗi (`FAILED` thẳng) | Ghi vào hạn chế |
| 6 | Load test giảm xuống khoảng 300–500 người dùng ảo | Vẫn kiểm tồn kho cuối |
| 7 | Spec 013: Admin và quán thao tác bằng script, bỏ chặn và nạp bổ sung đăng ký duyệt muộn | Ghi vào hạn chế |

**Không cắt:** spec 014 và 015 (trọng tâm đề tài), test đồng thời của Lua, spec 010 (nền của Saga) và phần hoàn tiền, hủy quá hạn của 011.

**Nếu suất dự phòng không phải dùng, hoặc còn token sau code freeze:** việc đầu tiên nên thêm là `notification-service` tối thiểu (một spec: consumer của `order-events` và `flashsale-events`, STOMP qua Gateway, đẩy trạng thái đơn và `FlashSaleSessionStarted`), vì nó khôi phục đủ 9 service và UC11 một phần. Không thêm trước khi 8 spec và trang mua Flash Sale xong.

## 8. Ảnh hưởng tới quyển báo cáo (`claude/dan-y-bao-cao.md`)

- **2.3.3 Config Server** và **2.9.4 truy vết phân tán:** rút còn một đoạn, ghi rõ "đã cân nhắc, chưa áp dụng".
- **2.8.3 OAuth 2.0:** bỏ.
- **notification-service không cài đặt** (chuỗi 8 spec không có spec thông báo): ghi rõ ở 1.3.2 và 3.5 là "đã thiết kế, chưa cài đặt"; bảng service chỉ đánh dấu 8 service cài đặt trên 9 service thiết kế; `notification_db` ghi chú chưa dùng; WebSocket (STOMP) và Observer trình bày ở Chương 2 như phương án đã thiết kế, đưa vào hướng phát triển ở 6.3.
- **3.3.4 use case tiêu biểu:** giữ bảng nhưng **hàng notification-service đổi sang UC40 (hủy đơn quá hạn, liên service)**; UC18 viết theo cách làm thật (giao diện hỏi lại trạng thái đơn mỗi 5 giây).
- **3.6 thiết kế CSDL:** vẫn trình bày đủ 6 database (thiết kế đã xong), nói rõ bảng nào chưa dùng (đánh giá, danh sách thông báo).
- **4.6 restaurant-service:** 004, 005, 006 đã xong, viết được ngay; thêm 007 khi xong.
- **4.7–4.10:** viết theo từng nhóm spec: order-service (008), payment-service (010, 011), flashsale-service (013–015), giao diện (009, 012, 016).
- **5.5 đánh giá mức độ hoàn thành:** dùng bảng ở mục 10 của file này.
- **6.2 hạn chế và 6.3 hướng phát triển:** lấy từ Tầng 3 (mục 4.3) và phần Tầng 2 chưa làm.

## 9. Việc cần làm ngay và điểm cần xác nhận

### 9.1 Git (làm trước khi chạy tiếp `/speckit-clarify` của 007)

Tình trạng lúc 23:00 ngày 6/12: máy đang ở nhánh `main`; 006 **chưa gộp**; `specs/007-anh-mo-ta-quan/` nằm chưa theo dõi trong `main` (spec ghi "chưa tạo nhánh"). 007 sửa phản hồi công khai và đệm của 006, nên nếu làm 007 trên `main` lúc này thì **007 thiếu toàn bộ mã của 006**.

1. Trên GitHub: tạo (nếu chưa) và gộp PR `006-khach-xem-quan` → `main`.
2. Trên máy: `git pull` về `main` (thư mục `specs/007-anh-mo-ta-quan/` chưa theo dõi được giữ nguyên).
3. Tạo nhánh `007-anh-mo-ta-quan` từ `main`; thư mục spec 007 tự đi theo sang nhánh mới. Sửa dòng "Feature Branch" ở đầu `spec.md` (Claude Code làm được trong bước clarify).
4. Commit file này (`docs/cat-giam-pham-vi.md`) cùng nhánh 007 để Claude Code đọc được khi làm các tính năng sau.

### 9.2 Điểm cần sinh viên xác nhận (Claude đã chọn mặc định; trả lời "theo đề xuất" nếu đồng ý)

| # | Điểm | Mặc định trong file này |
| --- | --- | --- |
| 1 | Toàn bộ phân tầng ở mục 4 | Như mục 4 |
| 2 | Địa chỉ giao hàng nhập khi đặt, không làm sổ địa chỉ | Nhập khi đặt |
| 3 | VNPay sandbox + Mock Payment dự phòng; bạn đã có tài khoản VNPay sandbox (mã TMN, khóa bí mật) chưa? | Làm cả hai; chưa có tài khoản thì làm Mock trước |
| 4 | Quy trình gọn ở mục 6 (nhất là đột biến chỉ ở phần lõi; ở 007 chỉ cho các điểm xóa đệm) | Như mục 6 |
| 5 | **Hạn nộp thật** là ngày nào (4/1 đến 10/1)? Có báo giảng viên về việc cắt phạm vi không | Code freeze 3/1 (mục 7.1) nên kịp cả hai mốc, nhưng nếu hạn thật là 5/1 thì chỉ còn 2 ngày đệm; cắt theo mục 7.2 nếu tuần nào xong ít hơn 3 spec |
| 6 | Chia 8 spec Spec Kit + 1 prompt ở mục 6A (order gộp một spec; payment hai spec; giao diện thanh toán riêng), bỏ WebSocket và giao diện Admin/quán cho Flash Sale | Như mục 6A |
| 7 | Địa chỉ Flash Sale gửi kèm yêu cầu mua (không có sổ địa chỉ) | Như mục 6A, spec 014 |
| 8 | Sức chứa 3 suất mỗi tuần; đo lại ngày 13/12 | Như mục 7.1 |
| 9 | Có dùng suất dự phòng (tuần 4) cho notification-service tối thiểu hay giữ làm đệm cho spec bị trượt | Giữ làm đệm; quyết định lại sau mốc 13/12 |
| 10 | Quy tắc tách spec gộp (008, 011) khi `tasks.md` quá lớn | Tách tại ranh P1/P2 bằng suất dự phòng (mục 6A, nguyên tắc 4) |

Đã chốt (2026-12-06, 23:16): **làm tiếp 007 như bình thường**, không hoãn.

## 10. Bảng đối chiếu use case (dùng cho mục 5.5 của báo cáo)

| Mức | Tổng | Đã xong | Làm (Tầng 1) | Rút gọn | Tầng 2 | Hoãn (Tầng 3) |
| --- | --- | --- | --- | --- | --- | --- |
| Must | 31 | 11: UC01, 02, 03, 06, 07, 08, 22, 23, 24, 31, 32 | 17: UC05, 11, 13, 14, 15, 16, 17, 18, 19, 25, 26, 27, 34, 35, 39, 40, 41 | 1: UC12 | 2: UC10, UC30 (và UC35.3) | 0 |
| Should | 7 | 0 | 0 | 0 | 0 | 7: UC04, 09, 20, 28, 37, 38, 42 |
| Could | 4 | 0 | 0 | 0 | 0 | 4: UC21, 29, 33, 36 |
| **Tổng** | **42** | **11** | **17** | **1** | **2** | **11** |

Ghi chú: UC07 xong ở backend (cả tài khoản lẫn hồ sơ quán); giao diện bước 2 thuộc Tầng 2. UC22 xong trừ ảnh quán, mô tả quán (đang làm ở 007) và giờ mở cửa (hoãn). UC24 xong trừ giấy tờ của món (UC24.5).

Ghi chú (2026-12-07): UC11 (danh sách thông báo) chuyển sang hoãn vì không có spec thông báo WebSocket trong chuỗi lõi; UC18 vẫn đáp ứng bằng polling 5 giây. Nếu còn token và làm WebSocket thì UC11 trở lại nhóm làm. Các use case Flash Sale của Tầng 1 nằm ở spec 013–016; UC35.3 vẫn là Tầng 2.
