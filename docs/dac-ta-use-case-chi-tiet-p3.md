# Đặc tả use case chi tiết – Phần 3: Nhà hàng, thực đơn, kiểm duyệt, đánh giá

> Phần 3/5 của `claude/dac-ta-use-case-chi-tiet.md` (đọc phần 1 trước: quy ước, bảng đối chiếu ĐC, điểm mở ĐM, danh mục sự kiện). Cập nhật: 2026-11-09.
> Gồm: UC01–UC04, UC20, UC22, UC23, UC24 (UC24.1–UC24.5), UC29, UC32 (UC32.1–UC32.3), UC33, UC36. Tất cả thuộc restaurant-service (trừ khi ghi khác).

---

## UC01 – Xem danh sách nhà hàng

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Khách vãng lai (và mọi tác nhân kế thừa) |
| Ưu tiên, service | Must; restaurant-service |
| Tiền điều kiện | Không cần đăng nhập |
| Hậu điều kiện | Không đổi dữ liệu |

**Luồng chính:** (1) Khách mở trang chủ/danh sách. (2) restaurant-service trả các quán `APPROVED` **đang mở nhận đơn** hay tạm ngưng (hiển thị nhãn trạng thái), kèm tên, ảnh, loại hình, điểm đánh giá trung bình, phí giao; phân trang. (3) Ô danh mục ở trang chủ lấy từ 12 loại hình (`cuisine-types::all`, cache 24 giờ); bấm một loại thì chuyển sang UC02.1.
**Ghi chú:** chỉ quán đã duyệt hiển thị (chỉ mục có điều kiện `idx_restaurants_public`). Danh sách đọc qua cache Cache-Aside khi cần.

## UC02 – Tìm kiếm nhà hàng, món ăn

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Khách vãng lai |
| Ưu tiên, service | Must; restaurant-service |
| Quan hệ | «extend» UC02.1 Lọc theo loại hình quán; UC02.2 Lọc theo khoảng giá; UC02.3 Lọc theo điểm đánh giá (chỉ có khi đã làm phần đánh giá, Should) |

**Luồng chính:** (1) Khách nhập từ khóa (tên quán hoặc tên món). (2) restaurant-service chuẩn hóa từ khóa (chữ thường, bỏ dấu) và tìm bằng `search_text` (chỉ mục GIN trigram): gõ "bun bo" ra "Bún bò Huế". (3) Kết quả gồm quán và món `APPROVED`, chưa xóa mềm. (4) «extend» UC02.1–02.3: áp bộ lọc (loại hình, khoảng giá món `price`, điểm trung bình); lọc kết hợp được. (5) Phân trang, sắp xếp mặc định theo độ khớp.
**Ngoại lệ:** không có kết quả: hiển thị trạng thái rỗng và gợi ý bỏ bớt bộ lọc. **Ghi chú:** món cụ thể (ví dụ "bánh đa") tìm bằng từ khóa, không thành loại hình.

## UC03 – Xem chi tiết nhà hàng, thực đơn

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Khách vãng lai |
| Ưu tiên, service | Must; restaurant-service; Redis |

**Luồng chính:** (1) Khách chọn một quán. (2) restaurant-service trả thông tin quán (tên, địa chỉ, loại hình, giờ/tình trạng nhận đơn, phí giao, điểm) và thực đơn: các danh mục (`menu_categories`) và món `APPROVED`, chưa xóa mềm, kèm giá, ảnh, trạng thái còn/hết món (`is_available`). (3) Thực đơn đọc qua cache Redis `restaurant:menu::{restaurantId}` (TTL 10 phút) và `restaurant:detail::{id}`: cache trúng thì trả ngay, trượt thì đọc DB rồi nạp lại (Cache-Aside). (4) Nút "Thêm vào giỏ" (UC13.1): khách vãng lai bấm thì phải đăng nhập.
**Ghi chú:** cache bị xóa khi Admin duyệt/gỡ món hoặc Merchant sửa/xóa món/đổi giá/đổi còn-hết món (UC24, UC23.2, UC32). Quán chưa `APPROVED` trả 404 với khách.

## UC04 – Đọc đánh giá

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Khách vãng lai |
| Ưu tiên, service | Should; restaurant-service |

**Luồng chính:** (1) Khách mở tab đánh giá của quán hoặc món. (2) restaurant-service trả điểm trung bình (quán: trung bình điểm các món; món: trung bình điểm món), số lượt, và danh sách đánh giá **không bị ẩn** (`reviews`, `review_items`) mới nhất trước, phân trang, kèm tên người đánh giá (snapshot `customer_name`) và phản hồi của quán nếu có (Could). Đánh giá bị Admin ẩn (UC36) không hiển thị và không tính vào điểm.

---

## UC20 – Viết đánh giá

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Khách hàng |
| Ưu tiên, service | Should; restaurant-service |
| Tiền điều kiện | Khách đã đăng nhập; đơn của chính khách ở trạng thái `COMPLETED` và chưa được đánh giá |
| Hậu điều kiện | Có `reviews` và các `review_items`; điểm trung bình quán và món được cập nhật |

**Luồng chính:** (1) Từ lịch sử đơn (UC19) khách chọn đơn hoàn tất, bấm "Đánh giá". (2) Khách chấm sao 1–5 cho **từng món** trong đơn và nhập nhận xét chung. (3) restaurant-service kiểm tra đơn có trong `completed_orders` (bản sao tạo khi nhận `OrderCompleted`), thuộc về khách (`X-User-Id` = `completed_orders.customer_id`), chưa có đánh giá. (4) Lưu `reviews` và `review_items` trong một giao dịch, tính lại `rating_avg` của quán (trung bình điểm các món trong đánh giá không bị ẩn) và của từng món. (5) Xóa cache liên quan, báo thành công.
**Ngoại lệ:** 3a. Đơn chưa hoàn tất, chưa có bản sao (sự kiện chưa tới), sai chủ đơn, hoặc đã đánh giá (`reviews.order_id` duy nhất): từ chối. Điểm ngoài 1–5: báo lỗi.
**Quy tắc:** chỉ đơn đã hoàn tất, mỗi đơn một lần.

## UC29 – Xem đánh giá của quán

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Chủ nhà hàng |
| Ưu tiên, service | Could; restaurant-service |
| Quan hệ | «extend» UC29.1 Phản hồi đánh giá |

**Luồng chính:** (1) Merchant mở "Đánh giá của quán". (2) restaurant-service trả đánh giá của chính quán (theo `owner_id` = `X-User-Id`). (3) «extend» UC29.1: Merchant nhập phản hồi cho một đánh giá; hệ thống lưu phản hồi và hiển thị công khai ở UC04. Merchant không sửa/ẩn đánh giá của khách (ẩn là việc của Admin, UC36).

## UC36 – Ẩn đánh giá vi phạm

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Quản trị viên |
| Ưu tiên, service | Could; restaurant-service |

**Luồng chính:** (1) Admin mở danh sách đánh giá, chọn đánh giá có nội dung vi phạm. (2) Bấm "Ẩn", nhập lý do. (3) restaurant-service đặt cờ ẩn, ghi `hidden_by` (Admin) và thời điểm, tính lại điểm trung bình của quán và món (loại đánh giá bị ẩn), xóa cache. Đánh giá bị ẩn không hiển thị với khách và quán.

---

## UC22 – Quản lý thông tin nhà hàng

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Chủ nhà hàng |
| Mô tả | Sửa thông tin và loại hình quán; cập nhật giấy tờ cơ sở |
| Ưu tiên, service | Must; restaurant-service |
| Tiền điều kiện | Merchant đã đăng nhập; quán của mình ở `APPROVED` |
| Hậu điều kiện | Thông tin quán/giấy tờ được cập nhật |
| Quan hệ | «extend» UC22.1 Cập nhật giấy tờ cơ sở |

**Luồng chính:** (1) Merchant mở "Thông tin nhà hàng"; restaurant-service trả hồ sơ quán của `X-User-Id` (mỗi Merchant một quán). (2) Sửa tên, địa chỉ, số điện thoại, ảnh, **phí giao hàng** (mức cố định, mặc định 0, `delivery_fee` ≥ 0) và chọn lại 1–2 loại hình. (3) restaurant-service kiểm tra và lưu (khóa lạc quan `version`), xóa cache `restaurant:detail::{id}`. (4) «extend» UC22.1: tải giấy tờ cơ sở mới (PDF/JPEG/PNG, ≤ 10 MB); hệ thống thêm dòng `restaurant_documents` `PENDING`; **quán vẫn hoạt động bình thường trong lúc chờ Admin xem lại**; khi Admin duyệt giấy mới thì giấy cũ cùng loại chuyển `SUPERSEDED`.
**Ngoại lệ:** quá 2 hoặc 0 loại hình, sai định dạng/dung lượng tệp: báo lỗi. Hai người sửa cùng lúc (`version`): báo "dữ liệu đã thay đổi, tải lại". Quán chưa duyệt: Merchant không vào được màn này (chỉ xem trạng thái hồ sơ).

**Quy tắc bổ sung từ 004** (tính năng `004-nha-hang`, 2026-11-25; các mục trên giữ nguyên, hợp đồng chi tiết ở `specs/004-nha-hang/contracts/restaurant-api.md`):

- **Chưa làm ở 004:** ảnh quán (logo, ảnh bìa) chưa làm ở 004, dời sang một tính năng sau cùng đường tải và xem ảnh công khai, nên UC22 chưa trọn phần ảnh. Mô tả quán và giờ mở/đóng cửa cũng chưa làm. Bước xóa cache `restaurant:detail::{id}` ở luồng chính không có ở 004 vì chưa có cache.
- **Quy tắc theo ĐM-09:** ngoài quán `APPROVED`, Merchant có hồ sơ `REJECTED` được sửa thông tin và loại hình (`PUT /restaurants/me`, hồ sơ vẫn `REJECTED` cho tới khi gửi lại), được tải lại giấy không đạt (giấy hiện hành đang `PENDING` hoặc `REJECTED` thì thay được; giấy hiện hành đã `APPROVED` bị khóa, trả `409 DOCUMENT_LOCKED`), rồi gửi lại (`POST /restaurants/me/resubmit`) để hồ sơ về `PENDING`: lý do từ chối cũ bị xóa, hồ sơ xuất hiện lại ở hàng chờ của Admin theo thời điểm gửi lần đầu, không giới hạn số lần gửi lại. Gửi lại bị chặn (`409 DOCUMENTS_REJECTED`) khi giấy hiện hành của một loại còn `REJECTED`. Hồ sơ `PENDING` khóa hoàn toàn: Merchant chỉ xem, sửa thông tin hay nộp giấy đều trả `409 RESTAURANT_LOCKED`. Quán `APPROVED` sửa thông tin có hiệu lực ngay, vẫn `APPROVED` và không vào lại hàng chờ.
- **Giấy hiện hành:** giấy hiện hành của một loại là giấy `APPROVED` nếu có; nếu không thì là giấy duy nhất còn lại ở trạng thái `PENDING` hoặc `REJECTED`. Mỗi loại tối đa một giấy chờ xem. Khi quán `APPROVED` nộp giấy mới, giấy `PENDING` hoặc `REJECTED` cũ cùng loại chuyển `SUPERSEDED` (đã được thay) ngay, giấy `APPROVED` giữ nguyên và quán vẫn hoạt động. Admin có danh sách quán đã duyệt có giấy mới chờ xem (`GET /admin/restaurants/pending-documents`).
- **Khóa lạc quan:** `version` do client gửi ở sửa thông tin và gửi lại; lấy từ `GET /restaurants/me`. `version` cũ trả `409 STALE_VERSION`, Merchant phải mở lại hồ sơ.
- **Phí giao hàng:** `deliveryFee` tùy chọn khi nộp hồ sơ (bỏ qua là 0) và khi sửa (bỏ qua là giữ nguyên); số nguyên đồng từ 0 đến tối đa 1 000 000 đồng, ngoài khoảng hoặc không phải số nguyên trả `400 VALIDATION_ERROR`.
- **Giới hạn kích thước tệp giấy tờ:** mỗi tệp tối đa 10 MiB (10 485 760 byte) theo hợp đồng và V1; ghi "≤ 10 MB" ở các mục trên được hiểu theo giới hạn này.

## UC23 – Cập nhật trạng thái hoạt động

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Chủ nhà hàng |
| Ưu tiên, service | Must; restaurant-service (order-service kiểm tra qua Feign khi đặt hàng) |
| Quan hệ | «extend» UC23.1 Mở/tạm ngưng nhận đơn; «extend» UC23.2 Đánh dấu còn/hết món |

**Luồng chính:** (1) Merchant mở bảng điều khiển quán. (2) UC23.1: bật `OPEN` hoặc `PAUSED`; restaurant-service chỉ cho `OPEN` khi quán `APPROVED` (CHECK ở DB). (3) UC23.2: bật/tắt `is_available` của từng món; **không cần duyệt lại**. (4) restaurant-service lưu và xóa cache thực đơn/chi tiết.
**Quy tắc:** quán `PAUSED` không nhận đơn mới; đơn đã có vẫn xử lý bình thường. order-service kiểm tra trạng thái này (và món còn bán) khi đặt hàng (UC14 bước 5). Đơn Flash Sale không phụ thuộc `is_available` lúc giữ suất nhưng phụ thuộc trạng thái `APPROVED` của món lúc đăng ký (UC27).

**Quy tắc bổ sung từ 004** (tính năng `004-nha-hang`, 2026-11-25; các mục trên giữ nguyên, hợp đồng chi tiết ở `specs/004-nha-hang/contracts/restaurant-api.md`):

- **Bật hoặc tạm ngưng nhận đơn (UC23.1):** `PUT /restaurants/me/operating-status` với thân `{ "status": "OPEN" }` hoặc `{ "status": "PAUSED" }`; `status` thiếu hoặc khác hai giá trị này trả `400 VALIDATION_ERROR`.
- **Thao tác lặp lại:** gửi đúng trạng thái đang có (đang `OPEN` mà gửi `OPEN`, đang `PAUSED` mà gửi `PAUSED`) vẫn thành công `200` và giữ nguyên.
- **`OPEN` chỉ khi quán `APPROVED`:** hồ sơ `PENDING` hoặc `REJECTED` gửi `OPEN` trả `409 RESTAURANT_STATE_INVALID` ("chỉ quán đã duyệt mới được nhận đơn"); `PAUSED` luôn hợp lệ.
- **Ảnh hưởng đến `version`:** bật hoặc tạm ngưng làm tăng `version` của hồ sơ khi trạng thái thật sự đổi; đặt đúng trạng thái đang có thì `version` không đổi. Vì vậy trang sửa thông tin (UC22) đang mở với `version` cũ nhận `409 STALE_VERSION` ở lần lưu kế tiếp và phải mở lại hồ sơ.

## UC24 – Quản lý thực đơn

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Chủ nhà hàng |
| Mô tả | Quản lý danh mục và món ăn; gửi món để Admin duyệt |
| Ưu tiên, service | Must; restaurant-service; Redis (xóa cache) |
| Tiền điều kiện | Merchant đã đăng nhập; quán của mình `APPROVED` |
| Hậu điều kiện | Món mới/sửa ở `PENDING` (ẩn với khách) hoặc đổi giá có hiệu lực ngay; cache thực đơn bị xóa |
| Quan hệ | «extend» UC24.1 Quản lý danh mục món; UC24.2 Thêm món mới; UC24.3 Sửa thông tin món; UC24.4 Xóa món; UC24.5 Tải lên giấy tờ của món (nhánh cấp 2 của UC24.2 và UC24.3) |

**Luồng chính:**
1. Merchant mở "Quản lý thực đơn".
2. restaurant-service trả danh mục và các món của quán kèm trạng thái từng món: "Chờ duyệt" (`PENDING`), "Đã duyệt" (`APPROVED`), "Bị từ chối" (`REJECTED`, kèm lý do), "Đã bị gỡ" (`REMOVED`); món xóa mềm không hiển thị.
3. Merchant chọn thao tác:
   - «extend» UC24.1 Quản lý danh mục món: thêm, đổi tên, sắp xếp **nhóm món do quán tự đặt** (Món chính, Đồ uống…; khác loại hình quán). Xóa danh mục chỉ đặt `category_id = NULL` cho các món thuộc nó.
   - «extend» UC24.2 Thêm món mới: tiếp tục từ bước 4.
   - «extend» UC24.3 Sửa thông tin món: sửa tên, mô tả, ảnh hoặc giấy tờ thì món về `PENDING` và **tạm ẩn**; chỉ đổi **giá** hoặc bật/tắt còn/hết món thì giữ `APPROVED` và hiển thị giá mới ngay.
   - «extend» UC24.4 Xóa món: **xóa mềm** (`deleted_at`), giữ bản ghi vì đơn cũ, đánh giá, Flash Sale còn tham chiếu.
4. Merchant nhập tên món, mô tả, giá (> 0), chọn danh mục, tải ảnh món.
5. «extend» UC24.5 Tải lên giấy tờ của món, **chỉ khi Merchant muốn bổ sung** (ví dụ giấy nguồn gốc nguyên liệu); không bắt buộc.
6. Merchant bấm "Gửi duyệt". restaurant-service kiểm tra tên không trống, giá lớn hơn 0, ảnh đúng định dạng, danh mục thuộc **chính quán** (khóa ngoại ghép).
7. restaurant-service lưu món `PENDING`. Món chưa hiển thị với khách và nằm trong hàng chờ của Admin (UC32).
8. Khi thay đổi làm đổi thực đơn đang hiển thị (sửa, xóa, đổi giá), restaurant-service xóa cache `restaurant:menu::{restaurantId}` để lần đọc sau nạp lại.
9. Hệ thống báo thành công và cập nhật danh sách món.

**Luồng thay thế / ngoại lệ:**
- 3a. Món `REMOVED`: không sửa, không gửi lại; muốn bán lại phải tạo món mới (QĐ3).
- 3b. Món `REJECTED`: Merchant sửa rồi gửi lại, món về `PENDING` (đây là hành vi của UC24.3). Lý do từ chối hiển thị bên cạnh.
- 6a. Dữ liệu sai: báo lỗi từng trường. 6b. Tệp sai định dạng/dung lượng: từ chối.
- E1. Lưu tệp lỗi: không tạo món nửa chừng.
- Sửa món đang đăng ký Flash Sale: món về `PENDING` không hủy đăng ký đã có (đăng ký đã duyệt vẫn chạy theo phiên); việc có chặn sửa hay không chưa được nêu trong tài liệu, xem lại khi viết plan cho UC27.

**Quy tắc:** món chỉ hiển thị khi `APPROVED`; giấy tờ món tùy chọn; đổi giá và còn/hết món không cần duyệt lại.
**Ghi chú kỹ thuật:** `dishes.search_text` do trigger điền; đánh giá và Flash Sale tham chiếu món qua `dish_id`. Món `PENDING` đã sửa không hiển thị: món chỉ thấy khi `APPROVED` nên phiên bản trước đó cũng ẩn trong lúc chờ duyệt lại.

---

## UC32 – Kiểm duyệt món ăn

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Quản trị viên |
| Mô tả | Duyệt, từ chối món chờ duyệt; gỡ món đã duyệt vi phạm |
| Ưu tiên, service | Must; restaurant-service; notification-service nhận sự kiện |
| Tiền điều kiện | Admin đã đăng nhập |
| Hậu điều kiện | Duyệt: `APPROVED` + `reviewed_by`, `reviewed_at`; Từ chối: `REJECTED` + lý do; Gỡ: `REMOVED` + lý do (trạng thái cuối) |
| Quan hệ | «include» UC32.1 Xem thông tin, giấy tờ món; «extend» UC32.2 Từ chối món ăn; «extend» UC32.3 Gỡ món vi phạm |

**Luồng chính:**
1. Admin mở "Kiểm duyệt món ăn".
2. restaurant-service trả danh sách món `PENDING`, món gửi sớm nhất xếp trước, gồm tên món, tên quán, thời điểm gửi, loại yêu cầu (món mới hoặc món sửa lại).
3. Admin chọn một món. «include» UC32.1 Xem thông tin, giấy tờ món: tên, mô tả, giá, ảnh, danh mục, thông tin quán, giấy tờ món nếu có.
4. Admin đối chiếu nội dung và hình ảnh với quy định, rồi bấm "Duyệt".
   - «extend» UC32.2 Từ chối món ăn: khi món không đạt, **bắt buộc nhập lý do**; restaurant-service chuyển `REJECTED` và phát `DishRejected` (`restaurant-events`).
   - «extend» UC32.3 Gỡ món vi phạm: áp dụng cho món **đã duyệt**, **bắt buộc nhập lý do**; món chuyển `REMOVED`, ẩn khỏi thực đơn. `REMOVED` là trạng thái cuối.
5. restaurant-service chuyển món `APPROVED`, ghi người duyệt và thời điểm, xóa cache thực đơn của quán.
6. restaurant-service ghi outbox và phát `DishApproved` lên `restaurant-events`.
7. notification-service nhận sự kiện và thông báo cho Chủ nhà hàng (`DISH_APPROVED`/`DISH_REJECTED`, UC11).
8. Món bắt đầu hiển thị với khách (UC03) và đủ điều kiện đăng ký Flash Sale (UC27). Hệ thống đưa món ra khỏi hàng chờ và hiển thị món tiếp theo.

**Luồng thay thế / ngoại lệ:**
- 4a. Hai Admin xử lý cùng món: cập nhật có điều kiện/`version`, người sau được báo "món đã được xử lý".
- UC32.3: gỡ món **không** tự hủy đăng ký Flash Sale của món đó; Admin gỡ thủ công bằng UC35.3. Tự động gỡ cần `DishRemoved`, là Could (ĐM-03). Thông báo cho Merchant khi món bị gỡ chưa có sự kiện (ĐM-03): Merchant thấy trạng thái "Đã bị gỡ" và lý do trong UC24.
- Món `PENDING` bị sửa lại sau khi gửi: Admin chỉ thấy bản mới nhất.

**Quy tắc:** món chỉ hiển thị khi Admin đã duyệt; giấy tờ món không bắt buộc; `REJECTED`/`REMOVED` bắt buộc lý do (`ck` ở DB).

---

## UC33 – Quản lý loại hình quán

| Mục | Nội dung |
| --- | --- |
| Tác nhân | Chính: Quản trị viên |
| Ưu tiên, service | Could; restaurant-service |

**Luồng chính (khi làm):** Admin mở danh sách 12 loại hình (đã nạp sẵn bằng `V2__seed_cuisine_types.sql`: tên, biểu tượng, thứ tự hiển thị); sửa tên/biểu tượng/thứ tự; restaurant-service lưu và xóa cache `cuisine-types::all`. Không xóa được loại hình đang có quán dùng (khóa ngoại `NO ACTION`). **Khi chưa làm UC33:** muốn đổi danh sách thì thêm migration `V3__…`.
