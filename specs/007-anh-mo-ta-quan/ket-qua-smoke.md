# Kết quả smoke tính năng 007 (Phase 6, T093 đến T096)

Ngày chạy: 2026-12-07. Stack dev: `docker compose --profile gateway`. Trước khi chạy, đã bật lại các container sẵn có (`start`) và dựng lại image `restaurant-service`, `api-gateway` (`up -d --build`), vì hai image cũ dựng ngày 2026-12-04, trước mã 007. Không `down`, không xóa volume. Mọi script chạy từ máy host, gọi qua Gateway `http://localhost:8080`.

## Tóm tắt

| Script | Chế độ | Kịch bản | Đạt | Không đạt | Không kiểm được |
|--------|--------|----------|-----|-----------|-----------------|
| `smoke-007.ps1` | host | 55 | 51 | 0 | 4 |
| `smoke-007.ps1` | `-Docker` | 56 | 56 | 0 | 0 |
| `smoke-005.ps1` (hồi quy) | host | 353 | 343 | 0 | 10 |
| `smoke-006.ps1` (hồi quy, lượt 2 sau khi sửa) | host | 226 | 226 | 0 | 0 |

- **Việc chưa đo #5 (SC-001):** đặt ảnh 5 MiB (5 242 880 byte) qua Gateway mất **0,207 giây** ở lượt host và **0,127 giây** ở lượt Docker, mục tiêu dưới 5 giây: **đạt**. Đọc lại ảnh đó công khai mất 0,065 và 0,064 giây, đúng byte (SHA-256).
- **Việc chưa đo #4:** thư mục `/data/restaurant-images/restaurants` được service tự tạo trong volume `food-delivery_restaurant_images` và ghi ảnh được: **đạt**. Chủ thư mục là uid:gid `999:999` (người dùng `app` của container `restaurant-service`), quyền `755`. Không cần sửa `Dockerfile` hay `docker-compose.yml`.
- Không chạy `-WithRedisStop` (sinh viên không cho phép, T090 (f)).

## T093: dữ liệu mẫu

Quá trình chuẩn bị, theo đồng ý riêng của sinh viên:

1. `SEED_PASSWORD` đặt lúc đầu không có chữ số, nên seed dừng ở bước kiểm (thoát 2, chưa ghi gì).
2. Sinh viên đồng ý riêng chạy `clean-test-data.ps1 -Apply -IncludeSample`. Script sao lưu và kiểm `identity_db-20261207-200228.dump`, `restaurant_db-20261207-200228.dump` trong `data/backup/` rồi mới xóa: 22 tài khoản, 19 quán, 212 tệp trong volume (38 giấy tờ, 174 ảnh món, 0 ảnh quán) và 17 khóa đệm. Thoát 0.
3. Seed chạy thật với `SEED_PASSWORD` mới (đọc ở mức User, không in ra).

| Lượt | Thoát | Kết quả |
|------|-------|---------|
| `-WhatIf` | 0 | Có cột `Anh` (`logo+bìa`; quán 12 "không (bị khóa)") và `MoTa` (69 đến 126 ký tự); kiểm dữ liệu trong script đạt; không ghi gì |
| Chạy thật lần 1 | 0 | 11 quán "đã đặt logo, ảnh bìa, mô tả"; quán 12 "quán PENDING bị khóa, cố ý không đặt" |
| Chạy thật lần 2 | 0 | 11 quán "đã đủ, bỏ qua"; món: tạo mới 0 |

`version` sau lần 1 và lần 2 **giống hệt nhau**: quán 1 đến 10 là 5, quán 11 (PAUSED) là 6, quán 12 là 0. Đọc database (chỉ đọc):

| Mã quán | Quán mẫu | Trạng thái | version | logo | bìa | mô tả (ký tự) |
|---------|----------|------------|---------|------|-----|---------------|
| 185–194 | 1 đến 10 | APPROVED/OPEN | 5 | có | có | 80, 88, 85, 88, 76, 76, 126, 69, 72, 71 |
| 195 | 11 | APPROVED/PAUSED | 6 | có | có | 87 |
| 196 | 12 | PENDING | 0 | không | không | không |

Khối "Dữ liệu mẫu" của `smoke-007.ps1` đạt 5/5 ở cả hai lượt:

- danh sách công khai có 11 quán mẫu `hasLogo: true`;
- chi tiết từng quán có `hasCover: true` và mô tả khác `null`, logo và ảnh bìa công khai trả `200`;
- quán 12 không có logo, ảnh bìa hay mô tả; ảnh công khai và chi tiết trả `404`.

## T093: `smoke-007.ps1` chế độ host

55 kịch bản: 51 đạt, 0 không đạt, 4 không kiểm được, 34 giây. Bốn ca không kiểm được đều là "Kho sau …". Ở chế độ host, script đọc `./data/restaurant-images/restaurants`, nhưng service chạy trong Docker nên kho nằm trong volume. Lượt `-Docker` đã kiểm đủ bốn ca này.

Lượt đầu, khối "Chủ quán" dừng giữa chừng vì một **lỗi của chính script**: `Get-AllPages` trả nguyên mảng, nên khi đưa thẳng vào pipeline thì `$_` là cả mảng. Đã sửa bằng cách gán trước rồi mới lọc, không nới kịch bản nào. Lượt chạy lại ghi ở trên. Không phát hiện lỗi mã 007.

| Khối | Tổng | Đạt | Không đạt | Không kiểm được |
|------|------|-----|-----------|-----------------|
| Nền | 12 | 12 | 0 | 0 |
| Dữ liệu mẫu | 5 | 5 | 0 | 0 |
| Chủ quán | 26 | 25 | 0 | 1 |
| Song song | 3 | 2 | 0 | 1 |
| Hiệu năng | 3 | 2 | 0 | 1 |
| Dọn | 6 | 5 | 0 | 1 |

## T094: hồi quy `smoke-005.ps1`, `smoke-006.ps1` (host)

- **`smoke-005.ps1`:** 353 kịch bản, 343 đạt, 0 không đạt. 10 ca không kiểm được, đều là ca đọc kho ảnh món, vì kho nằm trong volume Docker, không phải thư mục host (giống các lần chạy trước). Thư mục con `restaurants/` không ảnh hưởng.
- **`smoke-006.ps1` lượt 1:** 226 kịch bản, 224 đạt, 2 không đạt, cả hai ở khối "Đệm". Hai ca này kiểm khóa `restaurant:detail` và còn cố định phong bì `{"v":1,"data":`. Thực tế là `{"v":2,"data":`, vì 007 đã cố ý nâng phong bì đệm chi tiết quán lên `v` 2 (Phase 2). Đây không phải lỗi mã 007.
- **Sửa theo duyệt của sinh viên:** đổi kỳ vọng của hai ca đó (dòng 809 và 813–814 của `smoke-006.ps1`) sang `{"v":2,"data":`, kể cả tên ca và thông điệp. Kỳ vọng khóa thực đơn giữ nguyên, không đổi gì khác.
- **`smoke-006.ps1` lượt 2 (sau sửa):** **226 kịch bản, 226 đạt, 0 không đạt, 0 không kiểm được**, 275 giây. Ca `Find-Forbidden` đã sửa ở T089 (chi tiết quán có `description` ở gốc) đạt.

## T095: `clean-test-data.ps1` chỉ liệt kê

Chạy sau `smoke-007` host, thoát 0, không xóa gì.

- **Tệp đang có:** giấy tờ volume 32, ảnh món volume 116, **ảnh quán volume 22** (kho con `restaurants/`: 11 quán mẫu × 2), host 0.
- **Thư mục `restaurants`:** không bị coi là tệp ảnh món lạ.
- **Nghi vấn:** 0 tệp mồ côi hay `.part`.
- **Quán thử `smoke7`:** 4 quán sẽ xóa, tham chiếu 8 tệp giấy tờ và **0 tệp ảnh quán**, vì smoke đã dọn ảnh bằng API.
- **Không chạy `-Apply` lần hai:** sinh viên chỉ đồng ý riêng một lần `-Apply -IncludeSample`, trước khi seed.

## T096: `smoke-007.ps1 -Docker`

56 kịch bản, 56 đạt, 39 giây. Đối chiếu kho đạt ở bốn thời điểm:

| Thời điểm | Số tệp và số cột ảnh khác NULL |
|-----------|-------------------------------|
| Sau thay logo | khớp |
| Sau hai tab | 23 |
| Sau ảnh 5 MiB | khớp |
| Sau dọn | 22 |

Cả bốn thời điểm đều không có `.part`. Sau lượt chạy, volume có 22 tệp trong `restaurants/`, đúng bằng ảnh của 11 quán mẫu.

| Khối | Tổng | Đạt | Không đạt | Không kiểm được |
|------|------|-----|-----------|-----------------|
| Nền | 12 | 12 | 0 | 0 |
| Dữ liệu mẫu | 5 | 5 | 0 | 0 |
| Chủ quán | 26 | 26 | 0 | 0 |
| Song song | 3 | 3 | 0 | 0 |
| Hiệu năng | 3 | 3 | 0 | 0 |
| Docker | 1 | 1 | 0 | 0 |
| Dọn | 6 | 6 | 0 | 0 |

## Chi tiết kịch bản (lượt `-Docker`)

| Khối | Kịch bản | Mong đợi | Thực tế | Kết quả |
|------|----------|----------|---------|---------|
| Nền | Nền: flyway_schema_history của restaurant_db | 1,2,3 | 1,2,3 | đạt |
| Nền | Nền: Redis trả PONG | PONG | PONG | đạt |
| Nền | Đăng ký chu quan duyet | 201, roles=[MERCHANT] | 201 | đạt |
| Nền | Đăng nhập chu quan duyet | 200, có accessToken | 200 | đạt |
| Nền | Đăng ký chu quan cho duyet | 201, roles=[MERCHANT] | 201 | đạt |
| Nền | Đăng nhập chu quan cho duyet | 200, có accessToken | 200 | đạt |
| Nền | Đăng nhập Admin có sẵn | 200, roles=[ADMIN] | 200 | đạt |
| Nền | Nền: chủ quán 1 nộp hồ sơ | 201, PENDING | 201 | đạt |
| Nền | Nền: Admin duyệt giấy BUSINESS_LICENSE | 200 | 200 | đạt |
| Nền | Nền: Admin duyệt giấy FOOD_SAFETY_CERTIFICATE | 200 | 200 | đạt |
| Nền | Nền: Admin duyệt quán 1 | 200, APPROVED | 200 | đạt |
| Nền | Nền: chủ quán 2 nộp hồ sơ (để PENDING) | 201, PENDING | 201 | đạt |
| Dữ liệu mẫu | Dữ liệu mẫu: danh sách công khai có 11 quán mẫu hasLogo: true | 11 | 11 (thiếu: ) | đạt |
| Dữ liệu mẫu | Dữ liệu mẫu: mỗi quán mẫu công khai có hasLogo, hasCover, mô tả; logo và ảnh bìa công khai 200 | 11 | 11 | đạt |
| Dữ liệu mẫu | Dữ liệu mẫu: quán 12 PENDING, không logo, không ảnh bìa, không mô tả (đọc DB) | PENDING\|-\|-\|true | PENDING\|-\|-\|true | đạt |
| Dữ liệu mẫu | Dữ liệu mẫu: logo và ảnh bìa công khai của quán 12 là 404 RESTAURANT_NOT_FOUND | 404 404 | 404 404 | đạt |
| Dữ liệu mẫu | Dữ liệu mẫu: chi tiết công khai quán 12 là 404 | 404 | 404 | đạt |
| Chủ quán | Bước 1: GET /restaurants/me có description, hasLogo, hasCover, version | 200, đủ bốn trường, chưa có ảnh | 200 | đạt |
| Chủ quán | Bước 2: PUT logo (JPEG nhỏ) | 200, hasLogo true, version 2 | 200 | đạt |
| Chủ quán | Bước 3: GET logo công khai không token | 200, image/jpeg, public max-age=60, ETag, nosniff | 200 | đạt |
| Chủ quán | Bước 3: byte ảnh công khai đúng tệp đã đặt | 60580AED36052DBFB9B7AC367E3E9438209C1553D5BC093FFF82B35E86EAA508 | 60580AED36052DBFB9B7AC367E3E9438209C1553D5BC093FFF82B35E86EAA508 | đạt |
| Chủ quán | Bước 4: If-None-Match đúng ETag | 304 | 304 | đạt |
| Chủ quán | Chủ quán xem logo của mình | 200, private, no-cache | 200 | đạt |
| Chủ quán | Bước 5: PUT logo với version cũ | 409 STALE_VERSION | 409 STALE_VERSION | đạt |
| Chủ quán | Thay logo bằng ảnh khác | 200 | 200 | đạt |
| Chủ quán | Thay logo: ETag công khai đổi ngay | khác "23240edf-fe91-4ec5-adc2-d88becf41cd4.jpg" | "2644931f-3f40-4048-b3cb-f4d712d7d9e7.jpg" | đạt |
| Chủ quán | Kho sau 'thay logo': số tệp trong restaurants/ khớp số cột ảnh khác NULL, không .part | tệp = cột (23), 0 .part | tệp 23, cột 23, thừa 0, thiếu 0, .part 0 | đạt |
| Chủ quán | Đặt ảnh bìa (PNG) | 200, hasCover true | 200 | đạt |
| Chủ quán | Ảnh bìa công khai | 200, image/png | 200 | đạt |
| Chủ quán | Xóa ảnh bìa | 200, hasCover false | 200 | đạt |
| Chủ quán | Ảnh bìa công khai sau khi xóa | 404 | 404 | đạt |
| Chủ quán | Bước 6: PUT mô tả có \r\n | 200, mô tả "Dòng 1\nDòng 2" | 200 | đạt |
| Chủ quán | Bước 7: chi tiết công khai thấy ngay | 200, mô tả mới, hasLogo true, hasCover false | 200 | đạt |
| Chủ quán | Danh sách công khai: quán thử có hasLogo true, không có description | hasLogo true, không description | có quán: True, hasLogo True, description False | đạt |
| Chủ quán | Bước 8: mô tả chỉ có khoảng trắng nghĩa là xóa | 200, description null | 200 | đạt |
| Chủ quán | Bước 8: chi tiết công khai thấy description null | 200, null | 200 | đạt |
| Chủ quán | Bước 9: xóa ảnh bìa khi chưa có | 200, version giữ 7 | 200 | đạt |
| Chủ quán | Bước 10: tệp chữ đổi đuôi .jpg | 400 VALIDATION_ERROR, lỗi tại image | 400 VALIDATION_ERROR, lỗi tại image | đạt |
| Chủ quán | Bước 11: logo của quán chờ duyệt là 404 cùng thân với quán không tồn tại | 404 RESTAURANT_NOT_FOUND, cùng message | 404 RESTAURANT_NOT_FOUND 'Không tìm thấy ảnh quán' / 404 'Không tìm thấy ảnh quán' | đạt |
| Chủ quán | Bước 12: quán PENDING đặt logo | 409 RESTAURANT_LOCKED | 409 RESTAURANT_LOCKED | đạt |
| Chủ quán | Bước 12: quán PENDING đặt mô tả | 409 RESTAURANT_LOCKED | 409 RESTAURANT_LOCKED | đạt |
| Chủ quán | Bước 12: version quán PENDING không đổi | 0 | 0 | đạt |
| Chủ quán | Gateway: logo công khai với token sai và header giả | 200 | 200 | đạt |
| Song song | Hai tab PUT logo cùng version | đúng một 200 và một 409 STALE_VERSION | mã 200,409; code bên thua STALE_VERSION | đạt |
| Song song | Hai tab: logo đổi đúng một lần (version + 1) | logo khác trước, version 8 | logo khác: True, version 8 | đạt |
| Song song | Kho sau 'hai tab': số tệp trong restaurants/ khớp số cột ảnh khác NULL, không .part | tệp = cột (23), 0 .part | tệp 23, cột 23, thừa 0, thiếu 0, .part 0 | đạt |
| Hiệu năng | Đặt ảnh bìa 5 MiB (5242880 byte) | 200, dưới 5 giây | 200 | đạt |
| Hiệu năng | Ảnh bìa 5 MiB đọc công khai đúng byte | 969C4ABCFD768212BEB9F049AD9E23747F4CA607B5ECFB9EDE7414C4EE1D65F8 | 969C4ABCFD768212BEB9F049AD9E23747F4CA607B5ECFB9EDE7414C4EE1D65F8 | đạt |
| Hiệu năng | Kho sau 'ảnh 5 MiB': số tệp trong restaurants/ khớp số cột ảnh khác NULL, không .part | tệp = cột (24), 0 .part | tệp 24, cột 24, thừa 0, thiếu 0, .part 0 | đạt |
| Docker | Docker: /data/restaurant-images/restaurants có trong volume food-delivery_restaurant_images và chứa ảnh vừa ghi | thư mục có, 2 tệp của quán thử | thư mục: postgres:postgres 755; tệp của quán thử có trong volume: 2/2 | đạt |
| Dọn | Dọn: xóa logo của quán thử | 200 | 200 | đạt |
| Dọn | Dọn: xóa cover của quán thử | 200 | 200 | đạt |
| Dọn | Dọn: xóa mô tả của quán thử | 200, null | 200 | đạt |
| Dọn | Dọn: Admin từ chối quán thử còn PENDING | 200 | 200 | đạt |
| Dọn | Dọn: quán thử không còn cột ảnh khác NULL | 0 | 0 | đạt |
| Dọn | Kho sau 'dọn': số tệp trong restaurants/ khớp số cột ảnh khác NULL, không .part | tệp = cột (22), 0 .part | tệp 22, cột 22, thừa 0, thiếu 0, .part 0 | đạt |
