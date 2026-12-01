# Kết quả smoke tính năng 005-thuc-don, chế độ Docker

- Ngày chạy: 2026-12-01.
- Lệnh: `docker compose --profile gateway up -d --build --no-deps --force-recreate api-gateway restaurant-service`, rồi `.\scripts\smoke-005.ps1 -MarkdownOut specs\005-thuc-don\ket-qua-smoke-docker.md` (không đặt `RESTAURANT_IMAGES_DIR`).
- Kết quả: 353 kịch bản, 343 đạt, 0 không đạt, 10 không kiểm được; 181 giây; thoát mã 0.
- Môi trường: api-gateway, identity-service, restaurant-service chạy trong container (profile `gateway`); gọi qua Gateway ở cổng 8080.
- Image: build ngày 2026-11-30 19:18 (giờ máy), sau lần sửa mã chính cuối (16:11); lần dựng này lấy lại từ cache vì nguồn không đổi. Jar trong container khớp nguồn hiện tại: đủ 99 lớp của restaurant-service và 24 lớp của api-gateway, `application.yml` và `V1`, `V2`, `V3` giống nội dung trong kho mã.
- Kho ảnh: `/data/restaurant-images` thuộc `app:app` (uid 999), volume `food-delivery_restaurant_images`, user của container ghi và xóa được.

## Kịch bản bị bỏ qua và cách kiểm thay

Script chỉ kiểm kho ảnh khi thư mục ảnh dùng chung với máy host.

| Bị bỏ qua | Số dòng | Kiểm thay |
|-----------|---------|-----------|
| US1: tệp của món vừa thêm có trong kho; byte đúng ảnh đã gửi | 2 | `ls` volume trước và sau một lần thêm món: 49 lên 50 tệp, tệp mới trùng `dishes.image_url`; `sha256sum` trong volume bằng tệp đã gửi |
| US1, US3: không có tệp mồ côi hay `.part` sau các ca lỗi | 2 | Đối chiếu một lần sau cả lượt: 49 tệp volume bằng đúng 49 `image_url`; 0 mồ côi, 0 thiếu, 0 `.part` (không kiểm riêng ngay sau từng nhóm ca lỗi) |
| US3: ảnh cũ đã bị xóa, ảnh mới có trong kho | 2 | Suy từ phép đối chiếu trên |
| US4: tệp của món xóa mềm được giữ | 1 | 6/6 tệp của món xóa mềm còn trong volume |
| Ảnh món: tệp mất trả `500 IMAGE_FILE_MISSING` qua ba đường | 3 | **Không kiểm thay** ở chế độ Docker (đã đạt ở lượt chạy từ máy host, `ket-qua-smoke.md`) |

Ở chế độ này script không sinh ba dòng phụ của ca tệp mất (đối chiếu kho trước khi xóa, xóa tay tệp, trạng thái món sau đó), nên tổng là 353 thay vì 356.

## Ảnh còn sau khi khởi động lại

Thêm một món kèm ảnh 262 144 byte (quán 123, món 197), Admin duyệt, `docker compose restart restaurant-service`; container `healthy` sau 22 giây. Ảnh công khai và đường chủ quán đều trả `200` đúng byte ngay lần gọi đầu; volume vẫn 50 tệp, `sha256` không đổi.

## Dọn dữ liệu

- Đã xóa (quán 119 đến 123): 35 sự kiện món, 50 món, 50 tệp ảnh trong volume. Sau đó `dishes`, sự kiện món và volume ảnh đều rỗng.
- Còn lại để dọn tay (gồm cả ngày 2026-11-30): 25 tài khoản `smoke5*` trong `identity_db` (mã 199 đến 223); 17 hồ sơ quán thử (mã 107 đến 123), 24 danh mục, 34 dòng giấy tờ, 17 sự kiện nhà hàng. Tệp giấy tờ của quán 119 đến 123 (10 tệp) nằm trong volume `restaurant_documents`; của quán 107 đến 118 nằm trong `data\restaurant-documents` ở máy host.

Phần trên bảng tổng hợp dưới đây thêm tay; từ bảng đó trở xuống do script sinh. Chạy lại `-MarkdownOut` sẽ ghi đè cả tệp.

| Khối | Tổng | Đạt | Không đạt | Không kiểm được |
|------|------|-----|-----------|-----------------|
| Nền | 26 | 26 | 0 | 0 |
| US5 | 41 | 41 | 0 | 0 |
| US1 | 54 | 51 | 0 | 3 |
| US2 | 35 | 35 | 0 | 0 |
| US3 | 44 | 41 | 0 | 3 |
| US4 | 50 | 49 | 0 | 1 |
| US6 | 42 | 42 | 0 | 0 |
| Ảnh món | 39 | 36 | 0 | 3 |
| Bảo mật | 12 | 12 | 0 | 0 |
| Ngoài | 10 | 10 | 0 | 0 |

**TỔNG KẾT: 353 kịch bản, 343 đạt, 0 không đạt, 10 không kiểm được; 181 giây**

Số đo:

- 30 yêu cầu ảnh công khai liên tiếp: 3468 ms, 30/30 mã 200
- SC-001 thêm món kèm ảnh 5 MiB (curl time_total, giây): 0.18278; 0.163123; 0.18391 (ngưỡng 5)
- SC-002: 3 lời gọi từ hàng chờ tới quyết định, tổng 388 ms (không kể lời gọi xem ảnh và lời gọi tìm trang cuối trước đó)

Tài khoản thử đã tạo (giữ lại trong identity_db):

- smoke5807303.o1@example.com (MERCHANT, id 217, chu quan 1)
- smoke5807303.o2@example.com (MERCHANT, id 218, chu quan 2)
- smoke5807303.op@example.com (MERCHANT, id 219, chu quan cho duyet)
- smoke5807303.or@example.com (MERCHANT, id 220, chu quan bi tu choi)
- smoke5807303.on@example.com (MERCHANT, id 221, chu quan chua nop ho so)
- smoke5807303.c1@example.com (CUSTOMER, id 222, khach hang)

Mã quán thử trong restaurant_db: 119, 120, 121, 122.

| Khối | Kịch bản | Mong đợi | Thực tế | Kết quả |
|------|----------|----------|---------|---------|
| Nền | Nền: flyway_schema_history của restaurant_db | 1,2,3 | 1,2,3 | đạt |
| Nền | Nền: tệp thử (PNG, JPEG, PDF, tệp chữ .png, rỗng, 5 MiB, 5 MiB + 1, 7 MiB) | 8 tệp đúng cỡ | 8 tệp | đạt |
| Nền | Đăng ký chu quan 1 (merchant) | 201, roles=[MERCHANT] | 201 | đạt |
| Nền | Đăng nhập chu quan 1 | 200, roles=[MERCHANT], có accessToken | 200 | đạt |
| Nền | Đăng ký chu quan 2 (merchant) | 201, roles=[MERCHANT] | 201 | đạt |
| Nền | Đăng nhập chu quan 2 | 200, roles=[MERCHANT], có accessToken | 200 | đạt |
| Nền | Đăng ký chu quan cho duyet (merchant) | 201, roles=[MERCHANT] | 201 | đạt |
| Nền | Đăng nhập chu quan cho duyet | 200, roles=[MERCHANT], có accessToken | 200 | đạt |
| Nền | Đăng ký chu quan bi tu choi (merchant) | 201, roles=[MERCHANT] | 201 | đạt |
| Nền | Đăng nhập chu quan bi tu choi | 200, roles=[MERCHANT], có accessToken | 200 | đạt |
| Nền | Đăng ký chu quan chua nop ho so (merchant) | 201, roles=[MERCHANT] | 201 | đạt |
| Nền | Đăng nhập chu quan chua nop ho so | 200, roles=[MERCHANT], có accessToken | 200 | đạt |
| Nền | Đăng ký khach hang (customer) | 201, roles=[CUSTOMER] | 201 | đạt |
| Nền | Đăng nhập khach hang | 200, roles=[CUSTOMER], có accessToken | 200 | đạt |
| Nền | Đăng nhập Admin có sẵn | 200, roles=[ADMIN], có accessToken | 200 | đạt |
| Nền | Nền: chu quan 1 nộp hồ sơ | 201, PENDING | 201 | đạt |
| Nền | Nền: Admin duyệt giấy BUSINESS_LICENSE của chu quan 1 | 200, APPROVED | 200 | đạt |
| Nền | Nền: Admin duyệt giấy FOOD_SAFETY_CERTIFICATE của chu quan 1 | 200, APPROVED | 200 | đạt |
| Nền | Nền: Admin duyệt hồ sơ chu quan 1 | 200, APPROVED | 200 | đạt |
| Nền | Nền: chu quan 2 nộp hồ sơ | 201, PENDING | 201 | đạt |
| Nền | Nền: Admin duyệt giấy BUSINESS_LICENSE của chu quan 2 | 200, APPROVED | 200 | đạt |
| Nền | Nền: Admin duyệt giấy FOOD_SAFETY_CERTIFICATE của chu quan 2 | 200, APPROVED | 200 | đạt |
| Nền | Nền: Admin duyệt hồ sơ chu quan 2 | 200, APPROVED | 200 | đạt |
| Nền | Nền: quán chờ duyệt | 201, PENDING | 201 | đạt |
| Nền | Nền: quán sẽ bị từ chối nộp hồ sơ | 201, PENDING | 201 | đạt |
| Nền | Nền: Admin từ chối hồ sơ | 200, REJECTED | 200 | đạt |
| US5 | US5: quán chưa có danh mục | 200 [] | 200 | đạt |
| US5 | US5: tạo 'Món chính' | 201, displayOrder 0, đúng tên | 201 | đạt |
| US5 | US5: tạo 'Đồ uống' | 201, displayOrder 1, đúng tên | 201 | đạt |
| US5 | US5: tạo 'Tráng miệng' | 201, displayOrder 2, đúng tên | 201 | đạt |
| US5 | US5: liệt kê đúng thứ tự | 200, 3 danh mục: Món chính, Đồ uống, Tráng miệng | 200 | đạt |
| US5 | US5: tạo 'MÓN CHÍNH' (chữ hoa có dấu) | 409 CATEGORY_NAME_TAKEN, lỗi tại name | 409 CATEGORY_NAME_TAKEN, lỗi tại name | đạt |
| US5 | US5: tạo 'món chính' | 409 CATEGORY_NAME_TAKEN, lỗi tại name | 409 CATEGORY_NAME_TAKEN, lỗi tại name | đạt |
| US5 | US5: tạo '  Món chính  ' (khoảng trắng hai đầu) | 409 CATEGORY_NAME_TAKEN, lỗi tại name | 409 CATEGORY_NAME_TAKEN, lỗi tại name | đạt |
| US5 | US5: tạo 'ĐỒ UỐNG' khi đã có 'Đồ uống' | 409 CATEGORY_NAME_TAKEN, lỗi tại name | 409 CATEGORY_NAME_TAKEN, lỗi tại name | đạt |
| US5 | US5: tạo 'Ế' | 201 | 201 | đạt |
| US5 | US5: tạo 'ế' khi đã có 'Ế' | 409 CATEGORY_NAME_TAKEN, lỗi tại name | 409 CATEGORY_NAME_TAKEN, lỗi tại name | đạt |
| US5 | US5: chuỗi NFD thử khác chuỗi NFC về mã điểm | dài hơn dạng NFC | 11 so với 9 | đạt |
| US5 | US5: tạo 'Món chính' dạng tổ hợp (NFD) | 409 CATEGORY_NAME_TAKEN, lỗi tại name | 409 CATEGORY_NAME_TAKEN, lỗi tại name | đạt |
| US5 | US5: tạo 'Mon chinh' không dấu là tên khác | 201 | 201 | đạt |
| US5 | US5: quán 2 tạo 'Món chính' | 201, displayOrder 0 | 201 | đạt |
| US5 | US5: tên chỉ khoảng trắng | 400 VALIDATION_ERROR, lỗi tại name | 400 VALIDATION_ERROR, lỗi tại name | đạt |
| US5 | US5: tên 101 ký tự | 400 VALIDATION_ERROR, lỗi tại name | 400 VALIDATION_ERROR, lỗi tại name | đạt |
| US5 | US5 DB: quán 1 có đúng 5 danh mục sau các lần tạo lỗi | 5 | 5 | đạt |
| US5 | US5: đổi tên 'Tráng miệng' thành tên đã có | 409 CATEGORY_NAME_TAKEN, lỗi tại name | 409 CATEGORY_NAME_TAKEN, lỗi tại name | đạt |
| US5 | US5: đổi chữ hoa thường của chính nó | 200, name ĐỒ UỐNG | 200 | đạt |
| US5 | US5: sắp xếp thiếu mã | 409 CATEGORY_LIST_CHANGED | 409 CATEGORY_LIST_CHANGED | đạt |
| US5 | US5: sắp xếp trùng mã | 409 CATEGORY_LIST_CHANGED | 409 CATEGORY_LIST_CHANGED | đạt |
| US5 | US5: sắp xếp thừa mã | 409 CATEGORY_LIST_CHANGED | 409 CATEGORY_LIST_CHANGED | đạt |
| US5 | US5: sắp xếp có mã lạ (không phải 404) | 409 CATEGORY_LIST_CHANGED | 409 CATEGORY_LIST_CHANGED | đạt |
| US5 | US5: sắp xếp có mã của quán khác | 409 CATEGORY_LIST_CHANGED | 409 CATEGORY_LIST_CHANGED | đạt |
| US5 | US5: sắp xếp danh sách đủ | 200, thứ tự mới, displayOrder 0..4 | 200 | đạt |
| US5 | US5: liệt kê sau sắp xếp đúng thứ tự mới | 200, thứ tự mới | 200 | đạt |
| US5 | US5: đổi tên danh mục của quán khác | 404 CATEGORY_NOT_FOUND | 404 CATEGORY_NOT_FOUND | đạt |
| US5 | US5: xóa danh mục của quán khác | 404 CATEGORY_NOT_FOUND | 404 CATEGORY_NOT_FOUND | đạt |
| US5 | US5: đổi tên danh mục không tồn tại | 404 CATEGORY_NOT_FOUND | 404 CATEGORY_NOT_FOUND | đạt |
| US5 | US5: xóa danh mục mã 'abc' | 404 CATEGORY_NOT_FOUND | 404 CATEGORY_NOT_FOUND | đạt |
| US5 | US5 DB: danh mục của quán 2 không đổi | t | t | đạt |
| US5 | US5: xóa danh mục đang có hai món | 204 | 204 | đạt |
| US5 | US5 DB: món đã duyệt còn, mất danh mục, trạng thái, giá, còn/hết không đổi (trạng thái\|giá\|còn\|danh mục\|gửi lại\|xóa) | APPROVED\|55000\|false\|null\|false\|false | APPROVED\|55000\|false\|null\|false\|false | đạt |
| US5 | US5: chủ quán xem món đã duyệt sau khi xóa danh mục | 200, categoryId và categoryName null | 200 | đạt |
| US5 | US5 DB: món chờ duyệt còn, mất danh mục, trạng thái, giá, còn/hết không đổi (trạng thái\|giá\|còn\|danh mục\|gửi lại\|xóa) | PENDING\|55000\|true\|null\|false\|false | PENDING\|55000\|true\|null\|false\|false | đạt |
| US5 | US5: chủ quán xem món chờ duyệt sau khi xóa danh mục | 200, categoryId và categoryName null | 200 | đạt |
| US5 | US5 DB: submitted_at của món chờ duyệt không đổi khi xóa danh mục | 2026-12-01 04:43:52.172764+00 | 2026-12-01 04:43:52.172764+00 | đạt |
| US5 | US5: quán chờ duyệt tạo danh mục | 409 RESTAURANT_STATE_INVALID | 409 RESTAURANT_STATE_INVALID | đạt |
| US5 | US5: quán bị từ chối tạo danh mục | 409 RESTAURANT_STATE_INVALID | 409 RESTAURANT_STATE_INVALID | đạt |
| US5 | US5: chủ quán chưa nộp hồ sơ tạo danh mục | 404 RESTAURANT_NOT_FOUND | 404 RESTAURANT_NOT_FOUND | đạt |
| US1 | US1: thêm món hợp lệ có ảnh PNG | 201, PENDING, available, version 0, categoryName Món chính, tên tiếng Việt đúng | 201 | đạt |
| US1 | US1: DishView không lộ URL hay khóa ảnh | không có image, imageUrl, .png | {"id":150,"version":0,"restaurantId":119,"name":"Bún bò Huế Smoke5 807303","description":"Nước dùng đậm, chả cua","price":55000,"categoryId":22,"categoryName":"Món chính","approvalStatus":"PENDING","reviewNote":null,"reviewedBy":null,"reviewedAt":null,"available":true,"submittedAt":"2026-12-01T04:44:00.184421Z","createdAt":"2026-12-01T04:44:00.184421Z","updatedAt":"2026-12-01T04:44:00.184421Z"} | đạt |
| US1 | US1 DB: submitted_at khác NULL, resubmitted false | true\|false | true\|false | đạt |
| US1 | US1 DB: image_url dạng <uuid>.png | <uuid>.png | 5238cd25-aa1c-4907-89c7-f1caa403cb9e.png | đạt |
| US1 | US1: kho ảnh có tệp của món vừa thêm | tệp có trong kho | không kiểm được: thư mục 'D:\Projects\Project2\Source code\data\restaurant-images' (RESTAURANT_IMAGES_DIR hoặc ./data/restaurant-images) không chứa tệp vừa ghi; service có thể chạy trong Docker (volume) hoặc dùng thư mục khác | không kiểm được |
| US1 | US1: byte trong kho đúng bằng ảnh đã gửi | cùng SHA-256 | không kiểm được: thư mục 'D:\Projects\Project2\Source code\data\restaurant-images' (RESTAURANT_IMAGES_DIR hoặc ./data/restaurant-images) không chứa tệp vừa ghi; service có thể chạy trong Docker (volume) hoặc dùng thư mục khác | không kiểm được |
| US1 | US1: thêm món ảnh JPEG, không danh mục | 201, categoryId null | 201 | đạt |
| US1 | US1 DB: image_url của ảnh JPEG dạng <uuid>.jpg | <uuid>.jpg | b15d758f-9f24-4025-9a99-6eff2026f893.jpg | đạt |
| US1 | US1: ảnh đúng 5 MiB | 201 | 201 | đạt |
| US1 | US1: ảnh 5 MiB + 1 byte | 413 PAYLOAD_TOO_LARGE, lỗi tại image | 413 PAYLOAD_TOO_LARGE, lỗi tại image | đạt |
| US1 | US1: ảnh 7 MiB bị Gateway chặn (route 6 MiB) | 413 PAYLOAD_TOO_LARGE | 413 PAYLOAD_TOO_LARGE | đạt |
| US1 | US1: thiếu ảnh | 400 VALIDATION_ERROR, lỗi tại image | 400 VALIDATION_ERROR, lỗi tại image | đạt |
| US1 | US1: ảnh là PDF | 400 VALIDATION_ERROR, lỗi tại image | 400 VALIDATION_ERROR, lỗi tại image | đạt |
| US1 | US1: tệp chữ đặt tên .png | 400 VALIDATION_ERROR, lỗi tại image | 400 VALIDATION_ERROR, lỗi tại image | đạt |
| US1 | US1: ảnh rỗng | 400 VALIDATION_ERROR, lỗi tại image | 400 VALIDATION_ERROR, lỗi tại image | đạt |
| US1 | US1: ảnh PNG khai báo image/jpeg (mâu thuẫn nội dung) | 400 VALIDATION_ERROR, lỗi tại image | 400 VALIDATION_ERROR, lỗi tại image | đạt |
| US1 | US1: giá '0' | 400 VALIDATION_ERROR, lỗi tại price | 400 VALIDATION_ERROR, lỗi tại price | đạt |
| US1 | US1: giá '-5' | 400 VALIDATION_ERROR, lỗi tại price | 400 VALIDATION_ERROR, lỗi tại price | đạt |
| US1 | US1: giá 'abc' | 400 VALIDATION_ERROR, lỗi tại price | 400 VALIDATION_ERROR, lỗi tại price | đạt |
| US1 | US1: giá '10000001' | 400 VALIDATION_ERROR, lỗi tại price | 400 VALIDATION_ERROR, lỗi tại price | đạt |
| US1 | US1: giá '1.5' | 400 VALIDATION_ERROR, lỗi tại price | 400 VALIDATION_ERROR, lỗi tại price | đạt |
| US1 | US1: giá '99999999999999999999' | 400 VALIDATION_ERROR, lỗi tại price | 400 VALIDATION_ERROR, lỗi tại price | đạt |
| US1 | US1: thiếu giá | 400 VALIDATION_ERROR, lỗi tại price | 400 VALIDATION_ERROR, lỗi tại price | đạt |
| US1 | US1: tên rỗng | 400 VALIDATION_ERROR, lỗi tại name | 400 VALIDATION_ERROR, lỗi tại name | đạt |
| US1 | US1: tên 151 ký tự | 400 VALIDATION_ERROR, lỗi tại name | 400 VALIDATION_ERROR, lỗi tại name | đạt |
| US1 | US1: mô tả 1001 ký tự | 400 VALIDATION_ERROR, lỗi tại description | 400 VALIDATION_ERROR, lỗi tại description | đạt |
| US1 | US1: categoryId của quán khác | 400 VALIDATION_ERROR, lỗi tại categoryId | 400 VALIDATION_ERROR, lỗi tại categoryId | đạt |
| US1 | US1: categoryId không tồn tại | 400 VALIDATION_ERROR, lỗi tại categoryId | 400 VALIDATION_ERROR, lỗi tại categoryId | đạt |
| US1 | US1: categoryId 'abc' | 400 VALIDATION_ERROR, lỗi tại categoryId | 400 VALIDATION_ERROR, lỗi tại categoryId | đạt |
| US1 | US1: gửi JSON thay vì multipart | 415 UNSUPPORTED_MEDIA_TYPE | 415 UNSUPPORTED_MEDIA_TYPE | đạt |
| US1 | US1 DB (SC-003): không món mới sau mọi ca lỗi | 5 | 5 | đạt |
| US1 | Sau 'các ca thêm món lỗi (SC-003)': kho ảnh không có tệp mồ côi hay .part mới | 0 tệp | không kiểm được: thư mục 'D:\Projects\Project2\Source code\data\restaurant-images' (RESTAURANT_IMAGES_DIR hoặc ./data/restaurant-images) không chứa tệp vừa ghi; service có thể chạy trong Docker (volume) hoặc dùng thư mục khác | không kiểm được |
| US1 | US1: tên đúng 150 ký tự, giá 1 | 201 | 201 | đạt |
| US1 | US1: giá 10000000, không mô tả | 201 | 201 | đạt |
| US1 | US1: danh sách món (mã tăng dần, có món vừa tạo) | 200, id tăng dần | 200 | đạt |
| US1 | US1: phân trang mặc định | 200, page 0, size 20 | 200 | đạt |
| US1 | US1: size=101 | 400 VALIDATION_ERROR, lỗi tại size | 400 VALIDATION_ERROR, lỗi tại size | đạt |
| US1 | US1: page=-1 | 400 VALIDATION_ERROR, lỗi tại page | 400 VALIDATION_ERROR, lỗi tại page | đạt |
| US1 | US1: xem một món | 200, đúng mã và tên | 200 | đạt |
| US1 | US1: quán chờ duyệt thêm món | 409 RESTAURANT_STATE_INVALID | 409 RESTAURANT_STATE_INVALID | đạt |
| US1 | US1: quán bị từ chối thêm món | 409 RESTAURANT_STATE_INVALID | 409 RESTAURANT_STATE_INVALID | đạt |
| US1 | US1: chủ quán chưa nộp hồ sơ thêm món | 404 RESTAURANT_NOT_FOUND | 404 RESTAURANT_NOT_FOUND | đạt |
| US1 | US1: quán chờ duyệt xem danh sách món | 409 RESTAURANT_STATE_INVALID | 409 RESTAURANT_STATE_INVALID | đạt |
| US1 | US1: xem món không tồn tại | 404 DISH_NOT_FOUND | 404 DISH_NOT_FOUND | đạt |
| US1 | US1: chủ quán 2 đọc món của quán 1 | 404 DISH_NOT_FOUND | 404 DISH_NOT_FOUND | đạt |
| US1 | US1: thân lỗi giống hệt mã không tồn tại (code, message, errors) | DISH_NOT_FOUND\|Không tìm thấy món\| | DISH_NOT_FOUND\|Không tìm thấy món\| | đạt |
| US1 | US1: chủ quán 2 sửa món của quán 1 | 404 DISH_NOT_FOUND | 404 DISH_NOT_FOUND | đạt |
| US1 | US1: chủ quán 2 xóa món của quán 1 | 404 DISH_NOT_FOUND | 404 DISH_NOT_FOUND | đạt |
| US1 | US1: mã món 'abc' trên đường chủ quán | 404 DISH_NOT_FOUND | 404 DISH_NOT_FOUND | đạt |
| US1 | US1: khách hàng gọi đường chủ quán | 403 FORBIDDEN | 403 FORBIDDEN | đạt |
| US1 | US1: Admin gọi đường chủ quán | 403 FORBIDDEN | 403 FORBIDDEN | đạt |
| US1 | US1: không token | 401 UNAUTHENTICATED | 401 UNAUTHENTICATED | đạt |
| US1 | US1 DB: không món mới sau các ca sai quyền | 7 | 7 | đạt |
| US1 | US1 DB: món của quán 1 không bị quán 2 đổi | PENDING\|0\|false | PENDING\|0\|false | đạt |
| US2 | US2: món vừa tạo có trong hàng chờ, requestType NEW, đúng tên quán | NEW, Quan Smoke5 807303 chu quan 1 | NEW, Quan Smoke5 807303 chu quan 1 | đạt |
| US2 | US2: hàng chờ sắp theo submittedAt rồi id | đúng thứ tự | 8 dòng | đạt |
| US2 | US2: dòng hàng chờ đúng tập trường PendingDishItem (không số điện thoại, địa chỉ) | id,name,price,requestType,restaurantId,restaurantName,submittedAt | id,name,price,requestType,restaurantId,restaurantName,submittedAt | đạt |
| US2 | US2: chi tiết món cho Admin | 200, đủ thông tin quán, requestType NEW | 200 | đạt |
| US2 | US2: ảnh món cho Admin | 200, image/png, inline, ETag | 200 | đạt |
| US2 | US2: duyệt món | 200, APPROVED, reviewedBy, reviewedAt, reviewNote null | 200 | đạt |
| US2 | US2: món đã duyệt rời hàng chờ | không thấy | thấy: False | đạt |
| US2 | US2 DB: đúng một DishApproved, đúng cột | 1\|Dish\|DishApproved\|restaurant-events\|PENDING\|0\|true\|true | 1\|Dish\|DishApproved\|restaurant-events\|PENDING\|0\|true\|true | đạt |
| US2 | US2: payload DishApproved đúng tập trường | dishId,dishName,eventId,occurredAt,ownerId,restaurantId | dishId,dishName,eventId,occurredAt,ownerId,restaurantId | đạt |
| US2 | US2: payload DishApproved đúng giá trị | 155\|119\|217\|Mon Smoke5 807303 US2-duyet | 155\|119\|217\|Mon Smoke5 807303 US2-duyet | đạt |
| US2 | US2 DB: eventId bằng id, occurredAt bằng reviewed_at | true\|true | true\|true | đạt |
| US2 | US2: từ chối không lý do (không thân) | 400 VALIDATION_ERROR, lỗi tại reason | 400 VALIDATION_ERROR, lỗi tại reason | đạt |
| US2 | US2: từ chối lý do rỗng | 400 VALIDATION_ERROR, lỗi tại reason | 400 VALIDATION_ERROR, lỗi tại reason | đạt |
| US2 | US2: từ chối lý do chỉ khoảng trắng | 400 VALIDATION_ERROR, lỗi tại reason | 400 VALIDATION_ERROR, lỗi tại reason | đạt |
| US2 | US2: từ chối lý do 501 ký tự | 400 VALIDATION_ERROR, lỗi tại reason | 400 VALIDATION_ERROR, lỗi tại reason | đạt |
| US2 | US2 DB: món vẫn PENDING sau các lần từ chối lỗi | PENDING\|0 | PENDING\|0 | đạt |
| US2 | US2 DB: không sự kiện cho món chưa được xử lý | 0 | 0 | đạt |
| US2 | US2: từ chối có lý do (tiếng Việt, có khoảng trắng hai đầu) | 200, REJECTED, reviewNote đã cắt khoảng trắng | 200 | đạt |
| US2 | US2 DB: đúng một DishRejected và không sự kiện nào khác | 1 và 1 | 1 và 1 | đạt |
| US2 | US2: payload DishRejected đúng tập trường và lý do | dishId,dishName,eventId,occurredAt,ownerId,reason,restaurantId; Ảnh món không rõ, mô tả sai | dishId,dishName,eventId,occurredAt,ownerId,reason,restaurantId; Ảnh món không rõ, mô tả sai | đạt |
| US2 | US2: chủ quán thấy REJECTED kèm lý do | 200, REJECTED, reviewNote | 200 | đạt |
| US2 | US2: duyệt lại món đã duyệt | 409 ALREADY_PROCESSED | 409 ALREADY_PROCESSED | đạt |
| US2 | US2: từ chối món đã duyệt | 409 ALREADY_PROCESSED | 409 ALREADY_PROCESSED | đạt |
| US2 | US2: duyệt món đã từ chối | 409 ALREADY_PROCESSED | 409 ALREADY_PROCESSED | đạt |
| US2 | US2: từ chối lại món đã từ chối | 409 ALREADY_PROCESSED | 409 ALREADY_PROCESSED | đạt |
| US2 | US2 DB: không sự kiện thêm sau các lần ALREADY_PROCESSED | 1 và 1 | 1 và 1 | đạt |
| US2 | US2 DB: cả bài chỉ thêm đúng hai sự kiện món | 3 | 3 | đạt |
| US2 | US2: duyệt món không tồn tại | 404 DISH_NOT_FOUND | 404 DISH_NOT_FOUND | đạt |
| US2 | US2: chi tiết món mã 'abc' | 404 DISH_NOT_FOUND | 404 DISH_NOT_FOUND | đạt |
| US2 | US2: chủ quán gọi hàng chờ | 403 FORBIDDEN | 403 FORBIDDEN | đạt |
| US2 | US2: khách hàng gọi hàng chờ | 403 FORBIDDEN | 403 FORBIDDEN | đạt |
| US2 | US2: không token gọi hàng chờ | 401 UNAUTHENTICATED | 401 UNAUTHENTICATED | đạt |
| US2 | US2: hàng chờ size=1 | 200, 1 phần tử | 200 | đạt |
| US2 | US2: hàng chờ size=101 | 400 VALIDATION_ERROR, lỗi tại size | 400 VALIDATION_ERROR, lỗi tại size | đạt |
| US2 | US2: hàng chờ page=-1 | 400 VALIDATION_ERROR, lỗi tại page | 400 VALIDATION_ERROR, lỗi tại page | đạt |
| US3 | US3: sửa mô tả món REJECTED | 200, PENDING, reviewNote null, submittedAt mới hơn, version tăng | 200 | đạt |
| US3 | US3 DB: resubmitted true | true | true | đạt |
| US3 | US3: món gửi lại ở cuối hàng chờ, requestType RESUBMISSION | RESUBMISSION, đứng sau món 158, cuối hàng | RESUBMISSION, cuối hàng là món 157 trong 8 dòng | đạt |
| US3 | US3: ảnh công khai của món APPROVED trước khi sửa | 200 | 200 | đạt |
| US3 | US3: sửa tên món APPROVED | 200, PENDING, tên mới | 200 | đạt |
| US3 | US3: ảnh công khai sau khi sửa (tạm ẩn) | 404 DISH_NOT_FOUND | 404 DISH_NOT_FOUND | đạt |
| US3 | US3: sửa chỉ đổi ảnh món APPROVED | 200, PENDING | 200 | đạt |
| US3 | US3 DB: image_url đổi sang tệp .jpg mới | <uuid>.jpg khác khóa cũ | c5b1a82a-917a-40f6-b195-fdcf9289bda8.png -> c6588be1-1bd4-48c7-87fb-8e962b050954.jpg | đạt |
| US3 | US3: ảnh cũ đã bị xóa khỏi kho | tệp không còn trong kho | không kiểm được: thư mục 'D:\Projects\Project2\Source code\data\restaurant-images' (RESTAURANT_IMAGES_DIR hoặc ./data/restaurant-images) không chứa tệp vừa ghi; service có thể chạy trong Docker (volume) hoặc dùng thư mục khác | không kiểm được |
| US3 | US3: ảnh mới có trong kho | tệp có trong kho | không kiểm được: thư mục 'D:\Projects\Project2\Source code\data\restaurant-images' (RESTAURANT_IMAGES_DIR hoặc ./data/restaurant-images) không chứa tệp vừa ghi; service có thể chạy trong Docker (volume) hoặc dùng thư mục khác | không kiểm được |
| US3 | US3: sửa món PENDING | 409 DISH_LOCKED | 409 DISH_LOCKED | đạt |
| US3 | US3 DB: món PENDING không đổi | Mon Smoke5 807303 US3-doi-anh | Mon Smoke5 807303 US3-doi-anh | đạt |
| US3 | US3: sửa món REMOVED | 409 DISH_REMOVED | 409 DISH_REMOVED | đạt |
| US3 | US3: PUT dữ liệu y hệt món APPROVED | 200, vẫn APPROVED, version không đổi | 200 | đạt |
| US3 | US3 DB: món APPROVED không đổi sau PUT y hệt | APPROVED\|55000\|true\|1\|null\|false\|false | APPROVED\|55000\|true\|1\|null\|false\|false | đạt |
| US3 | US3: PUT dữ liệu y hệt món REJECTED | 200, vẫn REJECTED, version không đổi | 200 | đạt |
| US3 | US3 DB: món REJECTED không đổi sau PUT y hệt | REJECTED\|55000\|true\|1\|null\|false\|false | REJECTED\|55000\|true\|1\|null\|false\|false | đạt |
| US3 | US3: version cũ (hai tab) | 409 STALE_VERSION | 409 STALE_VERSION | đạt |
| US3 | US3: thiếu version | 400 VALIDATION_ERROR, lỗi tại version | 400 VALIDATION_ERROR, lỗi tại version | đạt |
| US3 | US3: version 'abc' | 400 VALIDATION_ERROR, lỗi tại version | 400 VALIDATION_ERROR, lỗi tại version | đạt |
| US3 | US3: sửa kèm ảnh 5 MiB + 1 byte | 413 PAYLOAD_TOO_LARGE, lỗi tại image | 413 PAYLOAD_TOO_LARGE, lỗi tại image | đạt |
| US3 | US3: sửa kèm tệp chữ .png | 400 VALIDATION_ERROR, lỗi tại image | 400 VALIDATION_ERROR, lỗi tại image | đạt |
| US3 | US3 DB: món và ảnh không đổi sau các lần sửa lỗi | APPROVED\|1\|5e9117db-77fc-4ddf-93a1-20f7376ff5d0.png | APPROVED\|1\|5e9117db-77fc-4ddf-93a1-20f7376ff5d0.png | đạt |
| US3 | Sau 'các ca sửa món lỗi': kho ảnh không có tệp mồ côi hay .part mới | 0 tệp | không kiểm được: thư mục 'D:\Projects\Project2\Source code\data\restaurant-images' (RESTAURANT_IMAGES_DIR hoặc ./data/restaurant-images) không chứa tệp vừa ghi; service có thể chạy trong Docker (volume) hoặc dùng thư mục khác | không kiểm được |
| US3 | US3: sửa không gửi description thì xóa mô tả | 200, PENDING, description null | 200 | đạt |
| US3 | US3 vòng 1: sửa món bị từ chối | 200, PENDING, reviewNote null | 200 | đạt |
| US3 | US3 vòng 1: món xuất hiện lại trong hàng chờ | RESUBMISSION | RESUBMISSION | đạt |
| US3 | US3 vòng 1: Admin từ chối | 200, REJECTED, lý do mới | 200 | đạt |
| US3 | US3 vòng 2: sửa món bị từ chối | 200, PENDING, reviewNote null | 200 | đạt |
| US3 | US3 vòng 2: món xuất hiện lại trong hàng chờ | RESUBMISSION | RESUBMISSION | đạt |
| US3 | US3 vòng 2: Admin từ chối | 200, REJECTED, lý do mới | 200 | đạt |
| US3 | US3 vòng 3: sửa món bị từ chối | 200, PENDING, reviewNote null | 200 | đạt |
| US3 | US3 vòng 3: món xuất hiện lại trong hàng chờ | RESUBMISSION | RESUBMISSION | đạt |
| US3 | US3 vòng 3: Admin từ chối | 200, REJECTED, lý do mới | 200 | đạt |
| US3 | US3 DB: ba vòng cộng lần dựng cho đúng 4 DishRejected | 4 | 4 | đạt |
| US3 | US3: đổi danh mục món APPROVED | 200, giữ APPROVED, categoryName Tráng miệng | 200 | đạt |
| US3 | US3: đổi danh mục món REJECTED | 200, giữ REJECTED | 200 | đạt |
| US3 | US3: đổi danh mục món PENDING | 409 DISH_LOCKED | 409 DISH_LOCKED | đạt |
| US3 | US3: đổi danh mục món REMOVED | 409 DISH_REMOVED | 409 DISH_REMOVED | đạt |
| US3 | US3: đổi sang danh mục của quán khác | 400 VALIDATION_ERROR, lỗi tại categoryId | 400 VALIDATION_ERROR, lỗi tại categoryId | đạt |
| US3 | US3: đổi sang danh mục không tồn tại | 400 VALIDATION_ERROR, lỗi tại categoryId | 400 VALIDATION_ERROR, lỗi tại categoryId | đạt |
| US3 | US3: đổi sang categoryId 'abc' | 400 VALIDATION_ERROR, lỗi tại categoryId | 400 VALIDATION_ERROR, lỗi tại categoryId | đạt |
| US3 | US3 DB: món không đổi sau ba lần đổi danh mục lỗi | 24\|2 | 24\|2 | đạt |
| US3 | US3: bỏ danh mục (categoryId null) | 200, categoryId null | 200 | đạt |
| US4 | US4: đổi giá món APPROVED | 200, 60000, vẫn APPROVED, version tăng | 200 | đạt |
| US4 | US4 (SC-005): món đổi giá không vào hàng chờ | không thấy | thấy: False | đạt |
| US4 | US4 DB: đổi giá không ghi sự kiện | 1 | 1 | đạt |
| US4 | US4: ảnh công khai vẫn xem được sau đổi giá | 200 | 200 | đạt |
| US4 | US4: đổi đúng giá đang có | 200, version không đổi | 200 | đạt |
| US4 | US4: đổi giá với version cũ | 409 STALE_VERSION | 409 STALE_VERSION | đạt |
| US4 | US4: giá sai '0' | 400 VALIDATION_ERROR, lỗi tại price | 400 VALIDATION_ERROR, lỗi tại price | đạt |
| US4 | US4: giá sai '-1' | 400 VALIDATION_ERROR, lỗi tại price | 400 VALIDATION_ERROR, lỗi tại price | đạt |
| US4 | US4: giá sai '10000001' | 400 VALIDATION_ERROR, lỗi tại price | 400 VALIDATION_ERROR, lỗi tại price | đạt |
| US4 | US4: giá sai 'abc' | 400 VALIDATION_ERROR, lỗi tại price | 400 VALIDATION_ERROR, lỗi tại price | đạt |
| US4 | US4: giá sai '1.5' | 400 VALIDATION_ERROR, lỗi tại price | 400 VALIDATION_ERROR, lỗi tại price | đạt |
| US4 | US4: đổi giá thiếu version | 400 VALIDATION_ERROR, lỗi tại version | 400 VALIDATION_ERROR, lỗi tại version | đạt |
| US4 | US4 DB: giá và version không đổi sau các lần đổi giá lỗi | 60000\|2 | 60000\|2 | đạt |
| US4 | US4: đổi giá món REJECTED (gửi lại) | 200, PENDING, 70000, reviewNote null | 200 | đạt |
| US4 | US4: món đổi giá khi bị từ chối vào hàng chờ loại RESUBMISSION | RESUBMISSION | RESUBMISSION | đạt |
| US4 | US4: đổi giá món PENDING | 409 DISH_LOCKED | 409 DISH_LOCKED | đạt |
| US4 | US4: đổi giá món REMOVED | 409 DISH_REMOVED | 409 DISH_REMOVED | đạt |
| US4 | US4: đặt hết món | 200, available false, vẫn APPROVED, version tăng | 200 | đạt |
| US4 | US4: đặt hết món lần nữa | 200, version không đổi | 200 | đạt |
| US4 | US4: đặt còn món | 200, available true, version tăng | 200 | đạt |
| US4 | US4: đặt còn món lần nữa | 200, version không đổi | 200 | đạt |
| US4 | US4: đặt hết món ở món REJECTED | 200, vẫn REJECTED | 200 | đạt |
| US4 | US4: còn/hết món PENDING | 409 DISH_LOCKED | 409 DISH_LOCKED | đạt |
| US4 | US4: còn/hết món REMOVED | 409 DISH_REMOVED | 409 DISH_REMOVED | đạt |
| US4 | US4: thiếu available | 400 VALIDATION_ERROR, lỗi tại available | 400 VALIDATION_ERROR, lỗi tại available | đạt |
| US4 | US4: available là chuỗi | 400 VALIDATION_ERROR, lỗi tại available | 400 VALIDATION_ERROR, lỗi tại available | đạt |
| US4 | US4: xóa món PENDING | 204 | 204 | đạt |
| US4 | US4 DB: món PENDING còn dòng, deleted_at khác NULL | true\|PENDING | true\|PENDING | đạt |
| US4 | US4: xóa món APPROVED | 204 | 204 | đạt |
| US4 | US4 DB: món APPROVED còn dòng, deleted_at khác NULL | true\|APPROVED | true\|APPROVED | đạt |
| US4 | US4: xóa món REJECTED | 204 | 204 | đạt |
| US4 | US4 DB: món REJECTED còn dòng, deleted_at khác NULL | true\|REJECTED | true\|REJECTED | đạt |
| US4 | US4: xóa món REMOVED | 204 | 204 | đạt |
| US4 | US4 DB: món REMOVED còn dòng, deleted_at khác NULL | true\|REMOVED | true\|REMOVED | đạt |
| US4 | US4: bốn món đã xóa vắng trong danh sách của chủ quán | 0 món | 0 món (duyệt 26 dòng) | đạt |
| US4 | US4: món chờ duyệt đã xóa rời hàng chờ | không thấy | thấy: False | đạt |
| US4 | US4: tệp ảnh của món xóa mềm vẫn được giữ | tệp có trong kho | không kiểm được: thư mục 'D:\Projects\Project2\Source code\data\restaurant-images' (RESTAURANT_IMAGES_DIR hoặc ./data/restaurant-images) không chứa tệp vừa ghi; service có thể chạy trong Docker (volume) hoặc dùng thư mục khác | không kiểm được |
| US4 | US4 sau xóa: chủ quán xem | 404 DISH_NOT_FOUND | 404 DISH_NOT_FOUND | đạt |
| US4 | US4 sau xóa: chủ quán sửa | 404 DISH_NOT_FOUND | 404 DISH_NOT_FOUND | đạt |
| US4 | US4 sau xóa: đổi giá | 404 DISH_NOT_FOUND | 404 DISH_NOT_FOUND | đạt |
| US4 | US4 sau xóa: đổi danh mục | 404 DISH_NOT_FOUND | 404 DISH_NOT_FOUND | đạt |
| US4 | US4 sau xóa: còn/hết món | 404 DISH_NOT_FOUND | 404 DISH_NOT_FOUND | đạt |
| US4 | US4 sau xóa: xóa lại | 404 DISH_NOT_FOUND | 404 DISH_NOT_FOUND | đạt |
| US4 | US4 sau xóa: chủ quán xem ảnh | 404 DISH_NOT_FOUND | 404 DISH_NOT_FOUND | đạt |
| US4 | US4 sau xóa: Admin xem chi tiết | 404 DISH_NOT_FOUND | 404 DISH_NOT_FOUND | đạt |
| US4 | US4 sau xóa: Admin xem ảnh | 404 DISH_NOT_FOUND | 404 DISH_NOT_FOUND | đạt |
| US4 | US4 sau xóa: Admin duyệt món chờ đã xóa | 404 DISH_NOT_FOUND | 404 DISH_NOT_FOUND | đạt |
| US4 | US4 sau xóa: Admin từ chối món chờ đã xóa | 404 DISH_NOT_FOUND | 404 DISH_NOT_FOUND | đạt |
| US4 | US4 sau xóa: Admin gỡ | 404 DISH_NOT_FOUND | 404 DISH_NOT_FOUND | đạt |
| US4 | US4 sau xóa: ảnh công khai | 404 DISH_NOT_FOUND | 404 DISH_NOT_FOUND | đạt |
| US6 | US6: danh sách món APPROVED của quán | 200, chỉ APPROVED, id tăng dần, có món vừa duyệt | 200 | đạt |
| US6 | US6: đúng tập trường AdminRestaurantDishItem | approvalStatus,available,id,name,price,updatedAt | approvalStatus,available,id,name,price,updatedAt | đạt |
| US6 | US6: danh sách không lọc (mọi trạng thái, không món xóa mềm) | 200, totalElements 29 | 200 | đạt |
| US6 | US6: lọc status=PENDING | 200, totalElements 15, chỉ PENDING | 200 | đạt |
| US6 | US6: lọc status=REJECTED | 200, totalElements 6, chỉ REJECTED | 200 | đạt |
| US6 | US6: lọc status=REMOVED | 200, totalElements 2, chỉ REMOVED | 200 | đạt |
| US6 | US6: phân trang size=2 page=1 | 200, 2 phần tử | 200 | đạt |
| US6 | US6: size=101 | 400 VALIDATION_ERROR, lỗi tại size | 400 VALIDATION_ERROR, lỗi tại size | đạt |
| US6 | US6: page=-1 | 400 VALIDATION_ERROR, lỗi tại page | 400 VALIDATION_ERROR, lỗi tại page | đạt |
| US6 | US6: status=XYZ | 400 VALIDATION_ERROR, lỗi tại status | 400 VALIDATION_ERROR, lỗi tại status | đạt |
| US6 | US6: quán không tồn tại | 404 RESTAURANT_NOT_FOUND | 404 RESTAURANT_NOT_FOUND | đạt |
| US6 | US6: mã quán 'abc' | 404 RESTAURANT_NOT_FOUND | 404 RESTAURANT_NOT_FOUND | đạt |
| US6 | US6: quán chưa duyệt, chưa có món | 200, trang rỗng | 200 | đạt |
| US6 | US6: đường chi tiết hồ sơ của 004 vẫn hoạt động | 200, đúng id | 200 | đạt |
| US6 | US6: chi tiết món trước khi gỡ | 200, APPROVED | 200 | đạt |
| US6 | US6: gỡ không lý do | 400 VALIDATION_ERROR, lỗi tại reason | 400 VALIDATION_ERROR, lỗi tại reason | đạt |
| US6 | US6: gỡ lý do chỉ khoảng trắng | 400 VALIDATION_ERROR, lỗi tại reason | 400 VALIDATION_ERROR, lỗi tại reason | đạt |
| US6 | US6: gỡ lý do 501 ký tự | 400 VALIDATION_ERROR, lỗi tại reason | 400 VALIDATION_ERROR, lỗi tại reason | đạt |
| US6 | US6 DB: món không đổi sau các lần gỡ lỗi | APPROVED\|1 | APPROVED\|1 | đạt |
| US6 | US6: ảnh công khai trước khi gỡ | 200 | 200 | đạt |
| US6 | US6: ảnh công khai kèm If-None-Match đúng ETag trước khi gỡ | 304 | 304 | đạt |
| US6 | US6: gỡ món APPROVED kèm lý do | 200, REMOVED, reviewNote, reviewedBy, reviewedAt | 200 | đạt |
| US6 | US6 DB: gỡ món không ghi sự kiện | 25 | 25 | đạt |
| US6 | US6: ảnh công khai ngay sau khi gỡ | 404 DISH_NOT_FOUND | 404 DISH_NOT_FOUND | đạt |
| US6 | US6: ảnh công khai kèm If-None-Match cũ sau khi gỡ (không bao giờ 304) | 404 DISH_NOT_FOUND | 404 DISH_NOT_FOUND | đạt |
| US6 | US6: chủ quán thấy REMOVED kèm lý do ở danh sách | REMOVED, Món vi phạm quy định về nguồn gốc | REMOVED, Món vi phạm quy định về nguồn gốc | đạt |
| US6 | US6: gỡ món PENDING | 409 DISH_STATE_INVALID | 409 DISH_STATE_INVALID | đạt |
| US6 | US6: gỡ món REJECTED | 409 DISH_STATE_INVALID | 409 DISH_STATE_INVALID | đạt |
| US6 | US6: gỡ món đã REMOVED | 409 ALREADY_PROCESSED | 409 ALREADY_PROCESSED | đạt |
| US6 | US6: lý do đầu tiên được giữ sau lần gỡ thứ hai | 200, reviewNote và version không đổi | 200 | đạt |
| US6 | US6: hai curl.exe song song gỡ cùng một món | đúng một 200 và một 409 ALREADY_PROCESSED | mã 200,409; code bên thua ALREADY_PROCESSED | đạt |
| US6 | US6 DB: món gỡ song song | REMOVED\|2 | REMOVED\|2 | đạt |
| US6 | US6: chủ quán sửa món bị gỡ | 409 DISH_REMOVED | 409 DISH_REMOVED | đạt |
| US6 | US6: chủ quán đổi giá món bị gỡ | 409 DISH_REMOVED | 409 DISH_REMOVED | đạt |
| US6 | US6: chủ quán đổi danh mục món bị gỡ | 409 DISH_REMOVED | 409 DISH_REMOVED | đạt |
| US6 | US6: chủ quán đổi còn/hết món bị gỡ | 409 DISH_REMOVED | 409 DISH_REMOVED | đạt |
| US6 | US6: chủ quán xóa mềm món bị gỡ | 204 | 204 | đạt |
| US6 | US6: bán lại bằng cách tạo món mới | 201, mã mới, PENDING | 201 | đạt |
| US6 | US6 DB: món mới resubmitted false | false | false | đạt |
| US6 | US6: chủ quán gọi danh sách theo quán của Admin | 403 FORBIDDEN | 403 FORBIDDEN | đạt |
| US6 | US6: chủ quán gọi đường gỡ | 403 FORBIDDEN | 403 FORBIDDEN | đạt |
| US6 | US6: không token gọi đường gỡ | 401 UNAUTHENTICATED | 401 UNAUTHENTICATED | đạt |
| Ảnh món | Ảnh công khai: món không tồn tại | 404 DISH_NOT_FOUND | 404 DISH_NOT_FOUND | đạt |
| Ảnh món | Ảnh công khai: món PENDING, không token | 404 DISH_NOT_FOUND, cùng thân lỗi với mã không tồn tại | 404 | đạt |
| Ảnh món | Ảnh công khai: món REJECTED, không token | 404 DISH_NOT_FOUND, cùng thân lỗi với mã không tồn tại | 404 | đạt |
| Ảnh món | Ảnh công khai: món REMOVED, không token | 404 DISH_NOT_FOUND, cùng thân lỗi với mã không tồn tại | 404 | đạt |
| Ảnh món | Ảnh công khai: món đã xóa mềm, không token | 404 DISH_NOT_FOUND, cùng thân lỗi với mã không tồn tại | 404 | đạt |
| Ảnh món | Ảnh công khai: mã 'abc' (Gateway không coi là đường công khai) | 401 UNAUTHENTICATED | 401 UNAUTHENTICATED | đạt |
| Ảnh món | Ảnh công khai: món APPROVED không token | 200, byte đúng ảnh đã gửi | 200 | đạt |
| Ảnh món | Ảnh công khai: Content-Type | image/png | image/png | đạt |
| Ảnh món | Ảnh công khai: Cache-Control | public, max-age=60 | public, max-age=60 | đạt |
| Ảnh món | Ảnh công khai: ETag là chuỗi trong nháy | "<uuid>.png" | "6765e30f-dfbb-4284-97ca-0c1a208faed9.png" | đạt |
| Ảnh món | Ảnh công khai: X-Content-Type-Options | nosniff | nosniff | đạt |
| Ảnh món | Ảnh công khai: Content-Security-Policy | default-src 'none'; sandbox | default-src 'none'; sandbox | đạt |
| Ảnh món | Ảnh công khai: Content-Disposition | inline | inline | đạt |
| Ảnh món | Ảnh công khai: mỗi header trên xuất hiện đúng một lần | không lặp | . | đạt |
| Ảnh món | Ảnh công khai: token rác | 200 | 200 | đạt |
| Ảnh món | Ảnh công khai: ảnh JPEG | 200, image/jpeg | 200 | đạt |
| Ảnh món | Ảnh công khai: If-None-Match đúng ETag | 304, không thân, còn ETag và Cache-Control | 304 | đạt |
| Ảnh món | Ảnh công khai: If-None-Match khác | 200 | 200 | đạt |
| Ảnh món | Ảnh công khai: 30 yêu cầu liên tiếp không bị giới hạn tần suất | 30 mã 200, 0 mã 429 | 30 mã 200, 0 mã 429, trong 3468 ms | đạt |
| Ảnh món | Ảnh chủ quán: món PENDING | 200, private, no-cache, nosniff, byte đúng | 200 | đạt |
| Ảnh món | Ảnh chủ quán: món APPROVED | 200, private, no-cache, nosniff, byte đúng | 200 | đạt |
| Ảnh món | Ảnh chủ quán: món REJECTED | 200, private, no-cache, nosniff, byte đúng | 200 | đạt |
| Ảnh món | Ảnh chủ quán: món REMOVED | 200, private, no-cache, nosniff, byte đúng | 200 | đạt |
| Ảnh món | Ảnh chủ quán: If-None-Match đúng ETag | 304 | 304 | đạt |
| Ảnh món | Ảnh chủ quán: chủ quán 2 | 404 DISH_NOT_FOUND | 404 DISH_NOT_FOUND | đạt |
| Ảnh món | Ảnh chủ quán: món đã xóa mềm | 404 DISH_NOT_FOUND | 404 DISH_NOT_FOUND | đạt |
| Ảnh món | Ảnh chủ quán: khách hàng | 403 FORBIDDEN | 403 FORBIDDEN | đạt |
| Ảnh món | Ảnh chủ quán: không token | 401 UNAUTHENTICATED | 401 UNAUTHENTICATED | đạt |
| Ảnh món | Ảnh Admin: món PENDING | 200, private, no-cache | 200 | đạt |
| Ảnh món | Ảnh Admin: món REJECTED | 200, private, no-cache | 200 | đạt |
| Ảnh món | Ảnh Admin: món REMOVED | 200, private, no-cache | 200 | đạt |
| Ảnh món | Ảnh Admin: chủ quán gọi | 403 FORBIDDEN | 403 FORBIDDEN | đạt |
| Ảnh món | Ảnh Admin: không token | 401 UNAUTHENTICATED | 401 UNAUTHENTICATED | đạt |
| Ảnh món | Ảnh công khai: POST không token qua Gateway | 405 METHOD_NOT_ALLOWED | 405 METHOD_NOT_ALLOWED | đạt |
| Ảnh món | Ảnh công khai: PUT không token qua Gateway | 405 METHOD_NOT_ALLOWED | 405 METHOD_NOT_ALLOWED | đạt |
| Ảnh món | Ảnh công khai: DELETE không token qua Gateway | 405 METHOD_NOT_ALLOWED | 405 METHOD_NOT_ALLOWED | đạt |
| Bảo mật | Bảo mật: token chủ quán + header giả ADMIN gọi hàng chờ | 403 FORBIDDEN | 403 FORBIDDEN | đạt |
| Bảo mật | Bảo mật: token chủ quán 2 + X-User-Id của chủ quán 1 chỉ thấy món của quán 2 | 200, totalElements 1 (lớn hơn 0), mọi món thuộc quán 2 | 200 | đạt |
| Bảo mật | Bảo mật: token chủ quán + header giả gọi danh sách món của mình | 200, mọi món thuộc quán 1 | 200 | đạt |
| Bảo mật | Bảo mật: không token + header giả ADMIN | 401 UNAUTHENTICATED | 401 UNAUTHENTICATED | đạt |
| Bảo mật | Bảo mật: payload JWT đã bị sửa vai trò | payload đổi | đổi: True | đạt |
| Bảo mật | Bảo mật: JWT sửa payload gọi đường Admin | 401 UNAUTHENTICATED | 401 UNAUTHENTICATED | đạt |
| Bảo mật | Bảo mật: khách hàng gọi đường chủ quán (thêm món) | 403 FORBIDDEN | 403 FORBIDDEN | đạt |
| Bảo mật | Bảo mật: khách hàng gọi đường Admin (duyệt) | 403 FORBIDDEN | 403 FORBIDDEN | đạt |
| Bảo mật | Bảo mật: chủ quán tự duyệt món của mình | 403 FORBIDDEN | 403 FORBIDDEN | đạt |
| Bảo mật | Bảo mật: Admin gọi đường danh mục của chủ quán | 403 FORBIDDEN | 403 FORBIDDEN | đạt |
| Bảo mật | Bảo mật: không token thêm món | 401 UNAUTHENTICATED | 401 UNAUTHENTICATED | đạt |
| Bảo mật | Bảo mật DB: món thử không đổi trạng thái | PENDING | PENDING | đạt |
| Ngoài | Ngoài: quán tạm ngưng nhận đơn | 200, PAUSED | 200 | đạt |
| Ngoài | Ngoài (C7): tạm ngưng vẫn thêm món | 201 | 201 | đạt |
| Ngoài | Ngoài (C7): tạm ngưng vẫn đổi giá | 200, giá mới | 200 | đạt |
| Ngoài | Ngoài (C7): tạm ngưng vẫn tạo danh mục | 201 | 201 | đạt |
| Ngoài | Ngoài: hai curl.exe song song duyệt cùng một món | đúng một 200 và một 409 ALREADY_PROCESSED | mã 200,409; code bên thua ALREADY_PROCESSED | đạt |
| Ngoài | Ngoài DB: đúng một DishApproved sau hai lần duyệt song song | 1 và 1 | 1 và 1 | đạt |
| Ngoài | Ngoài (SC-001) lần 1: thêm món kèm ảnh 5 MiB dưới 5 giây | 201 trong dưới 5 giây (đo 0.18278 giây) | 201 | đạt |
| Ngoài | Ngoài (SC-001) lần 2: thêm món kèm ảnh 5 MiB dưới 5 giây | 201 trong dưới 5 giây (đo 0.163123 giây) | 201 | đạt |
| Ngoài | Ngoài (SC-001) lần 3: thêm món kèm ảnh 5 MiB dưới 5 giây | 201 trong dưới 5 giây (đo 0.18391 giây) | 201 | đạt |
| Ngoài | Ngoài (SC-002): hàng chờ, chi tiết, quyết định bằng đúng 3 lời gọi | 3 lời gọi: 200, 200, 200 APPROVED | 3 lời gọi: 200, 200, 200 APPROVED | đạt |
| Ảnh món | Tệp mất: tải qua đường chủ quán | 500 IMAGE_FILE_MISSING, không lộ đường dẫn | không kiểm được: thư mục 'D:\Projects\Project2\Source code\data\restaurant-images' (RESTAURANT_IMAGES_DIR hoặc ./data/restaurant-images) không chứa tệp vừa ghi; service có thể chạy trong Docker (volume) hoặc dùng thư mục khác | không kiểm được |
| Ảnh món | Tệp mất: tải qua đường Admin | 500 IMAGE_FILE_MISSING, không lộ đường dẫn | không kiểm được: thư mục 'D:\Projects\Project2\Source code\data\restaurant-images' (RESTAURANT_IMAGES_DIR hoặc ./data/restaurant-images) không chứa tệp vừa ghi; service có thể chạy trong Docker (volume) hoặc dùng thư mục khác | không kiểm được |
| Ảnh món | Tệp mất: tải qua đường công khai | 500 IMAGE_FILE_MISSING, không lộ đường dẫn | không kiểm được: thư mục 'D:\Projects\Project2\Source code\data\restaurant-images' (RESTAURANT_IMAGES_DIR hoặc ./data/restaurant-images) không chứa tệp vừa ghi; service có thể chạy trong Docker (volume) hoặc dùng thư mục khác | không kiểm được |
