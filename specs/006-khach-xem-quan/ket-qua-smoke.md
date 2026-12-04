# Kết quả smoke 006-khach-xem-quan: chế độ máy host

Lệnh (2026-12-04, `api-gateway`, `identity-service`, `restaurant-service` chạy từ máy host bằng `mvnw spring-boot:run` với `-Duser.timezone=UTC`; hạ tầng bằng `docker compose up -d`):

```powershell
.\scripts\smoke-006.ps1 -IncludeRedisDown -MarkdownOut specs/006-khach-xem-quan/ket-qua-smoke.md
```

**Hai lượt được giữ làm bằng chứng:**

- **Lượt 5** (bảng ngay dưới): chạy kèm `-IncludeRedisDown`, sau khi sửa kỳ vọng ca `%ZZ` (sinh viên chọn hướng A). Đây là bằng chứng của **khối Redis dừng**.
- **Lượt 6** (mục "Lượt 6" ở cuối tệp, 2026-12-04, Phase 10): **lượt cuối**, chạy sau khi thêm T157 (SC-003 trên dữ liệu mẫu) và T158 (thêm loại đo SC-002). Không có `-IncludeRedisDown`. **Số đo SC-002 mới nhất ở lượt 6, chế độ máy host.**

Kết quả kiểm tay của T138 (script dọn) và T147 (quickstart) nằm giữa hai bảng. Kết quả chế độ Docker: `ket-qua-smoke-docker.md`.

## Lưu ý

- **Redis dev đã bị dừng khoảng 2 phút ngoài ý muốn** trong lượt 3. Lệnh `docker compose stop redis` ghi tiến trình ra stderr; PowerShell 5.1 coi đó là lỗi dừng script. Cờ "đã dừng Redis" lại được đặt sau lệnh dừng, nên khối `finally` không bật lại Redis. Đã bật lại tay bằng `docker compose start redis` và chờ `PONG`. Script đã sửa: hàm `Invoke-Compose` và đặt cờ trước khi dừng. Sau đó kiểm `docker ps`: `food-delivery-redis-1` `Up (healthy)`.
- Các lượt trước lượt 5 (dữ liệu thử của mọi lượt vẫn còn tới khi dọn ở T147):
  - Lượt 1 dừng giữa chừng vì lỗi script: biến `$after` trùng tham số `[scriptblock]$After` của `Test-Write`, đã đổi tên.
  - Lượt 2 phát hiện ảnh món mẫu trả `500 IMAGE_FILE_MISSING` ở chế độ host (ảnh mẫu nằm trong volume Docker). Script đổi ca này thành "không kiểm được" và thêm ca ảnh của món thử.
  - Lượt 3 hỏng ở khối Redis dừng, như ở lưu ý trên.
  - Lượt 4: 186 kịch bản, 185 đạt, 0 không đạt, 1 không kiểm được. Ca `%ZZ` khi đó có kỳ vọng lỏng ("không phải 5xx").
- **Ca `%ZZ` (mã hóa phần trăm sai):** Gateway trả `400`, thân rỗng, không có `Content-Type`. Đây là **phản hồi của tầng HTTP trước ứng dụng ở Gateway**, **KHÔNG theo định dạng lỗi chuẩn** của `specs/001-nen-tang-he-thong/contracts/gateway-http.md` mục 4. Chưa xác định lớp cụ thể. Gọi thẳng `restaurant-service` (cổng 8084) trả `500 INTERNAL_ERROR`; lỗi này có sẵn từ 004. Hạn chế đã biết, ghi ở `docs/tien-do-thiet-ke-csdl.md` mục 16.3 (g). Test đơn vị là bảo đảm chính.
- Ca "ảnh món mẫu công khai" không kiểm được ở chế độ host; kiểm lại ở chế độ Docker.

## Bảng kết quả lượt 5 (sinh bởi `-MarkdownOut`)

| Khối | Tổng | Đạt | Không đạt | Không kiểm được |
|------|------|-----|-----------|-----------------|
| Nền | 20 | 20 | 0 | 0 |
| Đọc | 44 | 43 | 0 | 1 |
| Ghi | 86 | 86 | 0 | 0 |
| Đệm | 7 | 7 | 0 | 0 |
| Bảo mật | 16 | 16 | 0 | 0 |
| Hiệu năng | 7 | 7 | 0 | 0 |
| Redis dừng | 8 | 8 | 0 | 0 |

**TỔNG KẾT: 188 kịch bản, 187 đạt, 0 không đạt, 1 không kiểm được; 200 giây**

Số đo:

- SC-002 danh sách quán: trung vị 0.025 giây, lớn nhất 0.044 giây (20 lượt, ngưỡng 1,0)
- SC-002 lọc loại hình: trung vị 0.025 giây, lớn nhất 0.059 giây (20 lượt, ngưỡng 1,0)
- SC-002 tìm món: trung vị 0.022 giây, lớn nhất 0.038 giây (20 lượt, ngưỡng 1,0)
- SC-002 chi tiết quán, trúng đệm: trung vị 0.018 giây, lớn nhất 0.027 giây (20 lượt, ngưỡng 1,0)
- SC-002 chi tiết quán, trượt đệm: trung vị 0.020 giây, lớn nhất 0.054 giây (20 lượt, ngưỡng 1,0)
- SC-002 thực đơn, trúng đệm: trung vị 0.018 giây, lớn nhất 0.039 giây (20 lượt, ngưỡng 1,0)
- SC-002 thực đơn, trượt đệm: trung vị 0.027 giây, lớn nhất 0.046 giây (20 lượt, ngưỡng 1,0)
- Redis dừng: danh sách 0.555 giây
- Redis dừng: chi tiết 0.596 giây
- Redis dừng: thực đơn 0.551 giây
- Redis dừng: tìm món 0.574 giây
- Redis dừng: ghi đổi giá gọi thẳng service 0.025 giây

Tài khoản thử đã tạo (giữ lại trong identity_db):

- smoke6129121.o1@example.com (MERCHANT, id 276, chu quan 1)
- smoke6129121.oa@example.com (MERCHANT, id 277, chu quan se duoc duyet)
- smoke6129121.or@example.com (MERCHANT, id 278, chu quan se bi tu choi)
- smoke6129121.c1@example.com (CUSTOMER, id 279, khach hang)

Mã quán thử trong restaurant_db: 168, 169, 170.

| Khối | Kịch bản | Mong đợi | Thực tế | Kết quả |
|------|----------|----------|---------|---------|
| Nền | Nền: flyway_schema_history của restaurant_db | 1,2,3 | 1,2,3 | đạt |
| Nền | Nền: Redis trả PONG | PONG | PONG | đạt |
| Nền | Nền: 10 quán mẫu đang mở và "Tiệm Bánh Hạt Dẻ" có trong danh sách công khai (theo tên) | đủ 11 tên | 11 tên | đạt |
| Nền | Đăng ký chu quan 1 (merchant) | 201, roles=[MERCHANT] | 201 | đạt |
| Nền | Đăng nhập chu quan 1 | 200, roles=[MERCHANT], có accessToken | 200 | đạt |
| Nền | Đăng ký chu quan se duoc duyet (merchant) | 201, roles=[MERCHANT] | 201 | đạt |
| Nền | Đăng nhập chu quan se duoc duyet | 200, roles=[MERCHANT], có accessToken | 200 | đạt |
| Nền | Đăng ký chu quan se bi tu choi (merchant) | 201, roles=[MERCHANT] | 201 | đạt |
| Nền | Đăng nhập chu quan se bi tu choi | 200, roles=[MERCHANT], có accessToken | 200 | đạt |
| Nền | Đăng ký khach hang (customer) | 201, roles=[CUSTOMER] | 201 | đạt |
| Nền | Đăng nhập khach hang | 200, roles=[CUSTOMER], có accessToken | 200 | đạt |
| Nền | Đăng nhập Admin có sẵn | 200, roles=[ADMIN], có accessToken | 200 | đạt |
| Nền | Nền: chủ quán 1 nộp hồ sơ | 201, PENDING | 201 | đạt |
| Nền | Nền: Admin duyệt giấy BUSINESS_LICENSE của quán 168 | 200, APPROVED | 200 | đạt |
| Nền | Nền: Admin duyệt giấy FOOD_SAFETY_CERTIFICATE của quán 168 | 200, APPROVED | 200 | đạt |
| Nền | Nền: Admin duyệt quán 1 | 200, APPROVED | 200 | đạt |
| Nền | Nền: quán sẽ được duyệt ở W16 nộp hồ sơ | 201, PENDING | 201 | đạt |
| Nền | Nền: Admin duyệt giấy BUSINESS_LICENSE của quán 169 | 200, APPROVED | 200 | đạt |
| Nền | Nền: Admin duyệt giấy FOOD_SAFETY_CERTIFICATE của quán 169 | 200, APPROVED | 200 | đạt |
| Nền | Nền: quán sẽ bị từ chối ở W17 nộp hồ sơ | 201, PENDING | 201 | đạt |
| Đọc | Story 1: duyệt mọi trang (size=5) không lỗi | mọi trang 200 | 19 quán;  | đạt |
| Đọc | Story 1: đủ 10 quán mẫu đang mở và quán tạm ngưng theo tên | không thiếu quán nào | thiếu:  | đạt |
| Đọc | Story 1: quán chờ duyệt "Hải Sản Biển Xanh" và quán thử chờ duyệt không có trong danh sách | không có |  | đạt |
| Đọc | Story 1: quán OPEN đứng trước mọi quán PAUSED | chỉ số quán PAUSED đầu tiên lớn hơn chỉ số OPEN cuối | PAUSED đầu 13, OPEN cuối 12 | đạt |
| Đọc | Story 1: "Tiệm Bánh Hạt Dẻ" là PAUSED | PAUSED | PAUSED | đạt |
| Đọc | Story 1: size=5&page=2 | 200, tối đa 5 quán, đúng page và size | 200 | đạt |
| Đọc | Story 1: trang vượt dữ liệu (page=9999) | 200, content rỗng | 200 | đạt |
| Đọc | Story 1: size=101 | 400 VALIDATION_ERROR, lỗi tại size | 400 VALIDATION_ERROR, lỗi tại size | đạt |
| Đọc | Story 1: trang đầu không lộ trường nội bộ (số điện thoại, đường ảnh, ...) | không có trường nội bộ | 0 vi phạm:  | đạt |
| Đọc | Story 2: chi tiết "Phở Bát Đá Ông Tư" | 200, đủ trường, có loại hình | 200 | đạt |
| Đọc | Story 2: chi tiết không lộ số điện thoại hay trường nội bộ | không có trường nội bộ | 0 vi phạm:  | đạt |
| Đọc | Story 2: thực đơn "Phở Bát Đá Ông Tư" | 200, 10 món, đúng 2 món available=false | 200 | đạt |
| Đọc | Story 2: thực đơn không lộ trường nội bộ (description của món là ngoại lệ) | không có trường nội bộ | 0 vi phạm:  | đạt |
| Đọc | Story 2: thực đơn "Trà Sữa Mây Chiều": món không danh mục ở nhóm cuối | 200, nhóm cuối id null, name null | 200 | đạt |
| Đọc | Story 2: thực đơn "Chay An Nhiên" (mọi món chờ duyệt) | 200, categories rỗng | 200 | đạt |
| Đọc | Story 2: chi tiết quán chờ duyệt | 404 RESTAURANT_NOT_FOUND | 404 RESTAURANT_NOT_FOUND | đạt |
| Đọc | Story 2: thực đơn quán chờ duyệt | 404 RESTAURANT_NOT_FOUND | 404 RESTAURANT_NOT_FOUND | đạt |
| Đọc | Story 2: mã 999999 | 404 RESTAURANT_NOT_FOUND | 404 RESTAURANT_NOT_FOUND | đạt |
| Đọc | Story 2: mã "abc" không token | 401 (không khớp mẫu công khai) | 401 | đạt |
| Đọc | Story 2: ảnh món mẫu công khai | 200, ảnh | không kiểm được: kho ảnh của service đang chạy không chứa ảnh dữ liệu mẫu (500 IMAGE_FILE_MISSING); ảnh món thử được kiểm ở khối Ghi | không kiểm được |
| Đọc | Story 3: cuisine=mon-chay gồm quán có loại phụ | "Cơm Niêu Hương Sen" và "Chay An Nhiên" | Cơm Niêu Hương Sen; Chay An Nhiên | đạt |
| Đọc | Story 3: cuisine=khong-co | 400 VALIDATION_ERROR, lỗi tại cuisine | 400 VALIDATION_ERROR, lỗi tại cuisine | đạt |
| Đọc | Story 3: hai giá trị cuisine | 400 VALIDATION_ERROR, lỗi tại cuisine | 400 VALIDATION_ERROR, lỗi tại cuisine | đạt |
| Đọc | Story 3: /cuisine-types (đã đệm) giữ nguyên hình dạng 004 | 200, 12 loại | 200 | đạt |
| Đọc | Story 4: "bún bò", "bun bo", "BUN BO" cùng tập món | bằng nhau và không rỗng | 1, 1, 1 món | đạt |
| Đọc | Story 4: kết quả có "Bún bò Huế giò heo" | có | Bún bò Huế giò heo | đạt |
| Đọc | Story 4: "bun hue" không khớp "Bún bò Huế giò heo" | không có món đó |  | đạt |
| Đọc | Story 4: q=a (1 ký tự) | 400 VALIDATION_ERROR, lỗi tại q | 400 VALIDATION_ERROR, lỗi tại q | đạt |
| Đọc | Story 4: đường món không có q | 400 VALIDATION_ERROR, lỗi tại q | 400 VALIDATION_ERROR, lỗi tại q | đạt |
| Đọc | Story 4: tìm quán "pho" gồm "Phở Bát Đá Ông Tư" | có | Phở Bát Đá Ông Tư | đạt |
| Đọc | Story 4: món trong kết quả có đủ trường theo hợp đồng | 200, id, name, price, available, restaurant{id,name,operatingStatus,deliveryFee} | 200 | đạt |
| Đọc | Story 4: kết quả tìm món không lộ trường nội bộ | không có trường nội bộ | 0 vi phạm:  | đạt |
| Đọc | Story 5: maxPrice=20000 trả đúng tập quán mẫu có món giá ≤ 20000 (tính từ thực đơn) | 7 quán: Bánh Mì Cô Hai Lúa; Cơm Niêu Hương Sen; Gà Rán Mắm Tỏi Cậu Út; Lẩu Nướng Bếp Than Hoa; Phở Bát Đá Ông Tư; Trà Sữa Mây Chiều; Trạm Ăn Vặt Hẻm 12 | 7 quán: Bánh Mì Cô Hai Lúa; Cơm Niêu Hương Sen; Gà Rán Mắm Tỏi Cậu Út; Lẩu Nướng Bếp Than Hoa; Phở Bát Đá Ông Tư; Trà Sữa Mây Chiều; Trạm Ăn Vặt Hẻm 12 | đạt |
| Đọc | Story 5: minPrice=5&maxPrice=1 (khoảng ngược) | 400 VALIDATION_ERROR, lỗi tại maxPrice | 400 VALIDATION_ERROR, lỗi tại maxPrice | đạt |
| Đọc | Ký tự lạ: GET /restaurants?q=%00 (chỉ ký tự U+0000 sau giải mã) | 200, như không có q (totalElements bằng danh sách đầy đủ) | mã 200; totalElements 19 so với 19; thân: {"content":[{"id":144,"name":"Cơm Niêu Hương Sen","cuisines":[{"id":1,"name":"Cơm","slug":"com","icon":"/icons/cuisine/com.svg","position":1},{"id":10,"name":"Món chay","slug":"mon-chay","icon":"/icons/cuisine/mon-chay.svg","position":2}],"ratingAvg":0.00,"ratingCount":0,"deliveryFee":15000,"operati | đạt |
| Đọc | Ký tự lạ: GET /restaurants?q=%ZZ&size=1 (mã hóa phần trăm sai) | Gateway trả 400, thân rỗng, không có Content-Type; không phải 5xx (tầng HTTP trước ứng dụng ở Gateway, không theo định dạng lỗi chuẩn) | mã 400; Content-Type (không có); độ dài thân 0 | đạt |
| Đọc | Ký tự lạ: GET /dishes?q=%ZZ (mã hóa phần trăm sai) | Gateway trả 400, thân rỗng, không có Content-Type; không phải 5xx (tầng HTTP trước ứng dụng ở Gateway, không theo định dạng lỗi chuẩn) | mã 400; Content-Type (không có); độ dài thân 0 | đạt |
| Đọc | Ký tự lạ: GET /restaurants?cuisine=%ZZ (mã hóa phần trăm sai) | Gateway trả 400, thân rỗng, không có Content-Type; không phải 5xx (tầng HTTP trước ứng dụng ở Gateway, không theo định dạng lỗi chuẩn) | mã 400; Content-Type (không có); độ dài thân 0 | đạt |
| Đọc | Ký tự lạ: GET /dishes?q=%00 | 400 VALIDATION_ERROR tại q (từ khóa rỗng) | mã 400; code VALIDATION_ERROR; lỗi tại q; thân: {"code":"VALIDATION_ERROR","message":"Dữ liệu không hợp lệ","timestamp":"2026-12-04T05:10:48.216989600Z","traceId":"62ab5d3f-c1b1-4424-b246-6a87f0e1db5f","errors":[{"field":"q","message":"Từ khóa là bắt buộc"}]} | đạt |
| Đọc | Ký tự lạ: GET /restaurants?cuisine=%00 | 400 VALIDATION_ERROR tại cuisine | mã 400; code VALIDATION_ERROR; lỗi tại cuisine; thân: {"code":"VALIDATION_ERROR","message":"Dữ liệu không hợp lệ","timestamp":"2026-12-04T05:10:48.468443500Z","traceId":"bdeff6fe-8114-4ef9-8ba4-8a5f7db53b43","errors":[{"field":"cuisine","message":"Loại hình không tồn tại hoặc đã ngừng dùng"}]} | đạt |
| Đọc | Giá hợp lệ: GET /restaurants?minPrice=10000&maxPrice=50000 | 200, mọi quán là tập con của danh sách đầy đủ | mã 200; 10 quán | đạt |
| Đọc | Giá sai: GET /restaurants?minPrice=-1 | 400 VALIDATION_ERROR tại minPrice | mã 400; code VALIDATION_ERROR; lỗi tại minPrice; thân: {"code":"VALIDATION_ERROR","message":"Dữ liệu không hợp lệ","timestamp":"2026-12-04T05:10:49.000807Z","traceId":"a386a84b-0a45-4321-8f34-6ebbef0951e8","errors":[{"field":"minPrice","message":"Giá thấp nhất phải là số nguyên từ 0, tối đa 18 chữ số"}]} | đạt |
| Đọc | Giá sai: GET /restaurants?minPrice=5&maxPrice=1 (khoảng ngược) | 400 VALIDATION_ERROR tại maxPrice | mã 400; code VALIDATION_ERROR; lỗi tại maxPrice; thân: {"code":"VALIDATION_ERROR","message":"Dữ liệu không hợp lệ","timestamp":"2026-12-04T05:10:49.226029600Z","traceId":"77742254-81d7-43b5-a5c2-217d64d4f62f","errors":[{"field":"maxPrice","message":"Giá cao nhất không được nhỏ hơn giá thấp nhất"}]} | đạt |
| Đọc | Gom lỗi: q, cuisine, minPrice, maxPrice, page, size cùng sai | 400, đúng 6 lỗi theo thứ tự q, cuisine, minPrice, maxPrice, page, size | mã 400; lỗi tại q,cuisine,minPrice,maxPrice,page,size | đạt |
| Ghi | W01: nạp đệm chi tiết và thực đơn | cả hai khóa có trong Redis | chi tiết: True, thực đơn: True | đạt |
| Ghi | W01: thêm món (chờ duyệt) | 201 | 201 | đạt |
| Ghi | W01: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W01: số thế hệ tăng đúng 1 | 18 | 18 (trước 17) | đạt |
| Ghi | W01: đọc lại ngay thấy thay đổi (thực đơn chưa có món chờ duyệt) | thực đơn chưa có món chờ duyệt | chi tiết 200, thực đơn 200 | đạt |
| Ghi | W02: nạp đệm chi tiết và thực đơn | cả hai khóa có trong Redis | chi tiết: True, thực đơn: True | đạt |
| Ghi | W02: sửa tên món đã duyệt | 200 | 200 | đạt |
| Ghi | W02: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W02: số thế hệ tăng đúng 1 | 19 | 19 (trước 18) | đạt |
| Ghi | W02: đọc lại ngay thấy thay đổi (món biến khỏi thực đơn (chờ duyệt lại)) | món biến khỏi thực đơn (chờ duyệt lại) | chi tiết 200, thực đơn 200 | đạt |
| Ghi | W03: nạp đệm chi tiết và thực đơn | cả hai khóa có trong Redis | chi tiết: True, thực đơn: True | đạt |
| Ghi | W03: đổi danh mục món | 200 | 200 | đạt |
| Ghi | W03: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W03: số thế hệ tăng đúng 1 | 20 | 20 (trước 19) | đạt |
| Ghi | W03: đọc lại ngay thấy thay đổi (món ở nhóm mới) | món ở nhóm mới | chi tiết 200, thực đơn 200 | đạt |
| Ghi | W04: nạp đệm chi tiết và thực đơn | cả hai khóa có trong Redis | chi tiết: True, thực đơn: True | đạt |
| Ghi | W04: đổi giá món | 200 | 200 | đạt |
| Ghi | W04: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W04: số thế hệ tăng đúng 1 | 21 | 21 (trước 20) | đạt |
| Ghi | W04: đọc lại ngay thấy thay đổi (giá mới 61000) | giá mới 61000 | chi tiết 200, thực đơn 200 | đạt |
| Ghi | W05: nạp đệm chi tiết và thực đơn | cả hai khóa có trong Redis | chi tiết: True, thực đơn: True | đạt |
| Ghi | W05: đánh dấu hết món | 200 | 200 | đạt |
| Ghi | W05: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W05: số thế hệ tăng đúng 1 | 22 | 22 (trước 21) | đạt |
| Ghi | W05: đọc lại ngay thấy thay đổi (món available=false) | món available=false | chi tiết 200, thực đơn 200 | đạt |
| Ghi | W06: nạp đệm chi tiết và thực đơn | cả hai khóa có trong Redis | chi tiết: True, thực đơn: True | đạt |
| Ghi | W06: xóa món | 204 | 204 | đạt |
| Ghi | W06: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W06: số thế hệ tăng đúng 1 | 23 | 23 (trước 22) | đạt |
| Ghi | W06: đọc lại ngay thấy thay đổi (món biến mất) | món biến mất | chi tiết 200, thực đơn 200 | đạt |
| Ghi | W07: nạp đệm chi tiết và thực đơn | cả hai khóa có trong Redis | chi tiết: True, thực đơn: True | đạt |
| Ghi | W07: tạo danh mục | 201 | 201 | đạt |
| Ghi | W07: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W07: số thế hệ tăng đúng 1 | 24 | 24 (trước 23) | đạt |
| Ghi | W07: đọc lại ngay thấy thay đổi (thực đơn đọc được (danh mục rỗng bị ẩn)) | thực đơn đọc được (danh mục rỗng bị ẩn) | chi tiết 200, thực đơn 200 | đạt |
| Ghi | W08: nạp đệm chi tiết và thực đơn | cả hai khóa có trong Redis | chi tiết: True, thực đơn: True | đạt |
| Ghi | W08: đổi tên danh mục | 200 | 200 | đạt |
| Ghi | W08: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W08: số thế hệ tăng đúng 1 | 26 | 26 (trước 25) | đạt |
| Ghi | W08: đọc lại ngay thấy thay đổi (tên nhóm mới) | tên nhóm mới | chi tiết 200, thực đơn 200 | đạt |
| Ghi | W09: nạp đệm chi tiết và thực đơn | cả hai khóa có trong Redis | chi tiết: True, thực đơn: True | đạt |
| Ghi | W09: sắp xếp lại danh mục | 200 | 200 | đạt |
| Ghi | W09: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W09: số thế hệ tăng đúng 1 | 27 | 27 (trước 26) | đạt |
| Ghi | W09: đọc lại ngay thấy thay đổi (thứ tự nhóm theo thứ tự mới) | thứ tự nhóm theo thứ tự mới | chi tiết 200, thực đơn 200 | đạt |
| Ghi | W10: nạp đệm chi tiết và thực đơn | cả hai khóa có trong Redis | chi tiết: True, thực đơn: True | đạt |
| Ghi | W10: xóa danh mục đang có món | 204 | 204 | đạt |
| Ghi | W10: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W10: số thế hệ tăng đúng 1 | 28 | 28 (trước 27) | đạt |
| Ghi | W10: đọc lại ngay thấy thay đổi (món sang nhóm không tên) | món sang nhóm không tên | chi tiết 200, thực đơn 200 | đạt |
| Ghi | W11: nạp đệm chi tiết và thực đơn | cả hai khóa có trong Redis | chi tiết: True, thực đơn: True | đạt |
| Ghi | W11: sửa thông tin quán | 200 | 200 | đạt |
| Ghi | W11: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W11: số thế hệ tăng đúng 1 | 29 | 29 (trước 28) | đạt |
| Ghi | W11: đọc lại ngay thấy thay đổi (tên và địa chỉ mới) | tên và địa chỉ mới | chi tiết 200, thực đơn 200 | đạt |
| Ghi | W12: nạp đệm chi tiết và thực đơn | cả hai khóa có trong Redis | chi tiết: True, thực đơn: True | đạt |
| Ghi | W12: bật nhận đơn | 200 | 200 | đạt |
| Ghi | W12: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W12: số thế hệ tăng đúng 1 | 30 | 30 (trước 29) | đạt |
| Ghi | W12: đọc lại ngay thấy thay đổi (operatingStatus OPEN) | operatingStatus OPEN | chi tiết 200, thực đơn 200 | đạt |
| Ghi | W13: nạp đệm chi tiết và thực đơn | cả hai khóa có trong Redis | chi tiết: True, thực đơn: True | đạt |
| Ghi | W13: Admin duyệt món | 200 | 200 | đạt |
| Ghi | W13: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W13: số thế hệ tăng đúng 1 | 31 | 31 (trước 30) | đạt |
| Ghi | W13: đọc lại ngay thấy thay đổi (món xuất hiện) | món xuất hiện | chi tiết 200, thực đơn 200 | đạt |
| Ghi | Ghi: ảnh công khai của món thử vừa được duyệt (theo mã món, phản hồi thực đơn không có đường ảnh) | 200, ảnh | 200 | đạt |
| Ghi | W14: nạp đệm chi tiết và thực đơn | cả hai khóa có trong Redis | chi tiết: True, thực đơn: True | đạt |
| Ghi | W14: Admin từ chối món | 200 | 200 | đạt |
| Ghi | W14: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W14: số thế hệ tăng đúng 1 | 32 | 32 (trước 31) | đạt |
| Ghi | W14: đọc lại ngay thấy thay đổi (món không xuất hiện) | món không xuất hiện | chi tiết 200, thực đơn 200 | đạt |
| Ghi | W15: nạp đệm chi tiết và thực đơn | cả hai khóa có trong Redis | chi tiết: True, thực đơn: True | đạt |
| Ghi | W15: Admin gỡ món | 200 | 200 | đạt |
| Ghi | W15: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W15: số thế hệ tăng đúng 1 | 33 | 33 (trước 32) | đạt |
| Ghi | W15: đọc lại ngay thấy thay đổi (món biến mất) | món biến mất | chi tiết 200, thực đơn 200 | đạt |
| Ghi | W16: quán chờ duyệt trả 404 trước khi duyệt | 404 RESTAURANT_NOT_FOUND | 404 RESTAURANT_NOT_FOUND | đạt |
| Ghi | W16: Admin duyệt quán | 200 | 200 | đạt |
| Ghi | W16: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W16: số thế hệ tăng đúng 1 | 1 | 1 (trước 0) | đạt |
| Ghi | W16: đọc lại ngay thấy thay đổi (quán từ 404 thành thấy được) | quán từ 404 thành thấy được | chi tiết 200, thực đơn 200 | đạt |
| Ghi | W17: quán chờ duyệt trả 404 trước khi từ chối | 404 RESTAURANT_NOT_FOUND | 404 RESTAURANT_NOT_FOUND | đạt |
| Ghi | W17: Admin từ chối quán | 200 | 200 | đạt |
| Ghi | W17: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W17: số thế hệ tăng đúng 1 | 1 | 1 (trước 0) | đạt |
| Ghi | W17: đọc lại ngay thấy thay đổi (vẫn 404) | vẫn 404 | chi tiết 404, thực đơn 404 | đạt |
| Đệm | Đệm: sau khi đọc, đúng các khóa chi tiết, thực đơn, số thế hệ của quán | restaurant:detail::168, restaurant:gen::168, restaurant:menu::168 | restaurant:detail::168, restaurant:gen::168, restaurant:menu::168 | đạt |
| Đệm | Đệm: thời gian sống chi tiết và thực đơn | trong khoảng 1 đến 600 giây | chi tiết 599, thực đơn 599 | đạt |
| Đệm | Đệm: số thế hệ không có thời gian sống | -1 | -1 | đạt |
| Đệm | Đệm: giá trị là phong bì {"v":1,"data":...} | bắt đầu bằng {"v":1,"data": | {"v":1,"data":{"id":168,"name":"Quan Smo | đạt |
| Đệm | Đệm: bản hỏng bị thay bằng bản đúng và vẫn trả 200 cùng nội dung | 200, nội dung như trước, khóa là phong bì | mã 200; khóa: {"v":1,"data": | đạt |
| Đệm | Đệm: "không tìm thấy" (mã lạ, quán bị từ chối) không tạo khóa | số khóa restaurant:* không đổi (31) | 31 | đạt |
| Đệm | Đệm: danh sách loại hình có khóa cuisine-types::all, TTL không quá 86400 giây | 1 khóa, TTL trong (0, 86400] | TTL 84920 | đạt |
| Bảo mật | Bảo mật: token sai trên đường công khai bị bỏ qua | 200, cùng nội dung như không token | 200 | đạt |
| Bảo mật | Bảo mật: header X-User-Id, X-User-Roles giả bị bỏ qua | 200, cùng nội dung như không token | 200 | đạt |
| Bảo mật | Bảo mật: /restaurants/me không token | 401 | 401 | đạt |
| Bảo mật | Bảo mật: /restaurants/me với header giả, không token | 401 | 401 | đạt |
| Bảo mật | Bảo mật: /restaurants/me với token khách hàng | 403 | 403 | đạt |
| Bảo mật | Bảo mật: /restaurants/me/menu không token | 401 | 401 | đạt |
| Bảo mật | Bảo mật: /restaurants/abc không khớp mẫu công khai, không token | 401 | 401 | đạt |
| Bảo mật | Bảo mật: /restaurants/1a không khớp mẫu công khai, không token | 401 | 401 | đạt |
| Bảo mật | Bảo mật: /restaurants/-1 không khớp mẫu công khai, không token | 401 | 401 | đạt |
| Bảo mật | Bảo mật: /restaurants/168/x không khớp mẫu công khai, không token | 401 | 401 | đạt |
| Bảo mật | Bảo mật: /restaurants/168/menu/x không khớp mẫu công khai, không token | 401 | 401 | đạt |
| Bảo mật | Bảo mật: mã có số 0 đầu (007) | 200, cùng quán (khớp mẫu công khai, không 401) | 200 | đạt |
| Bảo mật | Bảo mật: POST /restaurants/168 (đường công khai chỉ có GET) | 405 METHOD_NOT_ALLOWED | 405 METHOD_NOT_ALLOWED | đạt |
| Bảo mật | Bảo mật: POST /restaurants (đường công khai chỉ có GET) | 405 METHOD_NOT_ALLOWED | 405 METHOD_NOT_ALLOWED | đạt |
| Bảo mật | Bảo mật: POST /dishes?q=pho (đường công khai chỉ có GET) | 405 METHOD_NOT_ALLOWED | 405 METHOD_NOT_ALLOWED | đạt |
| Bảo mật | Bảo mật: đường công khai có header giới hạn tần suất | có X-RateLimit-Remaining | 19 | đạt |
| Hiệu năng | Hiệu năng: danh sách quán | mọi lượt 200 và lớn nhất dưới 1,0 giây | lớn nhất 0.044 giây, trung vị 0.025, lượt lỗi 0 | đạt |
| Hiệu năng | Hiệu năng: lọc loại hình | mọi lượt 200 và lớn nhất dưới 1,0 giây | lớn nhất 0.059 giây, trung vị 0.025, lượt lỗi 0 | đạt |
| Hiệu năng | Hiệu năng: tìm món | mọi lượt 200 và lớn nhất dưới 1,0 giây | lớn nhất 0.038 giây, trung vị 0.022, lượt lỗi 0 | đạt |
| Hiệu năng | Hiệu năng: chi tiết quán, trúng đệm | mọi lượt 200 và lớn nhất dưới 1,0 giây | lớn nhất 0.027 giây, trung vị 0.018, lượt lỗi 0 | đạt |
| Hiệu năng | Hiệu năng: chi tiết quán, trượt đệm | mọi lượt 200 và lớn nhất dưới 1,0 giây | lớn nhất 0.054 giây, trung vị 0.020, lượt lỗi 0 | đạt |
| Hiệu năng | Hiệu năng: thực đơn, trúng đệm | mọi lượt 200 và lớn nhất dưới 1,0 giây | lớn nhất 0.039 giây, trung vị 0.018, lượt lỗi 0 | đạt |
| Hiệu năng | Hiệu năng: thực đơn, trượt đệm | mọi lượt 200 và lớn nhất dưới 1,0 giây | lớn nhất 0.046 giây, trung vị 0.027, lượt lỗi 0 | đạt |
| Redis dừng | Redis dừng: danh sách quán qua Gateway | 200 | 200 | đạt |
| Redis dừng | Redis dừng: chi tiết quán qua Gateway (đọc database, chậm thêm) | 200, đúng quán | 200 | đạt |
| Redis dừng | Redis dừng: thực đơn qua Gateway | 200 | 200 | đạt |
| Redis dừng | Redis dừng: tìm món qua Gateway | 200 | 200 | đạt |
| Redis dừng | Redis dừng: đường cần đăng nhập qua Gateway | 503 | 503 | đạt |
| Redis dừng | Redis dừng: ghi (đổi giá) gọi thẳng restaurant-service vẫn thành công | 200, giá 62000 | 200 | đạt |
| Redis dừng | Redis dừng: bật lại Redis và chờ trả lời PONG | PONG trong 90 giây | PONG | đạt |
| Redis dừng | Redis bật lại: đường cần đăng nhập qua Gateway trở lại | 200 | 200 | đạt |

## Kiểm tay T138: `scripts/clean-test-data.ps1` (SC-007, Story 6 kịch bản 12)

Ngày 2026-12-04, sau lượt 5. Hạ tầng Docker dev và ba service ở máy host đang chạy.

**Bước 1: đặt khóa thử trong Redis dev** (`docker exec food-delivery-redis-1 redis-cli SET ...`):

| Khóa thử | Mong đợi sau `-Apply` |
|----------|-----------------------|
| `restaurant:detail::990138` | bị xóa |
| `restaurant:menu::990138` | bị xóa |
| `restaurant:gen::990138` | giữ |
| `auth:t138:thu` | giữ |
| `request_rate_limiter.{t138-thu}.tokens` | giữ |

**Bước 2: xem thử** (`.\scripts\clean-test-data.ps1`, không ghi gì), mã thoát 0:

- Tài khoản: xóa 20 (`smoke6*@example.com`, mã 260 đến 279, của 5 lượt smoke), giữ 16 (Admin seed, 3 tài khoản cũ, 12 `mau.quan*`).
- Quán: xóa 15 ("Quan Smoke6 ...", mã 156 đến 170: 9 `APPROVED`, 6 `REJECTED`), giữ 12 quán mẫu (mã 144 đến 155).
- Dữ liệu đi kèm sẽ xóa:
  - `identity_db`: `refresh_tokens` 72, `user_roles` 20, `outbox_events` 20.
  - `restaurant_db`: `dishes` 45, `menu_categories` 10, `restaurant_documents` 30, `restaurant_cuisines` 30, `outbox_events` 53 (38 Dish, 15 Restaurant).
- Tệp: xóa 75 tệp ở host (30 giấy tờ, 45 ảnh món), 0 tệp ở volume; 0 tệp mồ côi.
- Khóa đệm: "Khóa đệm Redis SẼ XÓA: 19 (restaurant:detail=4, restaurant:menu=14, cuisine-types=1); giữ nguyên restaurant:gen::*, auth:*, request_rate_limiter.*."
  - `restaurant:detail::*` (4): 145, 168, 169, 990138.
  - `restaurant:menu::*` (14): 144 đến 154, 168, 169, 990138.
  - `cuisine-types::all` (1).
  - Giữ: `restaurant:gen::*` 16 khóa (156 đến 170 và 990138); `auth:*` 1 khóa (`auth:t138:thu`); `request_rate_limiter.*` 1 khóa (khóa thử).
- Lần xem thử trước đó, với `-RedisContainer khong-co-container` (tên sai): in cảnh báo vàng, không dừng script, mã thoát 0.

**Bước 3: `-Apply`** (sinh viên cho phép 2026-12-04; `.\scripts\clean-test-data.ps1 -Apply`), mã thoát 0:

- Sao lưu trước khi xóa, qua kiểm `pg_restore --list`: `data/backup/identity_db-20261204-121610.dump` (120 mục), `data/backup/restaurant_db-20261204-121610.dump` (232 mục). Thư mục `data/` bị `.gitignore`.
- `identity_db` trước → sau: `users` 36 → 16, `user_roles` 36 → 16, `refresh_tokens` 322 → 250, `outbox_events` 35 → 15.
- `restaurant_db` trước → sau: `restaurants` 27 → 12, `restaurant_cuisines` 45 → 15, `restaurant_documents` 54 → 24, `menu_categories` 43 → 33, `dishes` 161 → 116, `outbox_events` 166 → 113.
- Tệp: giấy tờ host 30 → 0, ảnh host 45 → 0; volume giấy tờ 24 → 24, volume ảnh 116 → 116 (dữ liệu mẫu, không đụng).
- Script in: "Khóa đệm Redis: đã xóa 19 khóa (restaurant:detail=4, restaurant:menu=14, cuisine-types=1); giữ nguyên restaurant:gen::*, auth:*, request_rate_limiter.*."

**Bước 4: kiểm sau `-Apply`:**

| Kiểm | Mong đợi | Thực tế | Kết quả |
|------|----------|---------|---------|
| `restaurant:detail::990138`, `restaurant:menu::990138` | bị xóa | không còn (`EXISTS` 0) | đạt |
| `cuisine-types::all` | bị xóa | không còn | đạt |
| Tổng `restaurant:detail::*`, `restaurant:menu::*` | 0 | 0, 0 | đạt |
| `restaurant:gen::990138` và mọi `restaurant:gen::*` | giữ | còn; 16 khóa như trước | đạt |
| `auth:t138:thu` (mọi `auth:*`) | giữ | còn; 1 khóa như trước | đạt |
| `request_rate_limiter.{t138-thu}.tokens` (mọi `request_rate_limiter.*`) | giữ | còn; 1 khóa như trước | đạt |
| Quán thử đã dọn 156, 165, 168, 169, 170: chi tiết và thực đơn qua Gateway | `404` | `404`, `404` | đạt |
| Danh sách công khai | không còn quán "Smoke6" | 11 quán, 0 quán "Smoke6" | đạt |

**Bước 5: Redis không nối được khi `-Apply`** (`.\scripts\clean-test-data.ps1 -Apply -RedisContainer khong-co-container`, lúc này database không còn gì để xóa): in cảnh báo vàng "CẢNH BÁO: không nối được Redis (khong-co-container); bỏ qua khóa đệm. ... Mã thoát không đổi.", rồi "Không có gì để xóa."; **mã thoát 0**. Đạt.

**Bước 6:** xóa tay đúng ba khóa thử còn lại (`restaurant:gen::990138`, `auth:t138:thu`, `request_rate_limiter.{t138-thu}.tokens`) bằng `redis-cli DEL`. Không đụng khóa khác.

## Kiểm tay T147: `quickstart.md` mục 3 và 5

Ngày 2026-12-04, **chế độ Docker** (sau T146; `api-gateway`, `identity-service`, `restaurant-service` trong container). Lệnh của quickstart chạy bằng một script phụ ngoài kho mã: `Get-Pub` của quickstart, `curl.exe`, `docker compose exec -T redis redis-cli`. Story 6 dùng chủ quán thử mới `smoke6qs828011.o1@example.com`, quán thử 174, đi qua đúng các đường API của 004 và 005.

**Trước mục 3: dọn theo quickstart mục 1** (sinh viên đã cho phép dọn dữ liệu smoke của lượt Docker và quickstart). Xem thử chỉ có dữ liệu thử của lượt Docker: 4 tài khoản `smoke6633374.*` (mã 280 đến 283), 3 quán (mã 171 đến 173), 15 tệp trong volume, 17 khóa đệm. `-Apply`: mã thoát 0, sao lưu `data/backup/*-20261204-122627.dump`, volume ảnh 125 → 116, volume giấy tờ 30 → 24.

**Mục 3.** Lần chạy đầu: Story 1 đến 5 đạt; Story 6 trượt vì lỗi của script phụ (số điện thoại 9 chữ số nên đăng ký trả `400`), không do mã. Cũng ở lần đó, `GET cuisine-types::all` rỗng vì lần dọn vừa xóa khóa. Bảng dưới là lần chạy thứ hai, sau khi sửa script phụ:

| Story | Lệnh | Mong đợi (quickstart) | Thực tế | Kết quả |
|-------|------|------------------------|---------|---------|
| 1 | `Get-Pub '/restaurants'` | totalElements 11; 10 OPEN trước, "Tiệm Bánh Hạt Dẻ" PAUSED cuối; không có "Hải Sản Biển Xanh" | 200; totalElements 11; OPEN cuối ở vị trí 9, PAUSED đầu 10 (Tiệm Bánh Hạt Dẻ); Hải Sản: False | đạt |
| 1 | `Get-Pub '/restaurants?size=5&page=2'; page=9; size=101` | 1 quán; page=9 content rỗng; size=101 → 400 tại size | 200 1 quán; page=9: 200 0 quán; size=101: 400 tại size | đạt |
| 2 | `Get-Pub "/restaurants/145/menu"` | 10 món, 2 món available=false; không có số điện thoại ở chi tiết | 200; 10 món, 2 hết; chi tiết 200, có phone: False | đạt |
| 2 | `menu "Trà Sữa Mây Chiều"` | nhóm id: null đứng cuối | 200; nhóm cuối id=, name=, 1 món | đạt |
| 2 | `menu "Chay An Nhiên"` | categories: [] | 200; 0 nhóm | đạt |
| 2 | `chi tiết Hải Sản Biển Xanh (mã 155), 999999, abc` | 404, 404; abc không token → 401 | 404 RESTAURANT_NOT_FOUND, 404 RESTAURANT_NOT_FOUND, abc 401 | đạt |
| 2 | `Get-Pub '/dishes/405/image'` | 200, ảnh | 200, image/jpeg | đạt |
| 3 | `Get-Pub '/restaurants?cuisine=mon-chay'; khong-co` | "Cơm Niêu Hương Sen" và "Chay An Nhiên"; khong-co → 400 | 200: Cơm Niêu Hương Sen; Chay An Nhiên; khong-co 400 tại cuisine | đạt |
| 4 | `Get-Pub "/dishes?q=$bunbo"; bun%20bo; BUN%20BO; bun%20hue; q=a; không q` | cùng kết quả, có "Bún bò Huế giò heo"; bun hue không có; q=a → 400; không q → 400 | ba tập món: [408] [408] [408]; có món: True; bun hue chứa món: 0; q=a 400 tại q; không q 400 tại q | đạt |
| 5 | `Get-Pub '/restaurants?maxPrice=20000'; minPrice=5&maxPrice=1` | 7 quán; khoảng ngược → 400 tại maxPrice | 200: 7 quán; ngược 400 tại maxPrice | đạt |
| 6 | `Đọc thực đơn, đổi giá bằng chủ quán thử, đọc lại` | giá mới ngay | đăng ký 201, nộp 201 (quán 174), duyệt quán 200, thêm món 201, duyệt món 200; giá trước 50000, đệm thực đơn có: 1; PUT giá 200; giá đọc lại 57000 | đạt |

Xem đệm, theo quickstart (lần chạy thứ hai):

- `redis-cli --scan --pattern 'restaurant:*'` liệt kê khóa chi tiết, thực đơn của các quán vừa đọc (145, 148, 153, 174) và các `restaurant:gen::*`.
- `GET cuisine-types::all`, sau `Get-Pub '/cuisine-types'` (`200`): phong bì `{"v":1,"data":[{"id":1,"name":"Cơm",...` (1293 ký tự).
- `TTL 'restaurant:menu::145'`: 559, không quá 600.

Redis dừng, theo quickstart (lần chạy đầu): sau `docker compose stop redis`, `Get-Pub '/restaurants/145/menu'` trả `200` trong 0,578 giây. Sau `docker compose start redis`, Redis trả `PONG`; `restaurant-service` vẫn `Up (healthy)`.

**Mục 5 và Story 6 kịch bản 12:**

| Bước | Thực tế | Kết quả |
|------|---------|---------|
| Nạp đệm quán thử 174: chi tiết, thực đơn | `200`, `200`; `restaurant:detail::174`, `restaurant:menu::174` có | đạt |
| `.\scripts\clean-test-data.ps1` (xem thử) | mã thoát 0; xóa 1 tài khoản (`smoke6qs828011.o1`), 1 quán (174), 3 tệp ở volume; "Khóa đệm Redis SẼ XÓA: 7 (restaurant:detail=2, restaurant:menu=4, cuisine-types=1)" | đạt |
| `.\scripts\clean-test-data.ps1 -Apply` | mã thoát 0; sao lưu `data/backup/*-20261204-122803.dump`; `users` 17 → 16, `restaurants` 13 → 12, `dishes` 117 → 116; đã xóa 7 khóa đệm | đạt |
| `redis-cli --scan --pattern 'restaurant:*'` | chỉ còn `restaurant:gen::*` (19 khóa) | đạt |
| `redis-cli --scan --pattern 'auth:*'` | 0 khóa, trước và sau như nhau. Lúc này không có khóa `auth:*` thật; ca giữ khóa `auth:*` đã kiểm bằng khóa thử ở T138 | đạt |
| Quán thử 174 sau khi dọn: chi tiết, thực đơn | `404`, `404` | đạt |
| Chạy lại `-Apply` khi Redis dừng (`docker compose stop redis`, chạy, rồi `start`) | cảnh báo vàng "CẢNH BÁO: không nối được Redis (food-delivery-redis-1); bỏ qua khóa đệm. ... Mã thoát không đổi.", "Không có gì để xóa.", **mã thoát 0**; Redis bật lại trả `PONG` | đạt |

Sau mục 5, dữ liệu thử của 006 đã dọn hết: 16 tài khoản, 12 quán mẫu, 116 món; volume giấy tờ 24, volume ảnh 116.

**Chỗ quickstart lệch thực tế, đã sửa trong `quickstart.md`:**

- Mục 3: `GET cuisine-types::all` rỗng nếu chưa ai đọc `/cuisine-types` từ lần dọn gần nhất; đã thêm chú thích.
- Mục 4: câu "chưa đo ở bước plan" thay bằng số đo của T146.

## Lượt 6 (2026-12-04, Phase 10: T157, T158), chế độ máy host

Ba container service của profile `gateway` được dừng bằng `docker compose stop api-gateway identity-service restaurant-service`. Không build image. Sau đó `api-gateway`, `identity-service`, `restaurant-service` chạy từ máy host bằng `mvnw spring-boot:run` với `-Duser.timezone=UTC`. Eureka còn ba đăng ký cũ của container, đều ở trạng thái `DOWN`.

```powershell
.\scripts\smoke-006.ps1 -MarkdownOut <tệp tạm>      # không -IncludeRedisDown; bảng dưới chép từ tệp tạm
```

**Kết quả: 226 kịch bản, 225 đạt, 0 không đạt, 1 không kiểm được** (ảnh món mẫu ở chế độ host, như lượt 5), 257 giây, mã thoát 0. Khối Redis dừng không chạy ở lượt này; bằng chứng của khối đó là lượt 5.

**SC-003 trên dữ liệu mẫu (T157, chỉ đọc), 39 khẳng định, đều đạt:**

- Quán mẫu là quán của chủ quán `mau.quan*@example.com`: 12 quán, trong đó 11 `APPROVED` (công khai) và **1 không công khai**: "Hải Sản Biển Xanh", mã 155, `PENDING`.
- Quán ẩn 155:
  - không có trong `GET /restaurants` (đi hết các trang);
  - không có khi tìm `q=<tên quán>`;
  - chi tiết trả `404 RESTAURANT_NOT_FOUND`;
  - thực đơn trả `404 RESTAURANT_NOT_FOUND`.
- **16 món mẫu không công khai**: 13 `PENDING`, 1 `REJECTED`, 1 `REMOVED`, 1 xóa mềm.
- Thực đơn của 11 quán mẫu công khai: 0 món ẩn. Tổng 100 món, bằng số món công khai đếm ở database.
- Với từng món ẩn trong 16 món:
  - `GET /dishes?q=<tên món>` (mọi trang) không trả món đó;
  - `GET /restaurants?minPrice=<giá>&maxPrice=<giá>` (mọi trang) trả đúng tập quán mà database tính chỉ từ món công khai cùng giá. Vậy món ẩn không làm quán của nó khớp; quán đó chỉ xuất hiện khi có món công khai khác cùng giá (ví dụ quán 146 ở giá 20000, quán 147 ở giá 30000).
- **Ca đối chứng (chạy tay sau lượt 6, chỉ đọc):** tìm theo tên của 5 món công khai, cùng cách lấy hex và mã hóa, đều ra đúng món (`totalElements` 1; tên dài nhất 149 ký tự). Vậy kết quả "0 món" ở các ca trên không phải do từ khóa bị hỏng.

**SC-002, chế độ máy host (D57: làm nóng 1 lượt, đo 20 lượt, đạt khi lượt lớn nhất dưới 1,0 giây):**

| Loại lượt xem | Trung vị (giây) | Lớn nhất (giây) |
|---------------|-----------------|-----------------|
| danh sách quán | 0,026 | 0,042 |
| lọc loại hình | 0,033 | 0,044 |
| **lọc khoảng giá** (mới) | 0,027 | 0,068 |
| **tìm quán** (mới) | 0,028 | 0,040 |
| **kết hợp bộ lọc** (mới; `q`, `cuisine`, `maxPrice`) | 0,030 | 0,099 |
| tìm món | 0,026 | 0,038 |
| chi tiết quán thử, trúng đệm | 0,023 | 0,029 |
| chi tiết quán thử, trượt đệm | 0,031 | 0,042 |
| thực đơn quán thử, trúng đệm | 0,024 | 0,039 |
| thực đơn quán thử, trượt đệm | 0,028 | 0,046 |
| **chi tiết quán mẫu** "Phở Bát Đá Ông Tư", trúng đệm (mới) | 0,022 | 0,038 |
| **chi tiết quán mẫu**, trượt đệm (mới) | 0,026 | 0,054 |
| **thực đơn quán mẫu**, trúng đệm (mới) | 0,023 | 0,044 |
| **thực đơn quán mẫu**, trượt đệm (mới) | 0,027 | 0,163 |

Cả 14 loại đều đạt. Lượt chậm nhất là 0,163 giây (thực đơn quán mẫu, trượt đệm).

**Dọn dữ liệu lượt 6** (sinh viên cho phép `-Apply`):

- Xem thử, mã thoát 0: chỉ có dữ liệu của lượt 6, gồm 4 tài khoản `smoke6706614.*` (mã 285 đến 288), 3 quán (mã 175 đến 177), 15 tệp ở host và 17 khóa đệm.
- `-Apply`, mã thoát 0:
  - Sao lưu trước khi xóa: `data/backup/*-20261204-125459.dump`, cả hai bản đọc lại được bằng `pg_restore --list`.
  - `identity_db`: `users` 20 → 16.
  - `restaurant_db`: `restaurants` 15 → 12, `dishes` 125 → 116, `menu_categories` 35 → 33.
  - Tệp giấy tờ ở host 6 → 0; đã xóa 15 tệp ở host.
  - Đã xóa 17 khóa đệm; giữ nguyên `restaurant:gen::*`, `auth:*`, `request_rate_limiter.*`.
- Sau khi dọn: quán 175, 176, 177 trả `404` cả ở chi tiết lẫn thực đơn; danh sách công khai có 11 quán, 0 quán "Smoke6".

Bảng sinh bởi `-MarkdownOut` của lượt 6:

| Khối | Tổng | Đạt | Không đạt | Không kiểm được |
|------|------|-----|-----------|-----------------|
| Nền | 20 | 20 | 0 | 0 |
| Đọc | 83 | 82 | 0 | 1 |
| Ghi | 86 | 86 | 0 | 0 |
| Đệm | 7 | 7 | 0 | 0 |
| Bảo mật | 16 | 16 | 0 | 0 |
| Hiệu năng | 14 | 14 | 0 | 0 |
| Redis dừng | 0 | 0 | 0 | 0 |

**TỔNG KẾT: 226 kịch bản, 225 đạt, 0 không đạt, 1 không kiểm được; 257 giây**

Số đo:

- SC-002 danh sách quán: trung vị 0.026 giây, lớn nhất 0.042 giây (20 lượt, ngưỡng 1,0)
- SC-002 lọc loại hình: trung vị 0.033 giây, lớn nhất 0.044 giây (20 lượt, ngưỡng 1,0)
- SC-002 tìm món: trung vị 0.026 giây, lớn nhất 0.038 giây (20 lượt, ngưỡng 1,0)
- SC-002 chi tiết quán, trúng đệm: trung vị 0.023 giây, lớn nhất 0.029 giây (20 lượt, ngưỡng 1,0)
- SC-002 chi tiết quán, trượt đệm: trung vị 0.031 giây, lớn nhất 0.042 giây (20 lượt, ngưỡng 1,0)
- SC-002 thực đơn, trúng đệm: trung vị 0.024 giây, lớn nhất 0.039 giây (20 lượt, ngưỡng 1,0)
- SC-002 thực đơn, trượt đệm: trung vị 0.028 giây, lớn nhất 0.046 giây (20 lượt, ngưỡng 1,0)
- SC-002 lọc khoảng giá: trung vị 0.027 giây, lớn nhất 0.068 giây (20 lượt, ngưỡng 1,0)
- SC-002 tìm quán: trung vị 0.028 giây, lớn nhất 0.040 giây (20 lượt, ngưỡng 1,0)
- SC-002 kết hợp bộ lọc: trung vị 0.030 giây, lớn nhất 0.099 giây (20 lượt, ngưỡng 1,0)
- SC-002 chi tiết quán mẫu, trúng đệm: trung vị 0.022 giây, lớn nhất 0.038 giây (20 lượt, ngưỡng 1,0)
- SC-002 chi tiết quán mẫu, trượt đệm: trung vị 0.026 giây, lớn nhất 0.054 giây (20 lượt, ngưỡng 1,0)
- SC-002 thực đơn quán mẫu, trúng đệm: trung vị 0.023 giây, lớn nhất 0.044 giây (20 lượt, ngưỡng 1,0)
- SC-002 thực đơn quán mẫu, trượt đệm: trung vị 0.027 giây, lớn nhất 0.163 giây (20 lượt, ngưỡng 1,0)

Tài khoản thử đã tạo (giữ lại trong identity_db):

- smoke6706614.o1@example.com (MERCHANT, id 285, chu quan 1)
- smoke6706614.oa@example.com (MERCHANT, id 286, chu quan se duoc duyet)
- smoke6706614.or@example.com (MERCHANT, id 287, chu quan se bi tu choi)
- smoke6706614.c1@example.com (CUSTOMER, id 288, khach hang)

Mã quán thử trong restaurant_db: 175, 176, 177.

| Khối | Kịch bản | Mong đợi | Thực tế | Kết quả |
|------|----------|----------|---------|---------|
| Nền | Nền: flyway_schema_history của restaurant_db | 1,2,3 | 1,2,3 | đạt |
| Nền | Nền: Redis trả PONG | PONG | PONG | đạt |
| Nền | Nền: 10 quán mẫu đang mở và "Tiệm Bánh Hạt Dẻ" có trong danh sách công khai (theo tên) | đủ 11 tên | 11 tên | đạt |
| Nền | Đăng ký chu quan 1 (merchant) | 201, roles=[MERCHANT] | 201 | đạt |
| Nền | Đăng nhập chu quan 1 | 200, roles=[MERCHANT], có accessToken | 200 | đạt |
| Nền | Đăng ký chu quan se duoc duyet (merchant) | 201, roles=[MERCHANT] | 201 | đạt |
| Nền | Đăng nhập chu quan se duoc duyet | 200, roles=[MERCHANT], có accessToken | 200 | đạt |
| Nền | Đăng ký chu quan se bi tu choi (merchant) | 201, roles=[MERCHANT] | 201 | đạt |
| Nền | Đăng nhập chu quan se bi tu choi | 200, roles=[MERCHANT], có accessToken | 200 | đạt |
| Nền | Đăng ký khach hang (customer) | 201, roles=[CUSTOMER] | 201 | đạt |
| Nền | Đăng nhập khach hang | 200, roles=[CUSTOMER], có accessToken | 200 | đạt |
| Nền | Đăng nhập Admin có sẵn | 200, roles=[ADMIN], có accessToken | 200 | đạt |
| Nền | Nền: chủ quán 1 nộp hồ sơ | 201, PENDING | 201 | đạt |
| Nền | Nền: Admin duyệt giấy BUSINESS_LICENSE của quán 175 | 200, APPROVED | 200 | đạt |
| Nền | Nền: Admin duyệt giấy FOOD_SAFETY_CERTIFICATE của quán 175 | 200, APPROVED | 200 | đạt |
| Nền | Nền: Admin duyệt quán 1 | 200, APPROVED | 200 | đạt |
| Nền | Nền: quán sẽ được duyệt ở W16 nộp hồ sơ | 201, PENDING | 201 | đạt |
| Nền | Nền: Admin duyệt giấy BUSINESS_LICENSE của quán 176 | 200, APPROVED | 200 | đạt |
| Nền | Nền: Admin duyệt giấy FOOD_SAFETY_CERTIFICATE của quán 176 | 200, APPROVED | 200 | đạt |
| Nền | Nền: quán sẽ bị từ chối ở W17 nộp hồ sơ | 201, PENDING | 201 | đạt |
| Đọc | Story 1: duyệt mọi trang (size=5) không lỗi | mọi trang 200 | 12 quán;  | đạt |
| Đọc | Story 1: đủ 10 quán mẫu đang mở và quán tạm ngưng theo tên | không thiếu quán nào | thiếu:  | đạt |
| Đọc | Story 1: quán chờ duyệt "Hải Sản Biển Xanh" và quán thử chờ duyệt không có trong danh sách | không có |  | đạt |
| Đọc | Story 1: quán OPEN đứng trước mọi quán PAUSED | chỉ số quán PAUSED đầu tiên lớn hơn chỉ số OPEN cuối | PAUSED đầu 10, OPEN cuối 9 | đạt |
| Đọc | Story 1: "Tiệm Bánh Hạt Dẻ" là PAUSED | PAUSED | PAUSED | đạt |
| Đọc | Story 1: size=5&page=2 | 200, tối đa 5 quán, đúng page và size | 200 | đạt |
| Đọc | Story 1: trang vượt dữ liệu (page=9999) | 200, content rỗng | 200 | đạt |
| Đọc | Story 1: size=101 | 400 VALIDATION_ERROR, lỗi tại size | 400 VALIDATION_ERROR, lỗi tại size | đạt |
| Đọc | Story 1: trang đầu không lộ trường nội bộ (số điện thoại, đường ảnh, ...) | không có trường nội bộ | 0 vi phạm:  | đạt |
| Đọc | Story 2: chi tiết "Phở Bát Đá Ông Tư" | 200, đủ trường, có loại hình | 200 | đạt |
| Đọc | Story 2: chi tiết không lộ số điện thoại hay trường nội bộ | không có trường nội bộ | 0 vi phạm:  | đạt |
| Đọc | Story 2: thực đơn "Phở Bát Đá Ông Tư" | 200, 10 món, đúng 2 món available=false | 200 | đạt |
| Đọc | Story 2: thực đơn không lộ trường nội bộ (description của món là ngoại lệ) | không có trường nội bộ | 0 vi phạm:  | đạt |
| Đọc | Story 2: thực đơn "Trà Sữa Mây Chiều": món không danh mục ở nhóm cuối | 200, nhóm cuối id null, name null | 200 | đạt |
| Đọc | Story 2: thực đơn "Chay An Nhiên" (mọi món chờ duyệt) | 200, categories rỗng | 200 | đạt |
| Đọc | Story 2: chi tiết quán chờ duyệt | 404 RESTAURANT_NOT_FOUND | 404 RESTAURANT_NOT_FOUND | đạt |
| Đọc | Story 2: thực đơn quán chờ duyệt | 404 RESTAURANT_NOT_FOUND | 404 RESTAURANT_NOT_FOUND | đạt |
| Đọc | Story 2: mã 999999 | 404 RESTAURANT_NOT_FOUND | 404 RESTAURANT_NOT_FOUND | đạt |
| Đọc | Story 2: mã "abc" không token | 401 (không khớp mẫu công khai) | 401 | đạt |
| Đọc | Story 2: ảnh món mẫu công khai | 200, ảnh | không kiểm được: kho ảnh của service đang chạy không chứa ảnh dữ liệu mẫu (500 IMAGE_FILE_MISSING); ảnh món thử được kiểm ở khối Ghi | không kiểm được |
| Đọc | Story 3: cuisine=mon-chay gồm quán có loại phụ | "Cơm Niêu Hương Sen" và "Chay An Nhiên" | Cơm Niêu Hương Sen; Chay An Nhiên | đạt |
| Đọc | Story 3: cuisine=khong-co | 400 VALIDATION_ERROR, lỗi tại cuisine | 400 VALIDATION_ERROR, lỗi tại cuisine | đạt |
| Đọc | Story 3: hai giá trị cuisine | 400 VALIDATION_ERROR, lỗi tại cuisine | 400 VALIDATION_ERROR, lỗi tại cuisine | đạt |
| Đọc | Story 3: /cuisine-types (đã đệm) giữ nguyên hình dạng 004 | 200, 12 loại | 200 | đạt |
| Đọc | Story 4: "bún bò", "bun bo", "BUN BO" cùng tập món | bằng nhau và không rỗng | 1, 1, 1 món | đạt |
| Đọc | Story 4: kết quả có "Bún bò Huế giò heo" | có | Bún bò Huế giò heo | đạt |
| Đọc | Story 4: "bun hue" không khớp "Bún bò Huế giò heo" | không có món đó |  | đạt |
| Đọc | Story 4: q=a (1 ký tự) | 400 VALIDATION_ERROR, lỗi tại q | 400 VALIDATION_ERROR, lỗi tại q | đạt |
| Đọc | Story 4: đường món không có q | 400 VALIDATION_ERROR, lỗi tại q | 400 VALIDATION_ERROR, lỗi tại q | đạt |
| Đọc | Story 4: tìm quán "pho" gồm "Phở Bát Đá Ông Tư" | có | Phở Bát Đá Ông Tư | đạt |
| Đọc | Story 4: món trong kết quả có đủ trường theo hợp đồng | 200, id, name, price, available, restaurant{id,name,operatingStatus,deliveryFee} | 200 | đạt |
| Đọc | Story 4: kết quả tìm món không lộ trường nội bộ | không có trường nội bộ | 0 vi phạm:  | đạt |
| Đọc | Story 5: maxPrice=20000 trả đúng tập quán mẫu có món giá ≤ 20000 (tính từ thực đơn) | 7 quán: Bánh Mì Cô Hai Lúa; Cơm Niêu Hương Sen; Gà Rán Mắm Tỏi Cậu Út; Lẩu Nướng Bếp Than Hoa; Phở Bát Đá Ông Tư; Trà Sữa Mây Chiều; Trạm Ăn Vặt Hẻm 12 | 7 quán: Bánh Mì Cô Hai Lúa; Cơm Niêu Hương Sen; Gà Rán Mắm Tỏi Cậu Út; Lẩu Nướng Bếp Than Hoa; Phở Bát Đá Ông Tư; Trà Sữa Mây Chiều; Trạm Ăn Vặt Hẻm 12 | đạt |
| Đọc | Story 5: minPrice=5&maxPrice=1 (khoảng ngược) | 400 VALIDATION_ERROR, lỗi tại maxPrice | 400 VALIDATION_ERROR, lỗi tại maxPrice | đạt |
| Đọc | Ký tự lạ: GET /restaurants?q=%00 (chỉ ký tự U+0000 sau giải mã) | 200, như không có q (totalElements bằng danh sách đầy đủ) | mã 200; totalElements 12 so với 12; thân: {"content":[{"id":144,"name":"Cơm Niêu Hương Sen","cuisines":[{"id":1,"name":"Cơm","slug":"com","icon":"/icons/cuisine/com.svg","position":1},{"id":10,"name":"Món chay","slug":"mon-chay","icon":"/icons/cuisine/mon-chay.svg","position":2}],"ratingAvg":0.00,"ratingCount":0,"deliveryFee":15000,"operati | đạt |
| Đọc | Ký tự lạ: GET /restaurants?q=%ZZ&size=1 (mã hóa phần trăm sai) | Gateway trả 400, thân rỗng, không có Content-Type; không phải 5xx (tầng HTTP trước ứng dụng ở Gateway, không theo định dạng lỗi chuẩn) | mã 400; Content-Type (không có); độ dài thân 0 | đạt |
| Đọc | Ký tự lạ: GET /dishes?q=%ZZ (mã hóa phần trăm sai) | Gateway trả 400, thân rỗng, không có Content-Type; không phải 5xx (tầng HTTP trước ứng dụng ở Gateway, không theo định dạng lỗi chuẩn) | mã 400; Content-Type (không có); độ dài thân 0 | đạt |
| Đọc | Ký tự lạ: GET /restaurants?cuisine=%ZZ (mã hóa phần trăm sai) | Gateway trả 400, thân rỗng, không có Content-Type; không phải 5xx (tầng HTTP trước ứng dụng ở Gateway, không theo định dạng lỗi chuẩn) | mã 400; Content-Type (không có); độ dài thân 0 | đạt |
| Đọc | Ký tự lạ: GET /dishes?q=%00 | 400 VALIDATION_ERROR tại q (từ khóa rỗng) | mã 400; code VALIDATION_ERROR; lỗi tại q; thân: {"code":"VALIDATION_ERROR","message":"Dữ liệu không hợp lệ","timestamp":"2026-12-04T05:49:23.043589600Z","traceId":"8af39f48-925d-40a0-9439-fb21cda73f8e","errors":[{"field":"q","message":"Từ khóa là bắt buộc"}]} | đạt |
| Đọc | Ký tự lạ: GET /restaurants?cuisine=%00 | 400 VALIDATION_ERROR tại cuisine | mã 400; code VALIDATION_ERROR; lỗi tại cuisine; thân: {"code":"VALIDATION_ERROR","message":"Dữ liệu không hợp lệ","timestamp":"2026-12-04T05:49:23.361590800Z","traceId":"e5b9f822-8f7a-47cc-be9a-b7dd3e7435f9","errors":[{"field":"cuisine","message":"Loại hình không tồn tại hoặc đã ngừng dùng"}]} | đạt |
| Đọc | Giá hợp lệ: GET /restaurants?minPrice=10000&maxPrice=50000 | 200, mọi quán là tập con của danh sách đầy đủ | mã 200; 10 quán | đạt |
| Đọc | Giá sai: GET /restaurants?minPrice=-1 | 400 VALIDATION_ERROR tại minPrice | mã 400; code VALIDATION_ERROR; lỗi tại minPrice; thân: {"code":"VALIDATION_ERROR","message":"Dữ liệu không hợp lệ","timestamp":"2026-12-04T05:49:24.011579900Z","traceId":"1eee3437-f75a-4b34-b964-f92fdefcdea6","errors":[{"field":"minPrice","message":"Giá thấp nhất phải là số nguyên từ 0, tối đa 18 chữ số"}]} | đạt |
| Đọc | Giá sai: GET /restaurants?minPrice=5&maxPrice=1 (khoảng ngược) | 400 VALIDATION_ERROR tại maxPrice | mã 400; code VALIDATION_ERROR; lỗi tại maxPrice; thân: {"code":"VALIDATION_ERROR","message":"Dữ liệu không hợp lệ","timestamp":"2026-12-04T05:49:24.337564400Z","traceId":"8c458244-4835-4ee2-a7be-fccbc86f7405","errors":[{"field":"maxPrice","message":"Giá cao nhất không được nhỏ hơn giá thấp nhất"}]} | đạt |
| Đọc | Gom lỗi: q, cuisine, minPrice, maxPrice, page, size cùng sai | 400, đúng 6 lỗi theo thứ tự q, cuisine, minPrice, maxPrice, page, size | mã 400; lỗi tại q,cuisine,minPrice,maxPrice,page,size | đạt |
| Đọc | SC-003: quán mẫu (chủ mau.quan*) trong restaurant_db | 12 quán: 11 APPROVED (công khai), 1 không công khai | 12 quán: 11 APPROVED, 1 không công khai (155 PENDING) | đạt |
| Đọc | SC-003: quán ẩn "Hải Sản Biển Xanh" (mã 155, PENDING) không có trong GET /restaurants (mọi trang) | không có | 0 lần, 12 quán đã duyệt;  | đạt |
| Đọc | SC-003: quán ẩn "Hải Sản Biển Xanh" (mã 155, PENDING) không có khi tìm q=<tên quán> | không có (mọi trang) | 0 quán trả về: ;  | đạt |
| Đọc | SC-003: chi tiết quán ẩn "Hải Sản Biển Xanh" (mã 155, PENDING) | 404 RESTAURANT_NOT_FOUND | 404 RESTAURANT_NOT_FOUND | đạt |
| Đọc | SC-003: thực đơn quán ẩn "Hải Sản Biển Xanh" (mã 155, PENDING) | 404 RESTAURANT_NOT_FOUND | 404 RESTAURANT_NOT_FOUND | đạt |
| Đọc | SC-003: món mẫu không công khai trong restaurant_db | 16: 13 PENDING, 1 REJECTED, 1 REMOVED, 1 xóa mềm | 16: 13 PENDING, 1 REJECTED, 1 REMOVED, 1 xóa mềm | đạt |
| Đọc | SC-003: thực đơn của 11 quán mẫu công khai không có món ẩn nào | 0 món ẩn; tổng số món bằng database (100) | 0 món ẩn (); 100 món trong thực đơn; lỗi:  | đạt |
| Đọc | SC-003: món ẩn mã 419 (PENDING, quán 146, giá 30000) không có khi tìm GET /dishes?q=<tên món> | không có (mọi trang) | 0 món trả về, có món ẩn: False;  | đạt |
| Đọc | SC-003: lọc minPrice=maxPrice=30000 không làm quán 146 khớp vì món ẩn mã 419 (PENDING, quán 146, giá 30000) | tập quán bằng tập tính từ món công khai: [144,147] | [144,147]; quán 146 có trong kết quả: False;  | đạt |
| Đọc | SC-003: món ẩn mã 422 (PENDING, quán 146, giá 20000) không có khi tìm GET /dishes?q=<tên món> | không có (mọi trang) | 0 món trả về, có món ẩn: False;  | đạt |
| Đọc | SC-003: lọc minPrice=maxPrice=20000 không làm quán 146 khớp vì món ẩn mã 422 (PENDING, quán 146, giá 20000) | tập quán bằng tập tính từ món công khai: [144,146,147,151] | [144,146,147,151]; quán 146 có trong kết quả: True;  | đạt |
| Đọc | SC-003: món ẩn mã 423 (PENDING, quán 146, giá 18000) không có khi tìm GET /dishes?q=<tên món> | không có (mọi trang) | 0 món trả về, có món ẩn: False;  | đạt |
| Đọc | SC-003: lọc minPrice=maxPrice=18000 không làm quán 146 khớp vì món ẩn mã 423 (PENDING, quán 146, giá 18000) | tập quán bằng tập tính từ món công khai: [] | []; quán 146 có trong kết quả: False;  | đạt |
| Đọc | SC-003: món ẩn mã 433 (REJECTED, quán 147, giá 30000) không có khi tìm GET /dishes?q=<tên món> | không có (mọi trang) | 0 món trả về, có món ẩn: False;  | đạt |
| Đọc | SC-003: lọc minPrice=maxPrice=30000 không làm quán 147 khớp vì món ẩn mã 433 (REJECTED, quán 147, giá 30000) | tập quán bằng tập tính từ món công khai: [144,147] | [144,147]; quán 147 có trong kết quả: True;  | đạt |
| Đọc | SC-003: món ẩn mã 434 (REMOVED, quán 147, giá 45000) không có khi tìm GET /dishes?q=<tên món> | không có (mọi trang) | 0 món trả về, có món ẩn: False;  | đạt |
| Đọc | SC-003: lọc minPrice=maxPrice=45000 không làm quán 147 khớp vì món ẩn mã 434 (REMOVED, quán 147, giá 45000) | tập quán bằng tập tính từ món công khai: [144,148,149,151,152,154] | [144,148,149,151,152,154]; quán 147 có trong kết quả: False;  | đạt |
| Đọc | SC-003: món ẩn mã 445 (xóa mềm, quán 149, giá 39000) không có khi tìm GET /dishes?q=<tên món> | không có (mọi trang) | 0 món trả về, có món ẩn: False;  | đạt |
| Đọc | SC-003: lọc minPrice=maxPrice=39000 không làm quán 149 khớp vì món ẩn mã 445 (xóa mềm, quán 149, giá 39000) | tập quán bằng tập tính từ món công khai: [152] | [152]; quán 149 có trong kết quả: False;  | đạt |
| Đọc | SC-003: món ẩn mã 489 (PENDING, quán 153, giá 45000) không có khi tìm GET /dishes?q=<tên món> | không có (mọi trang) | 0 món trả về, có món ẩn: False;  | đạt |
| Đọc | SC-003: lọc minPrice=maxPrice=45000 không làm quán 153 khớp vì món ẩn mã 489 (PENDING, quán 153, giá 45000) | tập quán bằng tập tính từ món công khai: [144,148,149,151,152,154] | [144,148,149,151,152,154]; quán 153 có trong kết quả: False;  | đạt |
| Đọc | SC-003: món ẩn mã 490 (PENDING, quán 153, giá 48000) không có khi tìm GET /dishes?q=<tên món> | không có (mọi trang) | 0 món trả về, có món ẩn: False;  | đạt |
| Đọc | SC-003: lọc minPrice=maxPrice=48000 không làm quán 153 khớp vì món ẩn mã 490 (PENDING, quán 153, giá 48000) | tập quán bằng tập tính từ món công khai: [145,148,154] | [145,148,154]; quán 153 có trong kết quả: False;  | đạt |
| Đọc | SC-003: món ẩn mã 491 (PENDING, quán 153, giá 49000) không có khi tìm GET /dishes?q=<tên món> | không có (mọi trang) | 0 món trả về, có món ẩn: False;  | đạt |
| Đọc | SC-003: lọc minPrice=maxPrice=49000 không làm quán 153 khớp vì món ẩn mã 491 (PENDING, quán 153, giá 49000) | tập quán bằng tập tính từ món công khai: [149] | [149]; quán 153 có trong kết quả: False;  | đạt |
| Đọc | SC-003: món ẩn mã 492 (PENDING, quán 153, giá 42000) không có khi tìm GET /dishes?q=<tên món> | không có (mọi trang) | 0 món trả về, có món ẩn: False;  | đạt |
| Đọc | SC-003: lọc minPrice=maxPrice=42000 không làm quán 153 khớp vì món ẩn mã 492 (PENDING, quán 153, giá 42000) | tập quán bằng tập tính từ món công khai: [148,152,154] | [148,152,154]; quán 153 có trong kết quả: False;  | đạt |
| Đọc | SC-003: món ẩn mã 493 (PENDING, quán 153, giá 46000) không có khi tìm GET /dishes?q=<tên món> | không có (mọi trang) | 0 món trả về, có món ẩn: False;  | đạt |
| Đọc | SC-003: lọc minPrice=maxPrice=46000 không làm quán 153 khớp vì món ẩn mã 493 (PENDING, quán 153, giá 46000) | tập quán bằng tập tính từ món công khai: [] | []; quán 153 có trong kết quả: False;  | đạt |
| Đọc | SC-003: món ẩn mã 494 (PENDING, quán 153, giá 35000) không có khi tìm GET /dishes?q=<tên món> | không có (mọi trang) | 0 món trả về, có món ẩn: False;  | đạt |
| Đọc | SC-003: lọc minPrice=maxPrice=35000 không làm quán 153 khớp vì món ẩn mã 494 (PENDING, quán 153, giá 35000) | tập quán bằng tập tính từ món công khai: [144,146,149,150,151,154] | [144,146,149,150,151,154]; quán 153 có trong kết quả: False;  | đạt |
| Đọc | SC-003: món ẩn mã 495 (PENDING, quán 153, giá 38000) không có khi tìm GET /dishes?q=<tên món> | không có (mọi trang) | 0 món trả về, có món ẩn: False;  | đạt |
| Đọc | SC-003: lọc minPrice=maxPrice=38000 không làm quán 153 khớp vì món ẩn mã 495 (PENDING, quán 153, giá 38000) | tập quán bằng tập tính từ món công khai: [149,154] | [149,154]; quán 153 có trong kết quả: False;  | đạt |
| Đọc | SC-003: món ẩn mã 496 (PENDING, quán 153, giá 30000) không có khi tìm GET /dishes?q=<tên món> | không có (mọi trang) | 0 món trả về, có món ẩn: False;  | đạt |
| Đọc | SC-003: lọc minPrice=maxPrice=30000 không làm quán 153 khớp vì món ẩn mã 496 (PENDING, quán 153, giá 30000) | tập quán bằng tập tính từ món công khai: [144,147] | [144,147]; quán 153 có trong kết quả: False;  | đạt |
| Đọc | SC-003: món ẩn mã 497 (PENDING, quán 153, giá 28000) không có khi tìm GET /dishes?q=<tên món> | không có (mọi trang) | 0 món trả về, có món ẩn: False;  | đạt |
| Đọc | SC-003: lọc minPrice=maxPrice=28000 không làm quán 153 khớp vì món ẩn mã 497 (PENDING, quán 153, giá 28000) | tập quán bằng tập tính từ món công khai: [146,147,154] | [146,147,154]; quán 153 có trong kết quả: False;  | đạt |
| Đọc | SC-003: món ẩn mã 498 (PENDING, quán 153, giá 25000) không có khi tìm GET /dishes?q=<tên món> | không có (mọi trang) | 0 món trả về, có món ẩn: False;  | đạt |
| Đọc | SC-003: lọc minPrice=maxPrice=25000 không làm quán 153 khớp vì món ẩn mã 498 (PENDING, quán 153, giá 25000) | tập quán bằng tập tính từ món công khai: [144,145,146,147,149,150] | [144,145,146,147,149,150]; quán 153 có trong kết quả: False;  | đạt |
| Ghi | W01: nạp đệm chi tiết và thực đơn | cả hai khóa có trong Redis | chi tiết: True, thực đơn: True | đạt |
| Ghi | W01: thêm món (chờ duyệt) | 201 | 201 | đạt |
| Ghi | W01: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W01: số thế hệ tăng đúng 1 | 18 | 18 (trước 17) | đạt |
| Ghi | W01: đọc lại ngay thấy thay đổi (thực đơn chưa có món chờ duyệt) | thực đơn chưa có món chờ duyệt | chi tiết 200, thực đơn 200 | đạt |
| Ghi | W02: nạp đệm chi tiết và thực đơn | cả hai khóa có trong Redis | chi tiết: True, thực đơn: True | đạt |
| Ghi | W02: sửa tên món đã duyệt | 200 | 200 | đạt |
| Ghi | W02: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W02: số thế hệ tăng đúng 1 | 19 | 19 (trước 18) | đạt |
| Ghi | W02: đọc lại ngay thấy thay đổi (món biến khỏi thực đơn (chờ duyệt lại)) | món biến khỏi thực đơn (chờ duyệt lại) | chi tiết 200, thực đơn 200 | đạt |
| Ghi | W03: nạp đệm chi tiết và thực đơn | cả hai khóa có trong Redis | chi tiết: True, thực đơn: True | đạt |
| Ghi | W03: đổi danh mục món | 200 | 200 | đạt |
| Ghi | W03: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W03: số thế hệ tăng đúng 1 | 20 | 20 (trước 19) | đạt |
| Ghi | W03: đọc lại ngay thấy thay đổi (món ở nhóm mới) | món ở nhóm mới | chi tiết 200, thực đơn 200 | đạt |
| Ghi | W04: nạp đệm chi tiết và thực đơn | cả hai khóa có trong Redis | chi tiết: True, thực đơn: True | đạt |
| Ghi | W04: đổi giá món | 200 | 200 | đạt |
| Ghi | W04: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W04: số thế hệ tăng đúng 1 | 21 | 21 (trước 20) | đạt |
| Ghi | W04: đọc lại ngay thấy thay đổi (giá mới 61000) | giá mới 61000 | chi tiết 200, thực đơn 200 | đạt |
| Ghi | W05: nạp đệm chi tiết và thực đơn | cả hai khóa có trong Redis | chi tiết: True, thực đơn: True | đạt |
| Ghi | W05: đánh dấu hết món | 200 | 200 | đạt |
| Ghi | W05: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W05: số thế hệ tăng đúng 1 | 22 | 22 (trước 21) | đạt |
| Ghi | W05: đọc lại ngay thấy thay đổi (món available=false) | món available=false | chi tiết 200, thực đơn 200 | đạt |
| Ghi | W06: nạp đệm chi tiết và thực đơn | cả hai khóa có trong Redis | chi tiết: True, thực đơn: True | đạt |
| Ghi | W06: xóa món | 204 | 204 | đạt |
| Ghi | W06: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W06: số thế hệ tăng đúng 1 | 23 | 23 (trước 22) | đạt |
| Ghi | W06: đọc lại ngay thấy thay đổi (món biến mất) | món biến mất | chi tiết 200, thực đơn 200 | đạt |
| Ghi | W07: nạp đệm chi tiết và thực đơn | cả hai khóa có trong Redis | chi tiết: True, thực đơn: True | đạt |
| Ghi | W07: tạo danh mục | 201 | 201 | đạt |
| Ghi | W07: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W07: số thế hệ tăng đúng 1 | 24 | 24 (trước 23) | đạt |
| Ghi | W07: đọc lại ngay thấy thay đổi (thực đơn đọc được (danh mục rỗng bị ẩn)) | thực đơn đọc được (danh mục rỗng bị ẩn) | chi tiết 200, thực đơn 200 | đạt |
| Ghi | W08: nạp đệm chi tiết và thực đơn | cả hai khóa có trong Redis | chi tiết: True, thực đơn: True | đạt |
| Ghi | W08: đổi tên danh mục | 200 | 200 | đạt |
| Ghi | W08: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W08: số thế hệ tăng đúng 1 | 26 | 26 (trước 25) | đạt |
| Ghi | W08: đọc lại ngay thấy thay đổi (tên nhóm mới) | tên nhóm mới | chi tiết 200, thực đơn 200 | đạt |
| Ghi | W09: nạp đệm chi tiết và thực đơn | cả hai khóa có trong Redis | chi tiết: True, thực đơn: True | đạt |
| Ghi | W09: sắp xếp lại danh mục | 200 | 200 | đạt |
| Ghi | W09: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W09: số thế hệ tăng đúng 1 | 27 | 27 (trước 26) | đạt |
| Ghi | W09: đọc lại ngay thấy thay đổi (thứ tự nhóm theo thứ tự mới) | thứ tự nhóm theo thứ tự mới | chi tiết 200, thực đơn 200 | đạt |
| Ghi | W10: nạp đệm chi tiết và thực đơn | cả hai khóa có trong Redis | chi tiết: True, thực đơn: True | đạt |
| Ghi | W10: xóa danh mục đang có món | 204 | 204 | đạt |
| Ghi | W10: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W10: số thế hệ tăng đúng 1 | 28 | 28 (trước 27) | đạt |
| Ghi | W10: đọc lại ngay thấy thay đổi (món sang nhóm không tên) | món sang nhóm không tên | chi tiết 200, thực đơn 200 | đạt |
| Ghi | W11: nạp đệm chi tiết và thực đơn | cả hai khóa có trong Redis | chi tiết: True, thực đơn: True | đạt |
| Ghi | W11: sửa thông tin quán | 200 | 200 | đạt |
| Ghi | W11: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W11: số thế hệ tăng đúng 1 | 29 | 29 (trước 28) | đạt |
| Ghi | W11: đọc lại ngay thấy thay đổi (tên và địa chỉ mới) | tên và địa chỉ mới | chi tiết 200, thực đơn 200 | đạt |
| Ghi | W12: nạp đệm chi tiết và thực đơn | cả hai khóa có trong Redis | chi tiết: True, thực đơn: True | đạt |
| Ghi | W12: bật nhận đơn | 200 | 200 | đạt |
| Ghi | W12: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W12: số thế hệ tăng đúng 1 | 30 | 30 (trước 29) | đạt |
| Ghi | W12: đọc lại ngay thấy thay đổi (operatingStatus OPEN) | operatingStatus OPEN | chi tiết 200, thực đơn 200 | đạt |
| Ghi | W13: nạp đệm chi tiết và thực đơn | cả hai khóa có trong Redis | chi tiết: True, thực đơn: True | đạt |
| Ghi | W13: Admin duyệt món | 200 | 200 | đạt |
| Ghi | W13: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W13: số thế hệ tăng đúng 1 | 31 | 31 (trước 30) | đạt |
| Ghi | W13: đọc lại ngay thấy thay đổi (món xuất hiện) | món xuất hiện | chi tiết 200, thực đơn 200 | đạt |
| Ghi | Ghi: ảnh công khai của món thử vừa được duyệt (theo mã món, phản hồi thực đơn không có đường ảnh) | 200, ảnh | 200 | đạt |
| Ghi | W14: nạp đệm chi tiết và thực đơn | cả hai khóa có trong Redis | chi tiết: True, thực đơn: True | đạt |
| Ghi | W14: Admin từ chối món | 200 | 200 | đạt |
| Ghi | W14: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W14: số thế hệ tăng đúng 1 | 32 | 32 (trước 31) | đạt |
| Ghi | W14: đọc lại ngay thấy thay đổi (món không xuất hiện) | món không xuất hiện | chi tiết 200, thực đơn 200 | đạt |
| Ghi | W15: nạp đệm chi tiết và thực đơn | cả hai khóa có trong Redis | chi tiết: True, thực đơn: True | đạt |
| Ghi | W15: Admin gỡ món | 200 | 200 | đạt |
| Ghi | W15: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W15: số thế hệ tăng đúng 1 | 33 | 33 (trước 32) | đạt |
| Ghi | W15: đọc lại ngay thấy thay đổi (món biến mất) | món biến mất | chi tiết 200, thực đơn 200 | đạt |
| Ghi | W16: quán chờ duyệt trả 404 trước khi duyệt | 404 RESTAURANT_NOT_FOUND | 404 RESTAURANT_NOT_FOUND | đạt |
| Ghi | W16: Admin duyệt quán | 200 | 200 | đạt |
| Ghi | W16: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W16: số thế hệ tăng đúng 1 | 1 | 1 (trước 0) | đạt |
| Ghi | W16: đọc lại ngay thấy thay đổi (quán từ 404 thành thấy được) | quán từ 404 thành thấy được | chi tiết 200, thực đơn 200 | đạt |
| Ghi | W17: quán chờ duyệt trả 404 trước khi từ chối | 404 RESTAURANT_NOT_FOUND | 404 RESTAURANT_NOT_FOUND | đạt |
| Ghi | W17: Admin từ chối quán | 200 | 200 | đạt |
| Ghi | W17: đệm bị xóa ngay sau khi ghi (trước khi đọc lại) | cả hai khóa không còn | chi tiết: False, thực đơn: False | đạt |
| Ghi | W17: số thế hệ tăng đúng 1 | 1 | 1 (trước 0) | đạt |
| Ghi | W17: đọc lại ngay thấy thay đổi (vẫn 404) | vẫn 404 | chi tiết 404, thực đơn 404 | đạt |
| Đệm | Đệm: sau khi đọc, đúng các khóa chi tiết, thực đơn, số thế hệ của quán | restaurant:detail::175, restaurant:gen::175, restaurant:menu::175 | restaurant:detail::175, restaurant:gen::175, restaurant:menu::175 | đạt |
| Đệm | Đệm: thời gian sống chi tiết và thực đơn | trong khoảng 1 đến 600 giây | chi tiết 599, thực đơn 599 | đạt |
| Đệm | Đệm: số thế hệ không có thời gian sống | -1 | -1 | đạt |
| Đệm | Đệm: giá trị là phong bì {"v":1,"data":...} | bắt đầu bằng {"v":1,"data": | {"v":1,"data":{"id":175,"name":"Quan Smo | đạt |
| Đệm | Đệm: bản hỏng bị thay bằng bản đúng và vẫn trả 200 cùng nội dung | 200, nội dung như trước, khóa là phong bì | mã 200; khóa: {"v":1,"data": | đạt |
| Đệm | Đệm: "không tìm thấy" (mã lạ, quán bị từ chối) không tạo khóa | số khóa restaurant:* không đổi (38) | 38 | đạt |
| Đệm | Đệm: danh sách loại hình có khóa cuisine-types::all, TTL không quá 86400 giây | 1 khóa, TTL trong (0, 86400] | TTL 86257 | đạt |
| Bảo mật | Bảo mật: token sai trên đường công khai bị bỏ qua | 200, cùng nội dung như không token | 200 | đạt |
| Bảo mật | Bảo mật: header X-User-Id, X-User-Roles giả bị bỏ qua | 200, cùng nội dung như không token | 200 | đạt |
| Bảo mật | Bảo mật: /restaurants/me không token | 401 | 401 | đạt |
| Bảo mật | Bảo mật: /restaurants/me với header giả, không token | 401 | 401 | đạt |
| Bảo mật | Bảo mật: /restaurants/me với token khách hàng | 403 | 403 | đạt |
| Bảo mật | Bảo mật: /restaurants/me/menu không token | 401 | 401 | đạt |
| Bảo mật | Bảo mật: /restaurants/abc không khớp mẫu công khai, không token | 401 | 401 | đạt |
| Bảo mật | Bảo mật: /restaurants/1a không khớp mẫu công khai, không token | 401 | 401 | đạt |
| Bảo mật | Bảo mật: /restaurants/-1 không khớp mẫu công khai, không token | 401 | 401 | đạt |
| Bảo mật | Bảo mật: /restaurants/175/x không khớp mẫu công khai, không token | 401 | 401 | đạt |
| Bảo mật | Bảo mật: /restaurants/175/menu/x không khớp mẫu công khai, không token | 401 | 401 | đạt |
| Bảo mật | Bảo mật: mã có số 0 đầu (007) | 200, cùng quán (khớp mẫu công khai, không 401) | 200 | đạt |
| Bảo mật | Bảo mật: POST /restaurants/175 (đường công khai chỉ có GET) | 405 METHOD_NOT_ALLOWED | 405 METHOD_NOT_ALLOWED | đạt |
| Bảo mật | Bảo mật: POST /restaurants (đường công khai chỉ có GET) | 405 METHOD_NOT_ALLOWED | 405 METHOD_NOT_ALLOWED | đạt |
| Bảo mật | Bảo mật: POST /dishes?q=pho (đường công khai chỉ có GET) | 405 METHOD_NOT_ALLOWED | 405 METHOD_NOT_ALLOWED | đạt |
| Bảo mật | Bảo mật: đường công khai có header giới hạn tần suất | có X-RateLimit-Remaining | 19 | đạt |
| Hiệu năng | Hiệu năng: danh sách quán | mọi lượt 200 và lớn nhất dưới 1,0 giây | lớn nhất 0.042 giây, trung vị 0.026, lượt lỗi 0 | đạt |
| Hiệu năng | Hiệu năng: lọc loại hình | mọi lượt 200 và lớn nhất dưới 1,0 giây | lớn nhất 0.044 giây, trung vị 0.033, lượt lỗi 0 | đạt |
| Hiệu năng | Hiệu năng: tìm món | mọi lượt 200 và lớn nhất dưới 1,0 giây | lớn nhất 0.038 giây, trung vị 0.026, lượt lỗi 0 | đạt |
| Hiệu năng | Hiệu năng: chi tiết quán, trúng đệm | mọi lượt 200 và lớn nhất dưới 1,0 giây | lớn nhất 0.029 giây, trung vị 0.023, lượt lỗi 0 | đạt |
| Hiệu năng | Hiệu năng: chi tiết quán, trượt đệm | mọi lượt 200 và lớn nhất dưới 1,0 giây | lớn nhất 0.042 giây, trung vị 0.031, lượt lỗi 0 | đạt |
| Hiệu năng | Hiệu năng: thực đơn, trúng đệm | mọi lượt 200 và lớn nhất dưới 1,0 giây | lớn nhất 0.039 giây, trung vị 0.024, lượt lỗi 0 | đạt |
| Hiệu năng | Hiệu năng: thực đơn, trượt đệm | mọi lượt 200 và lớn nhất dưới 1,0 giây | lớn nhất 0.046 giây, trung vị 0.028, lượt lỗi 0 | đạt |
| Hiệu năng | Hiệu năng: lọc khoảng giá | mọi lượt 200 và lớn nhất dưới 1,0 giây | lớn nhất 0.068 giây, trung vị 0.027, lượt lỗi 0 | đạt |
| Hiệu năng | Hiệu năng: tìm quán | mọi lượt 200 và lớn nhất dưới 1,0 giây | lớn nhất 0.040 giây, trung vị 0.028, lượt lỗi 0 | đạt |
| Hiệu năng | Hiệu năng: kết hợp bộ lọc | mọi lượt 200 và lớn nhất dưới 1,0 giây | lớn nhất 0.099 giây, trung vị 0.030, lượt lỗi 0 | đạt |
| Hiệu năng | Hiệu năng: chi tiết quán mẫu, trúng đệm | mọi lượt 200 và lớn nhất dưới 1,0 giây | lớn nhất 0.038 giây, trung vị 0.022, lượt lỗi 0 | đạt |
| Hiệu năng | Hiệu năng: chi tiết quán mẫu, trượt đệm | mọi lượt 200 và lớn nhất dưới 1,0 giây | lớn nhất 0.054 giây, trung vị 0.026, lượt lỗi 0 | đạt |
| Hiệu năng | Hiệu năng: thực đơn quán mẫu, trúng đệm | mọi lượt 200 và lớn nhất dưới 1,0 giây | lớn nhất 0.044 giây, trung vị 0.023, lượt lỗi 0 | đạt |
| Hiệu năng | Hiệu năng: thực đơn quán mẫu, trượt đệm | mọi lượt 200 và lớn nhất dưới 1,0 giây | lớn nhất 0.163 giây, trung vị 0.027, lượt lỗi 0 | đạt |
