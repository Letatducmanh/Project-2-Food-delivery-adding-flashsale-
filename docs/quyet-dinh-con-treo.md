# Các quyết định treo – Đồ án 2 (các điểm cũ chốt ngày 2026-10-28; QĐ9: phần ảnh quán và mô tả quán đã đóng ở 007, giờ mở cửa để sau)

> **Cập nhật:** 2026-10-28. Dành cho sinh viên đọc và chốt; Claude / Claude Code đọc để biết điểm nào **chưa được quyết, không tự chọn thay**.
> Nguồn: mục 2.2 của `tien-do-thiet-ke-csdl.md`, mục 8 của `thiet-ke-csdl.md` và các điểm phát sinh khi rà soát tuần 3.
> **Trạng thái 2026-10-28 (tối): đã chốt hết.** Sinh viên đồng tình các đề xuất nên QĐ2–QĐ8, 3A, 3B chốt theo đề xuất; giá trị thời hạn chốt X = 10, Y = 7, H = 5 phút; 3C chốt theo đề xuất. Khi đó không còn điểm nào chờ sinh viên. Giữ các mục đã chốt làm lịch sử lý do; Claude Code không cần hỏi lại các điểm đó.
> **Cập nhật 2026-12-01:** có **một điểm mở**, QĐ9 (mục 5). Không tự chọn thay sinh viên.
> **Cập nhật 2026-12-02 (sau tính năng 006):** QĐ9 đã **chốt hướng**: giờ mở cửa để sau; ảnh quán và mô tả quán làm ở một tính năng riêng sau 006. **Chưa chốt chi tiết** (xem mục 5). Không tự chốt thêm điểm nào.
> **Cập nhật 2026-12-07 (sau tính năng 007):** phần **ảnh quán và mô tả quán** của QĐ9 đã **đóng**: làm ở tính năng `007-anh-mo-ta-quan` (kết luận ở mục 5). **Giờ mở cửa vẫn để sau**, đó là phần duy nhất của QĐ9 còn treo.

## 0. Cách đọc file này

Mỗi quyết định có cùng một khung:

- **Vấn đề**: câu hỏi cần trả lời, kèm ví dụ đời thường.
- **Đang chọn tạm**: phương án mà thiết kế hiện tại đã dùng để chạy được.
- **Các hướng**: ưu, nhược của từng hướng.
- **Mình đề xuất**: ý kiến của Claude, **không phải quy định**. Bạn có quyền chọn khác.
- **Chốt trước**: tuần nào phải có câu trả lời.

Nếu bạn đồng ý hết, chỉ cần nhắn: "chốt theo đề xuất". Muốn đổi chỗ nào thì ghi số quyết định và hướng mới (ví dụ "QĐ4 chọn B").

## 1. Đã chốt (để đối chiếu, không cần làm gì)

| Quyết định | Nội dung |
| --- | --- |
| Hướng B cho Flash Sale | Mỗi khách có **một lượt giữ cho mỗi món**; lượt giữ gồm `quantity` suất, không vượt `max_per_customer` (quán đặt khi đăng ký món, mặc định 1, tối đa 99). SQL đã sửa và chạy thử. |
| Đơn Flash Sale | Vẫn là đơn riêng, **chỉ chứa một món**, không gộp hóa đơn với món khác. Gộp nhiều món cùng quán đưa vào hướng phát triển. |
| Phiên bản Spring | **Spring Boot 4.x + Spring Cloud 2025.1.x** thay cho "3.x" trong kế hoạch, vì mọi nhánh 3.x đã hết hỗ trợ mã nguồn mở từ 30/6/2026. |
| Công cụ điều khiển AI | Dùng **Spec Kit** cho Claude Code; đánh giá lại sau tuần 3. |
| QĐ2–QĐ8, 3A, 3B | Chốt theo đề xuất, chi tiết ở bảng mục 4. |
| Thời hạn (QĐ7) | **X = 10 phút** (thanh toán VNPay), **Y = 7 phút** (quán xác nhận), **H = 5 phút** (giữ chỗ Flash Sale). |
| 3C | Gỡ món khỏi phiên = chặn lượt giữ mới, lượt đã giữ vẫn hợp lệ; thêm trạng thái `REMOVED` và UC35.3. SQL đã sửa và chạy thử. |

## 2. Bảy quyết định (QĐ2 – QĐ8)

### QĐ2. Hai phiên Flash Sale có được diễn ra cùng giờ không?

**Vấn đề.** Admin đã tạo "Flash Sale trưa 12h–13h". Admin có tạo thêm được "Flash Sale đồ uống 12h30–14h" không?

**Đang chọn tạm.** Không được chồng. Database chặn bằng ràng buộc `ex_flash_sale_sessions_overlap` (phiên đã hủy không tính).

| Hướng | Ưu | Nhược |
| --- | --- | --- |
| **A. Không chồng** (đang chọn) | Chỉ có một phiên đang diễn ra nên trang Flash Sale và đồng hồ đếm ngược đơn giản; demo và load test rõ ràng | Admin không chạy được hai chương trình song song |
| **B. Cho chồng** | Linh hoạt hơn | Giao diện phải hiển thị nhiều phiên cùng lúc; cần thêm quy tắc khi một món đăng ký ở hai phiên chồng giờ (hiện chỉ chặn trùng trong cùng một phiên); rate limit và load test phức tạp hơn |

**Mình đề xuất A.** Mục tiêu của đồ án là chứng minh không bán vượt suất, không cần nhiều phiên song song.
**Đổi sau thì sao.** Bỏ một ràng buộc là xong ở phía database, nhưng quy tắc món trùng và giao diện phải làm thêm.
**Chốt trước:** tuần 8.

### QĐ3. Món bị Admin gỡ vì vi phạm có quay lại được không?

**Vấn đề.** Một món đã duyệt, sau đó Admin phát hiện vi phạm và "Gỡ món vi phạm" (UC32.3), món chuyển sang `REMOVED`. Quán sửa lỗi xong, có bán lại được món đó không?

**Đang chọn tạm.** `REMOVED` là trạng thái cuối. Muốn bán lại, quán tạo món mới và chờ Admin duyệt từ đầu.

| Hướng | Ưu | Nhược |
| --- | --- | --- |
| **A. Trạng thái cuối** (đang chọn) | Ít việc nhất, không có luồng ngược; trách nhiệm của Admin rõ ràng | Món mới có mã mới nên **điểm đánh giá của món cũ không chuyển sang**; quán phải nhập lại thông tin |
| **B. Cho gửi lại** (REMOVED → PENDING) | Giữ đánh giá và lịch sử món; thân thiện với quán | Thêm một chuyển trạng thái, một nút trên giao diện quán; Admin cần thấy lý do gỡ lần trước |

**Mình đề xuất A** cho giai đoạn này, làm B nếu còn thời gian cuối kỳ. Theo mô tả trong tài liệu thiết kế, database không chặn việc chuyển trạng thái này nên B chỉ là quy tắc trong service (mình chưa kiểm tra file SQL của restaurant-service).
**Chốt trước:** tuần 4.

### QĐ4. Một chủ quán (Merchant) có được sở hữu nhiều nhà hàng không?

**Vấn đề.** Một chủ chuỗi có 3 chi nhánh. Họ dùng một tài khoản hay ba tài khoản?

**Đang chọn tạm.** Mỗi Merchant đúng một nhà hàng (`restaurants.owner_id` duy nhất).

| Hướng | Ưu | Nhược |
| --- | --- | --- |
| **A. Một quán một tài khoản** (đang chọn) | Mọi màn hình quản lý chỉ cần `X-User-Id` là biết quán nào; ít màn hình, ít API | Chủ chuỗi phải tạo nhiều tài khoản (nhiều email) |
| **B. Một tài khoản nhiều quán** | Sát thực tế hơn | Mọi màn quản lý thêm bước "chọn quán"; mọi API phải nhận mã quán và kiểm tra quyền sở hữu; đăng ký đối tác được làm nhiều lần; bỏ ràng buộc duy nhất |

**Mình đề xuất A.** Một lưu ý khi code: kiểm quyền theo cách "quán này có `ownerId` bằng `X-User-Id` không", đừng giả định "mỗi người chỉ có một quán", để sau này đổi sang B ít phải sửa.
**Chốt trước:** tuần 4 (đầu giai đoạn restaurant-service).

### QĐ5. Phí giao hàng tính thế nào?

**Vấn đề.** Quán tự giao, vậy phí giao do ai quy định và tính ra sao?

**Đang chọn tạm.** Mỗi quán đặt một mức phí cố định (`restaurants.delivery_fee`, mặc định 0 đồng). Phí được chép vào đơn (`orders.shipping_fee`).

| Hướng | Ưu | Nhược |
| --- | --- | --- |
| **A. Một mức cố định mỗi quán** (đang chọn) | Đơn giản, đủ cho luồng đặt hàng | Không có khuyến mãi miễn phí giao |
| **B. Cố định + miễn phí từ mức X đồng** | Giống nhiều ứng dụng thật | Thêm một cột, một quy tắc ở trang quản lý quán và khi đặt hàng |
| **C. Theo khoảng cách** | Sát thực tế nhất | Cần định vị và tính khoảng cách; kế hoạch đã xếp vào Won't |

**Mình đề xuất A.**
**Chốt trước:** tuần 4. Xem thêm mục 3B về phí giao của đơn Flash Sale.

### QĐ6. Khóa tài khoản thì token đang dùng có hết hiệu lực ngay không?

**Vấn đề.** Admin khóa tài khoản của khách A lúc 10:00. Token của A còn hạn đến 10:15. Trong 15 phút đó A còn đặt hàng được không?

**Đang chọn tạm.** Hết hiệu lực ngay. Khi khóa, identity-service ghi vào Redis key `auth:user-revoked:{userId}` thời điểm khóa; Gateway từ chối mọi token cấp trước thời điểm đó. Refresh token cũng bị thu hồi trong database.

| Hướng | Ưu | Nhược |
| --- | --- | --- |
| **A. Thu hồi ngay** (đang chọn) | Khóa có hiệu lực tức thì, demo UC30 thuyết phục | Gateway thêm một lần đọc Redis mỗi request có JWT (có thể gộp với kiểm tra token đã đăng xuất thành một lệnh `MGET`) |
| **B. Chỉ chặn đăng nhập và refresh mới** | Bớt một key Redis | Người bị khóa vẫn thao tác được đến khi access token hết hạn |
| **C. Gateway hỏi identity-service mỗi request** | Luôn chính xác | Thêm phụ thuộc đồng bộ vào identity-service ở mọi request, trái nguyên tắc Gateway tự xác thực JWT |

**Mình đề xuất A.** Chi phí rất nhỏ và quy tắc dễ giải thích khi bảo vệ.
**Thông số đi kèm (đề xuất, chưa chốt):** access token sống 15 phút, refresh token 7 ngày (file thiết kế đã gợi ý 7 ngày cho refresh).
**Chốt trước:** **tuần 3**, vì Gateway và identity-service làm tuần này.

### QĐ7. Các mốc thời hạn (X, Y, H) có giá trị bao nhiêu, lưu ở đâu?

**Vấn đề.** Hệ thống có ba mốc thời gian. Thiết kế chỉ lưu *hạn chót đã tính sẵn* trên từng đơn, còn con số phút nằm ở cấu hình:

| Ký hiệu | Ý nghĩa | Cột lưu hạn chót | Quá hạn thì |
| --- | --- | --- | --- |
| **X** | Hạn thanh toán VNPay của đơn thường | `orders.payment_deadline` | Hủy đơn (`PAYMENT_TIMEOUT`) |
| **Y** | Hạn quán xác nhận đơn | `orders.confirm_deadline` | Hủy đơn; hoàn tiền nếu đã trả VNPay (`CONFIRMATION_TIMEOUT`) |
| **H** | Hạn giữ chỗ Flash Sale | `flash_sale_reservations.expires_at` | Hoàn kho (`PAYMENT_TIMEOUT`) |

**Giá trị đã chốt (2026-10-28): X = 10 phút, Y = 7 phút, H = 5 phút.** Dữ liệu mẫu trong `kiem-thu-rang-buoc.sql` vẫn dùng 15, 10, 10 phút, chỉ là dữ liệu thử. Gợi ý ban đầu của Claude để đối chiếu:

| Mốc | Gợi ý | Lý do |
| --- | --- | --- |
| X | 10–15 phút | Khách phải chuyển sang ứng dụng ngân hàng và nhập OTP; 7 phút khá chặt |
| Y | 5–10 phút | Quán chỉ cần xem và bấm xác nhận; 7 phút hợp lý |
| H | 5–10 phút | Giữ chỗ càng lâu thì suất bị chiếm càng lâu khi khách bỏ dở |

**Lưu ở đâu.**

| Hướng | Ưu | Nhược |
| --- | --- | --- |
| **A. Cấu hình** (đang chọn): file `application.yml` trước, chuyển sang Config Server sau | Đổi giá trị không cần sửa code; khi demo đặt 1–2 phút để thấy hủy đơn tự động | Config Server là mục Should, làm muộn |
| **B. Hằng số trong code** | Nhanh nhất | Đổi giá trị phải build lại |
| **C. Bảng trong database + màn hình Admin** | Chỉnh lúc chạy | Thêm bảng, API, màn hình không phục vụ mục tiêu chính |

**Mình đề xuất A.** Đổi đơn cũ không bị ảnh hưởng vì hạn chót đã lưu theo từng đơn.
**Trạng thái:** đã chốt cả giá trị lẫn nơi lưu.

### QĐ8. Đăng ký đối tác: tạo dữ liệu theo thứ tự nào?

**Vấn đề.** Khi một Guest đăng ký làm đối tác, hệ thống phải tạo hai thứ ở hai service khác nhau: tài khoản Merchant (identity-service) và hồ sơ nhà hàng cùng giấy tờ (restaurant-service). Nếu bước hai lỗi thì sao?

**Đang chọn tạm.** Tạo tài khoản trước, rồi tạo hồ sơ quán với `owner_id` là mã tài khoản. Bước hai lỗi thì Merchant đăng nhập và nộp lại hồ sơ. Tài liệu chưa nói ai điều phối hai bước; mình hiểu là **frontend** gọi lần lượt hai API.

| Hướng | Ưu | Nhược |
| --- | --- | --- |
| **A. Frontend điều phối hai bước** (đang chọn) | Không thêm phụ thuộc giữa các service; lỗi bước hai trở thành luồng bình thường ("hồ sơ chưa hoàn tất") | Người dùng thấy hai bước; giao diện phải nhận ra trạng thái "đã có tài khoản, chưa có hồ sơ" |
| **B. identity-service gọi restaurant-service bằng Feign** | Người dùng chỉ thấy một bước | Thêm phụ thuộc không có trong bảng Feign của kế hoạch; bước hai lỗi thì phải hủy tài khoản vừa tạo |
| **C. Dùng sự kiện Kafka (Saga)** | Đúng tinh thần bất đồng bộ | File giấy tờ không đi qua Kafka được, vẫn phải gửi thẳng cho restaurant-service nên không đơn giản hơn |

**Mình đề xuất A.** Tuần 3 chỉ làm phần identity (tạo tài khoản Merchant); phần hồ sơ quán làm ở tuần 4.
**Chốt trước:** **tuần 3**.

## 3. Ba điểm phát sinh (chưa có trong thiết kế)

Ba điểm này mình thấy khi rà soát tuần 3. Chúng chưa nằm trong danh sách tám quyết định ban đầu.

### 3A. Đăng ký xong có phải xác thực email mới đăng nhập được không?

**Vấn đề.** Database có trạng thái `UNVERIFIED` (mặc định khi đăng ký), có mã xác thực email, nhưng danh sách use case chỉ nhắc xác thực email (C01) như một phần của Quên mật khẩu (UC09). Dịch vụ gửi email (notification-service) lại làm ở tuần 7, tuần 3 chưa gửi được thư.

| Hướng | Ưu | Nhược |
| --- | --- | --- |
| **1. Tạo tài khoản `ACTIVE` ngay** | Không phụ thuộc email; tuần 3 chạy được ngay | Không kiểm tra được email thật |
| **2. Tạo `UNVERIFIED` nhưng vẫn cho đăng nhập; gửi thư xác thực từ tuần 7** | Giữ thiết kế database | Trạng thái `UNVERIFIED` tồn tại mà chưa có ý nghĩa nghiệp vụ |
| **3. Bắt buộc xác thực trước khi đăng nhập** | Chặt chẽ nhất | Phải có SMTP (hoặc hộp thư giả như MailHog) ngay từ tuần 3 |

**Mình đề xuất 1** cho tuần 3, và cân nhắc bật xác thực ở tuần 7 nếu còn thời gian (mục Should).
**Chốt trước:** **tuần 3**.

### 3B. Đơn Flash Sale có tính phí giao hàng của quán không?

**Vấn đề.** Thiết kế chưa nói rõ; dữ liệu mẫu đang để phí giao bằng 0 cho đơn Flash Sale, chỉ vì mẫu nhập như vậy.

| Hướng | Ưu | Nhược |
| --- | --- | --- |
| **1. Tính như đơn thường** | Một quy tắc cho mọi đơn, dùng chung code | Giá Flash Sale thấp nhưng khách vẫn trả phí giao |
| **2. Miễn phí giao cho Flash Sale (quán chịu)** | Hấp dẫn khách hơn | Thêm một nhánh quy tắc |

**Mình đề xuất 1.**
**Chốt trước:** tuần 8.

### 3C. Admin gỡ một món khỏi phiên Flash Sale đúng lúc khách đang mua thì xử lý ra sao?

**Tình huống (sinh viên nêu).** Khách chuẩn bị mua một món Flash Sale, đúng lúc đó Admin gỡ món khỏi phiên.

**Hiện trạng.** `flash_sale_items.status` chỉ có `PENDING`, `APPROVED`, `REJECTED`; use case UC35.2 chỉ từ chối *đăng ký*, chưa có cách gỡ món đã duyệt. Khi món bị gỡ vì vi phạm ở restaurant-service (QĐ3), cũng chưa có sự kiện nào báo sang flashsale-service.

**Nguyên tắc đề xuất:** *gỡ = chặn lượt giữ mới; lượt đã giữ trước thời điểm gỡ vẫn được tôn trọng.* Lý do: công bằng với khách đã bấm mua trước, và không phải làm thêm luồng hủy hay hoàn tiền.

| Khách đang ở bước nào lúc Admin gỡ | Kết quả đề xuất |
| --- | --- |
| Đang xem trang, chưa bấm mua | Món hiện "đã ngừng bán"; bấm mua thì bị từ chối kèm thông báo "món không còn trong phiên" |
| Bấm mua đúng lúc Admin gỡ | Chỉ có hai kết quả: mua xong trước lệnh gỡ thì hợp lệ, sau lệnh gỡ thì bị từ chối. Không có trạng thái lưng chừng |
| Đã giữ suất, chưa thanh toán | Vẫn thanh toán được trong hạn giữ chỗ H; hết hạn thì hoàn kho như thường |
| Đã thanh toán, đơn đang xử lý | Giữ nguyên, quán xử lý như đơn thường |

**Cách làm.**

1. Thêm trạng thái `REMOVED` cho `flash_sale_items` (lý do bắt buộc, giống `REJECTED`; chỉ gỡ được khi phiên đang `SCHEDULED` hoặc `ACTIVE`). Thêm use case con UC35.3 "Gỡ món khỏi phiên" «extend» UC35.
2. Redis: trường `status` trong `fs:item:{itemId}` đặt thành `REMOVED`. Lua script kiểm tra trường này **đầu tiên** và từ chối nếu món không còn ở trạng thái bán. Lua và lệnh gỡ đều là thao tác nguyên tử trên Redis nên không xảy ra trường hợp lưng chừng.
3. Thứ tự khi gỡ: ghi Redis (chặn bán) trước, rồi ghi PostgreSQL; nếu PostgreSQL lỗi thì hoàn tác Redis.
4. Đối soát tồn kho không đổi, vì kho chỉ bị trừ bởi các lượt hợp lệ nên `difference = 0` vẫn đúng. Suất còn lại của món bị gỡ không bán nữa.
5. Giao diện ghi "đã ngừng bán"; thông báo cho Merchant là mục Should.

**Phương án khác (không đề xuất cho nhóm Must).** Hủy luôn các lượt giữ chưa thanh toán và hoàn kho. Phải thêm lý do mới ở `ck_flash_sale_reservations_reason`, `ck_orders_cancel_reason` (và `ck_refunds_reason` nếu đã trả tiền) cùng một luồng Saga. Với món vi phạm nghiêm trọng mà khách đã trả tiền: Admin liên hệ quán từ chối đơn (UC25); luồng từ chối rồi hoàn tiền đã có sẵn.

**Tự động hóa (Could).** Khi món bị gỡ trên toàn nền tảng (QĐ3), restaurant-service phát sự kiện `DishRemoved` để flashsale-service tự gỡ món khỏi phiên. Sự kiện này chưa có trong danh sách.

**Trạng thái:** sinh viên đồng ý (2026-10-28). `V1` của flashsale-service đã sửa (trạng thái `REMOVED`, ràng buộc `ck_flash_sale_items_reason`) và có thêm 3 phép thử.

## 4. Bảng tóm tắt đề xuất

Toàn bộ cột "Đề xuất của Claude" **đã được sinh viên chốt (2026-10-28)**, gồm giá trị thời hạn (X = 10, Y = 7, H = 5 phút) và hướng 3C.

| Quyết định | Đề xuất của Claude | Chốt trước |
| --- | --- | --- |
| QĐ2 Phiên Flash Sale chồng giờ | A. Không chồng | Tuần 8 |
| QĐ3 Món bị gỡ | A. Trạng thái cuối | Tuần 4 |
| QĐ4 Merchant và số quán | A. Một quán một tài khoản | Tuần 4 |
| QĐ5 Phí giao hàng | A. Một mức cố định mỗi quán | Tuần 4 |
| QĐ6 Khóa tài khoản và token | A. Thu hồi ngay (access 15 phút, refresh 7 ngày) | **Tuần 3** |
| QĐ7 Thời hạn X, Y, H | A. Cấu hình; X = 10, Y = 7, H = 5 phút | Đã chốt |
| QĐ8 Đăng ký đối tác | A. Frontend điều phối hai bước | **Tuần 3** |
| 3A Xác thực email | 1. Tạo `ACTIVE` ngay | **Tuần 3** |
| 3B Phí giao đơn Flash Sale | 1. Tính như đơn thường | Tuần 8 |
| 3C Admin gỡ món khỏi phiên Flash Sale | Chặn lượt giữ mới, tôn trọng lượt đã giữ | Đã chốt |

**Còn mở:** một phần của QĐ9 (mục 5): giờ mở cửa, để sau. Phần ảnh quán và mô tả quán đã đóng ở 007 (2026-12-07).

## 5. Điểm mở phát sinh sau tính năng 005 (2026-12-01)

### QĐ9. Ảnh quán (logo, ảnh bìa), mô tả quán, giờ mở cửa làm ở đâu?

**Vấn đề.** Ảnh quán (logo, ảnh bìa), mô tả quán, giờ mở cửa: không làm ở 004 và 005; chưa chốt làm ở đâu (cần trước hoặc cùng lúc trang khách xem quán ở 006 nếu muốn hiển thị ảnh quán).

**Đang chọn tạm.** Không làm ở 004 và 005. Hệ quả: các cột tương ứng của `restaurants` (`logo_url`, `cover_image_url`, `description`, `open_time`, `close_time`) giữ trống; trang khách xem quán ở 006 chưa có ảnh quán.

| Hướng | Ưu | Nhược |
| --- | --- | --- |
| **A. Làm trước hoặc cùng lúc 006** | Trang khách xem quán hiển thị được ảnh quán | Thêm việc trước hoặc trong 006 |
| **B. Chưa làm khi làm 006** | Không thêm việc cho 006 | Trang khách xem quán chưa có ảnh quán |

**Mình đề xuất:** chưa đề xuất.
**Chốt trước:** khi lập đặc tả tính năng 006.

**Đã chốt hướng (sinh viên, 2026-12-01 và khi duyệt 006):**

- **Giờ mở cửa** (`open_time`, `close_time`): **để sau**, không làm ở 006. Trang khách chỉ hiển thị tình trạng nhận đơn (`OPEN`, `PAUSED`) đã có.
- **Ảnh quán** (logo, ảnh bìa) và **mô tả quán**: làm ở một **tính năng riêng, nhỏ**, sau 006 và trước giao diện khách. (Lúc chốt hướng chưa đặt số; sau đó là `007-anh-mo-ta-quan`, xem kết luận cuối mục.) Tính năng này cần thêm một **trường báo quán có ảnh hay không** vào phản hồi công khai (hợp đồng `specs/006-khach-xem-quan/contracts/public-api.md` mục 6 đã chừa chỗ: chỉ thêm trường, khi thêm vào chi tiết quán và thực đơn phải tăng `v` của giá trị đệm).
- 006 **không** làm các việc trên: các cột `logo_url`, `cover_image_url`, `description`, `open_time`, `close_time` của `restaurants` vẫn trống; trang khách xem quán ở 006 chưa có ảnh quán, mô tả quán và giờ mở cửa; phản hồi công khai không có các trường này.

**Chưa chốt (không tự chọn), ghi lúc chốt hướng:** số hiệu và tên của tính năng ảnh quán, cách lưu và phục vụ ảnh quán (theo mẫu ảnh món của 005 hay khác), kích thước và định dạng cho phép, quy tắc kiểm duyệt ảnh quán, và có làm cùng lúc giờ mở cửa hay không khi đã có tính năng riêng.

**Kết luận phần ảnh quán và mô tả quán (đã đóng, 2026-12-07, tính năng `007-anh-mo-ta-quan`):**

- **Tên và số hiệu:** `007-anh-mo-ta-quan` (Spec Kit đặt khi tạo tính năng). Các giao diện về sau gọi không số ("giao diện khách", "giao diện chủ quán và Admin"); số hiệu do Spec Kit đặt khi tạo từng tính năng.
- **Định dạng và dung lượng:** chỉ **JPEG và PNG**, xác định theo nội dung thật của tệp (dấu hiệu đầu tệp, như ảnh món của 005); tối đa **5 MiB** mỗi ảnh. **Không kiểm kích thước điểm ảnh** (rộng, cao, tỉ lệ).
- **Lưu và phục vụ:** theo mẫu ảnh món của 005: kho con `restaurants/` trong cùng volume ảnh; cột `logo_url`, `cover_image_url` chứa khóa tệp. Đường ảnh công khai `GET /restaurants/{id}/logo` và `/cover` chỉ phục vụ quán `APPROVED` có ảnh đó.
- **Kiểm duyệt:** **không** để Admin duyệt lại; đặt, đổi, xóa ảnh hoặc mô tả không đổi trạng thái duyệt của quán và không đưa quán vào hàng chờ của Admin. Hồ sơ đang `PENDING` thì bị khóa (không đặt được); `REJECTED` và `APPROVED` đặt được.
- **Mô tả quán:** văn bản thuần, tối đa **500 ký tự** (đếm theo code point) sau chuẩn hóa; xuống dòng `\n`; ký tự điều khiển khác (và ký tự thay thế đứng riêng) bị từ chối; chuỗi trống nghĩa là xóa (lưu `null`).
- **Phản hồi công khai:** danh sách quán thêm `hasLogo`; chi tiết quán thêm `hasLogo`, `hasCover`, `description` (phong bì đệm chi tiết quán tăng lên `v` 2); tìm món và thực đơn không đổi.
- **Giờ mở cửa** (`open_time`, `close_time`): **không làm** ở 007, **vẫn để sau**. Đây là phần còn treo của QĐ9; khi làm thì hỏi sinh viên, không tự chọn.

Chi tiết: `docs/tien-do-thiet-ke-csdl.md` mục 17 và `specs/007-anh-mo-ta-quan/`.
