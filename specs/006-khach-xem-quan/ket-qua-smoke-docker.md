# Kết quả smoke 006-khach-xem-quan: chế độ Docker

Lệnh (2026-12-04, sinh viên cho phép build image và `docker compose up`). Ba service ở máy host đã dừng trước đó; `discovery-server` được khởi động lại để bỏ đăng ký cũ.

```powershell
docker compose restart discovery-server
docker compose --profile gateway up -d --build      # 104 giây, mã thoát 0; ba container healthy sau khoảng 35 giây
.\scripts\smoke-006.ps1 -IncludeRedisDown -MarkdownOut specs/006-khach-xem-quan/ket-qua-smoke-docker.md
```

Script là bản cuối, đã sửa kỳ vọng ca `%ZZ`, giống script của lượt 5 ở máy host. Mã thoát 0, 198 giây.

## Lưu ý

- **Ảnh món mẫu công khai: đạt `200`.** Ở chế độ host ca này "không kiểm được" vì ảnh mẫu nằm trong volume `restaurant_images`.
- **Ca không kiểm được (1):** "Redis dừng: ghi gọi thẳng restaurant-service". Ở chế độ Docker cổng 8084 không publish ra máy host, nên script không gọi thẳng được (đúng `quickstart.md` mục 4). Ca này đạt ở chế độ host: `ket-qua-smoke.md`, lượt 5.
- **Ca `%ZZ`:** cũng như ở máy host, Gateway trả `400`, thân rỗng, không có `Content-Type`. Đây là phản hồi của tầng HTTP trước ứng dụng ở Gateway, **không theo định dạng lỗi chuẩn** của `gateway-http.md` mục 4. Hạn chế đã biết: `docs/tien-do-thiet-ke-csdl.md` mục 16.3 (g).
- **Container `redis` dừng** (T146, đo lần đầu ở chế độ Docker). Ghi trạng thái 3 giây một lần bằng `docker ps`:
  - `food-delivery-redis-1` `Exited` từ khoảng 12:24:15 tới 12:24:21 (giờ máy, UTC+7), rồi `Up (healthy)` lúc 12:24:27.
  - `food-delivery-restaurant-service-1` giữ `Up (healthy)` suốt lượt chạy.
  - Healthcheck của container (`curl -fsS http://localhost:8085/actuator/health`, mỗi 10 giây) chạy lúc 05:24:18 UTC, đúng khi Redis đang dừng, và trả `exit=0`. Kiểm sức khỏe Redis đã tắt (D47), nên container không thành `unhealthy`.
  - Đọc công khai qua Gateway khi Redis dừng đều `200`: danh sách 0,626 giây; chi tiết 0,562; thực đơn 0,596; tìm món 0,595.
  - Đường cần đăng nhập qua Gateway trả `503`; sau khi Redis bật lại thì trả `200`.

## Bảng kết quả (sinh bởi `-MarkdownOut`)

| Khối | Tổng | Đạt | Không đạt | Không kiểm được |
|------|------|-----|-----------|-----------------|
| Nền | 20 | 20 | 0 | 0 |
| Đọc | 44 | 44 | 0 | 0 |
| Ghi | 86 | 86 | 0 | 0 |
| Đệm | 7 | 7 | 0 | 0 |
| Bảo mật | 16 | 16 | 0 | 0 |
| Hiệu năng | 7 | 7 | 0 | 0 |
| Redis dừng | 8 | 7 | 0 | 1 |

**TỔNG KẾT: 188 kịch bản, 187 đạt, 0 không đạt, 1 không kiểm được; 197 giây**

Số đo:

- SC-002 danh sách quán: trung vị 0.030 giây, lớn nhất 0.050 giây (20 lượt, ngưỡng 1,0)
- SC-002 lọc loại hình: trung vị 0.029 giây, lớn nhất 0.056 giây (20 lượt, ngưỡng 1,0)
- SC-002 tìm món: trung vị 0.040 giây, lớn nhất 0.051 giây (20 lượt, ngưỡng 1,0)
- SC-002 chi tiết quán, trúng đệm: trung vị 0.026 giây, lớn nhất 0.043 giây (20 lượt, ngưỡng 1,0)
- SC-002 chi tiết quán, trượt đệm: trung vị 0.036 giây, lớn nhất 0.053 giây (20 lượt, ngưỡng 1,0)
- SC-002 thực đơn, trúng đệm: trung vị 0.032 giây, lớn nhất 0.053 giây (20 lượt, ngưỡng 1,0)
- SC-002 thực đơn, trượt đệm: trung vị 0.028 giây, lớn nhất 0.044 giây (20 lượt, ngưỡng 1,0)
- Redis dừng: danh sách 0.626 giây
- Redis dừng: chi tiết 0.562 giây
- Redis dừng: thực đơn 0.596 giây
- Redis dừng: tìm món 0.595 giây

Tài khoản thử đã tạo (giữ lại trong identity_db):

- smoke6633374.o1@example.com (MERCHANT, id 280, chu quan 1)
- smoke6633374.oa@example.com (MERCHANT, id 281, chu quan se duoc duyet)
- smoke6633374.or@example.com (MERCHANT, id 282, chu quan se bi tu choi)
- smoke6633374.c1@example.com (CUSTOMER, id 283, khach hang)

Mã quán thử trong restaurant_db: 171, 172, 173.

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
| Nền | Nền: Admin duyệt giấy BUSINESS_LICENSE của quán 171 | 200, APPROVED | 200 | đạt |
| Nền | Nền: Admin duyệt giấy FOOD_SAFETY_CERTIFICATE của quán 171 | 200, APPROVED | 200 | đạt |
| Nền | Nền: Admin duyệt quán 1 | 200, APPROVED | 200 | đạt |
| Nền | Nền: quán sẽ được duyệt ở W16 nộp hồ sơ | 201, PENDING | 201 | đạt |
| Nền | Nền: Admin duyệt giấy BUSINESS_LICENSE của quán 172 | 200, APPROVED | 200 | đạt |
| Nền | Nền: Admin duyệt giấy FOOD_SAFETY_CERTIFICATE của quán 172 | 200, APPROVED | 200 | đạt |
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
| Đọc | Story 2: ảnh món mẫu công khai | 200, ảnh | 200 | đạt |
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
| Đọc | Ký tự lạ: GET /dishes?q=%00 | 400 VALIDATION_ERROR tại q (từ khóa rỗng) | mã 400; code VALIDATION_ERROR; lỗi tại q; thân: {"code":"VALIDATION_ERROR","message":"Dữ liệu không hợp lệ","timestamp":"2026-12-04T05:21:44.343412439Z","traceId":"7450680a-cad4-4a07-8604-ed41f2ef1682","errors":[{"field":"q","message":"Từ khóa là bắt buộc"}]} | đạt |
| Đọc | Ký tự lạ: GET /restaurants?cuisine=%00 | 400 VALIDATION_ERROR tại cuisine | mã 400; code VALIDATION_ERROR; lỗi tại cuisine; thân: {"code":"VALIDATION_ERROR","message":"Dữ liệu không hợp lệ","timestamp":"2026-12-04T05:21:44.625733612Z","traceId":"86df01ef-b132-48c4-a98b-9f06ce397c55","errors":[{"field":"cuisine","message":"Loại hình không tồn tại hoặc đã ngừng dùng"}]} | đạt |
| Đọc | Giá hợp lệ: GET /restaurants?minPrice=10000&maxPrice=50000 | 200, mọi quán là tập con của danh sách đầy đủ | mã 200; 10 quán | đạt |
| Đọc | Giá sai: GET /restaurants?minPrice=-1 | 400 VALIDATION_ERROR tại minPrice | mã 400; code VALIDATION_ERROR; lỗi tại minPrice; thân: {"code":"VALIDATION_ERROR","message":"Dữ liệu không hợp lệ","timestamp":"2026-12-04T05:21:45.219567914Z","traceId":"ecd08ee5-23ab-45b0-aff8-8e088bc0e38e","errors":[{"field":"minPrice","message":"Giá thấp nhất phải là số nguyên từ 0, tối đa 18 chữ số"}]} | đạt |
| Đọc | Giá sai: GET /restaurants?minPrice=5&maxPrice=1 (khoảng ngược) | 400 VALIDATION_ERROR tại maxPrice | mã 400; code VALIDATION_ERROR; lỗi tại maxPrice; thân: {"code":"VALIDATION_ERROR","message":"Dữ liệu không hợp lệ","timestamp":"2026-12-04T05:21:45.471278408Z","traceId":"35ca2927-efe0-478d-9596-4e229bc3b3f9","errors":[{"field":"maxPrice","message":"Giá cao nhất không được nhỏ hơn giá thấp nhất"}]} | đạt |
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
| Đệm | Đệm: sau khi đọc, đúng các khóa chi tiết, thực đơn, số thế hệ của quán | restaurant:detail::171, restaurant:gen::171, restaurant:menu::171 | restaurant:detail::171, restaurant:gen::171, restaurant:menu::171 | đạt |
| Đệm | Đệm: thời gian sống chi tiết và thực đơn | trong khoảng 1 đến 600 giây | chi tiết 599, thực đơn 599 | đạt |
| Đệm | Đệm: số thế hệ không có thời gian sống | -1 | -1 | đạt |
| Đệm | Đệm: giá trị là phong bì {"v":1,"data":...} | bắt đầu bằng {"v":1,"data": | {"v":1,"data":{"id":171,"name":"Quan Smo | đạt |
| Đệm | Đệm: bản hỏng bị thay bằng bản đúng và vẫn trả 200 cùng nội dung | 200, nội dung như trước, khóa là phong bì | mã 200; khóa: {"v":1,"data": | đạt |
| Đệm | Đệm: "không tìm thấy" (mã lạ, quán bị từ chối) không tạo khóa | số khóa restaurant:* không đổi (34) | 34 | đạt |
| Đệm | Đệm: danh sách loại hình có khóa cuisine-types::all, TTL không quá 86400 giây | 1 khóa, TTL trong (0, 86400] | TTL 86274 | đạt |
| Bảo mật | Bảo mật: token sai trên đường công khai bị bỏ qua | 200, cùng nội dung như không token | 200 | đạt |
| Bảo mật | Bảo mật: header X-User-Id, X-User-Roles giả bị bỏ qua | 200, cùng nội dung như không token | 200 | đạt |
| Bảo mật | Bảo mật: /restaurants/me không token | 401 | 401 | đạt |
| Bảo mật | Bảo mật: /restaurants/me với header giả, không token | 401 | 401 | đạt |
| Bảo mật | Bảo mật: /restaurants/me với token khách hàng | 403 | 403 | đạt |
| Bảo mật | Bảo mật: /restaurants/me/menu không token | 401 | 401 | đạt |
| Bảo mật | Bảo mật: /restaurants/abc không khớp mẫu công khai, không token | 401 | 401 | đạt |
| Bảo mật | Bảo mật: /restaurants/1a không khớp mẫu công khai, không token | 401 | 401 | đạt |
| Bảo mật | Bảo mật: /restaurants/-1 không khớp mẫu công khai, không token | 401 | 401 | đạt |
| Bảo mật | Bảo mật: /restaurants/171/x không khớp mẫu công khai, không token | 401 | 401 | đạt |
| Bảo mật | Bảo mật: /restaurants/171/menu/x không khớp mẫu công khai, không token | 401 | 401 | đạt |
| Bảo mật | Bảo mật: mã có số 0 đầu (007) | 200, cùng quán (khớp mẫu công khai, không 401) | 200 | đạt |
| Bảo mật | Bảo mật: POST /restaurants/171 (đường công khai chỉ có GET) | 405 METHOD_NOT_ALLOWED | 405 METHOD_NOT_ALLOWED | đạt |
| Bảo mật | Bảo mật: POST /restaurants (đường công khai chỉ có GET) | 405 METHOD_NOT_ALLOWED | 405 METHOD_NOT_ALLOWED | đạt |
| Bảo mật | Bảo mật: POST /dishes?q=pho (đường công khai chỉ có GET) | 405 METHOD_NOT_ALLOWED | 405 METHOD_NOT_ALLOWED | đạt |
| Bảo mật | Bảo mật: đường công khai có header giới hạn tần suất | có X-RateLimit-Remaining | 18 | đạt |
| Hiệu năng | Hiệu năng: danh sách quán | mọi lượt 200 và lớn nhất dưới 1,0 giây | lớn nhất 0.050 giây, trung vị 0.030, lượt lỗi 0 | đạt |
| Hiệu năng | Hiệu năng: lọc loại hình | mọi lượt 200 và lớn nhất dưới 1,0 giây | lớn nhất 0.056 giây, trung vị 0.029, lượt lỗi 0 | đạt |
| Hiệu năng | Hiệu năng: tìm món | mọi lượt 200 và lớn nhất dưới 1,0 giây | lớn nhất 0.051 giây, trung vị 0.040, lượt lỗi 0 | đạt |
| Hiệu năng | Hiệu năng: chi tiết quán, trúng đệm | mọi lượt 200 và lớn nhất dưới 1,0 giây | lớn nhất 0.043 giây, trung vị 0.026, lượt lỗi 0 | đạt |
| Hiệu năng | Hiệu năng: chi tiết quán, trượt đệm | mọi lượt 200 và lớn nhất dưới 1,0 giây | lớn nhất 0.053 giây, trung vị 0.036, lượt lỗi 0 | đạt |
| Hiệu năng | Hiệu năng: thực đơn, trúng đệm | mọi lượt 200 và lớn nhất dưới 1,0 giây | lớn nhất 0.053 giây, trung vị 0.032, lượt lỗi 0 | đạt |
| Hiệu năng | Hiệu năng: thực đơn, trượt đệm | mọi lượt 200 và lớn nhất dưới 1,0 giây | lớn nhất 0.044 giây, trung vị 0.028, lượt lỗi 0 | đạt |
| Redis dừng | Redis dừng: danh sách quán qua Gateway | 200 | 200 | đạt |
| Redis dừng | Redis dừng: chi tiết quán qua Gateway (đọc database, chậm thêm) | 200, đúng quán | 200 | đạt |
| Redis dừng | Redis dừng: thực đơn qua Gateway | 200 | 200 | đạt |
| Redis dừng | Redis dừng: tìm món qua Gateway | 200 | 200 | đạt |
| Redis dừng | Redis dừng: đường cần đăng nhập qua Gateway | 503 | 503 | đạt |
| Redis dừng | Redis dừng: ghi gọi thẳng restaurant-service | 200 | không kiểm được: không gọi thẳng được http://localhost:8084 (mã 0; chế độ Docker không publish cổng 8084) | không kiểm được |
| Redis dừng | Redis dừng: bật lại Redis và chờ trả lời PONG | PONG trong 90 giây | PONG | đạt |
| Redis dừng | Redis bật lại: đường cần đăng nhập qua Gateway trở lại | 200 | 200 | đạt |
