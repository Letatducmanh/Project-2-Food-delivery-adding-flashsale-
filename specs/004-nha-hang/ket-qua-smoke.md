# Kết quả smoke tính năng 004-nha-hang

- Ngày chạy: 2026-11-25.
- Lệnh: `.\scripts\smoke-004.ps1 -MarkdownOut specs\004-nha-hang\ket-qua-smoke.md`, chạy một lần.
- Kết quả: 299 kịch bản, 299 đạt, 0 không đạt, 0 không kiểm được; 141 giây; thoát mã 0.
- Điều kiện chạy: hạ tầng Docker và ba service (api-gateway, identity-service, restaurant-service) chạy từ máy host, gọi qua Gateway thật ở cổng 8080; Eureka có đúng một instance `RESTAURANT-SERVICE` trạng thái `UP`, `ipAddr` `172.31.112.1` (theo dòng kết quả T094 trong `tasks.md` và mục 12.1 của `docs/tien-do-thiet-ke-csdl.md`).
- Ghi chú: tiêu đề và bốn dòng trên thêm tay; bảng kịch bản và các dòng sau đó do `scripts/smoke-004.ps1 -MarkdownOut` sinh. Chạy lại `-MarkdownOut` sẽ ghi đè cả tệp này và mất phần thêm tay.

| Kịch bản | Mã HTTP mong đợi | Thực tế | Kết quả |
|----------|------------------|---------|---------|
| Đăng ký chu quan 1 (merchant) | 201, roles=[MERCHANT] | 201 | đạt |
| Đăng nhập chu quan 1 | 200, roles=[MERCHANT], có accessToken | 200 | đạt |
| Đăng ký chu quan 2 (merchant) | 201, roles=[MERCHANT] | 201 | đạt |
| Đăng nhập chu quan 2 | 200, roles=[MERCHANT], có accessToken | 200 | đạt |
| Đăng ký chu quan 3 (do gio SC-001) (merchant) | 201, roles=[MERCHANT] | 201 | đạt |
| Đăng nhập chu quan 3 (do gio SC-001) | 200, roles=[MERCHANT], có accessToken | 200 | đạt |
| Đăng ký khach hang (customer) | 201, roles=[CUSTOMER] | 201 | đạt |
| Đăng nhập khach hang | 200, roles=[CUSTOMER], có accessToken | 200 | đạt |
| Đăng nhập Admin có sẵn | 200, roles=[ADMIN], có accessToken | 200 | đạt |
| Dữ liệu nền sẵn sàng (3 chủ quán, 1 khách hàng, Admin đều có token) | đủ 5 token | đủ 5 token | đạt |
| US6: GET /cuisine-types không token | 200, 12 phần tử, displayOrder 1 đến 12 theo thứ tự | 200 | đạt |
| US6: GET /cuisine-types kèm token rác (Bearer rac) | 200, 12 phần tử (Gateway bỏ qua token ở đường công khai) | 200 | đạt |
| US6: POST /cuisine-types | 405 METHOD_NOT_ALLOWED | 405 | đạt |
| US1: chủ quán 1 xem hồ sơ khi chưa nộp | 404 RESTAURANT_NOT_FOUND | 404 | đạt |
| US1: nộp hồ sơ hợp lệ (chủ quán 1, SĐT có dấu cách, cuisineIds 2 rồi 1) | 201, PENDING, PAUSED, phone 0901234567, cuisines [2 position 1, 1 position 2], hai giấy PENDING, ownerId đúng | 201 | đạt |
| US1: chủ quán 1 xem hồ sơ sau khi nộp | 200, đúng id, PENDING | 200 | đạt |
| DB: restaurant_documents của hồ sơ 96 (file_url dạng <uuid>.pdf/.png, không chứa tên gốc hay đường dẫn) | hai hàng PENDING đúng loại, tên, cỡ, file_url | 2 hàng đúng | đạt |
| DB: restaurants của hồ sơ 96 sau khi nộp | PENDING\|PAUSED\|<version> | PENDING\|PAUSED\|0 | đạt |
| DB: outbox_events của hồ sơ 96 sau khi nộp | 0 (nộp hồ sơ không ghi sự kiện) | 0 | đạt |
| US1: kho tệp có đúng hai tệp mới, tên bằng file_url trong DB | 7d2d5509-703e-4214-9099-799873384cec.pdf, e9e62bc4-b79d-495c-8ef0-52a581fe2484.png | 7d2d5509-703e-4214-9099-799873384cec.pdf, e9e62bc4-b79d-495c-8ef0-52a581fe2484.png | đạt |
| US1: chủ quán 1 nộp lần hai | 409 RESTAURANT_ALREADY_EXISTS | 409 | đạt |
| SC-003 sau ca lỗi 'nộp lần hai': số hàng restaurants\|restaurant_documents\|outbox_events của chủ quán không đổi | 1\|2\|0 | 1\|2\|0 | đạt |
| SC-003 sau ca lỗi 'nộp lần hai': kho tệp không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| US1: thiếu foodSafetyCertificate | 400 VALIDATION_ERROR, lỗi tại foodSafetyCertificate | 400 | đạt |
| SC-003 sau ca lỗi 'thiếu foodSafetyCertificate': số hàng restaurants\|restaurant_documents\|outbox_events của chủ quán không đổi | 0\|0\|0 | 0\|0\|0 | đạt |
| SC-003 sau ca lỗi 'thiếu foodSafetyCertificate': kho tệp không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| US1: name rỗng, phone=090123, không có cuisineIds | 400 VALIDATION_ERROR, lỗi tại name, phone, cuisineIds | 400 | đạt |
| SC-003 sau ca lỗi 'name rỗng, phone sai, không cuisineIds': số hàng restaurants\|restaurant_documents\|outbox_events của chủ quán không đổi | 0\|0\|0 | 0\|0\|0 | đạt |
| SC-003 sau ca lỗi 'name rỗng, phone sai, không cuisineIds': kho tệp không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| US1: cuisineIds ba mã (1, 2, 3) | 400 VALIDATION_ERROR, lỗi tại cuisineIds | 400 | đạt |
| SC-003 sau ca lỗi 'cuisineIds ba mã (1, 2, 3)': số hàng restaurants\|restaurant_documents\|outbox_events của chủ quán không đổi | 0\|0\|0 | 0\|0\|0 | đạt |
| SC-003 sau ca lỗi 'cuisineIds ba mã (1, 2, 3)': kho tệp không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| US1: cuisineIds trùng mã (1, 1) | 400 VALIDATION_ERROR, lỗi tại cuisineIds | 400 | đạt |
| SC-003 sau ca lỗi 'cuisineIds trùng mã (1, 1)': số hàng restaurants\|restaurant_documents\|outbox_events của chủ quán không đổi | 0\|0\|0 | 0\|0\|0 | đạt |
| SC-003 sau ca lỗi 'cuisineIds trùng mã (1, 1)': kho tệp không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| US1: cuisineIds mã 999 không tồn tại | 400 VALIDATION_ERROR, lỗi tại cuisineIds | 400 | đạt |
| SC-003 sau ca lỗi 'cuisineIds mã 999 không tồn tại': số hàng restaurants\|restaurant_documents\|outbox_events của chủ quán không đổi | 0\|0\|0 | 0\|0\|0 | đạt |
| SC-003 sau ca lỗi 'cuisineIds mã 999 không tồn tại': kho tệp không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| US1: businessLicense là gia.pdf (đuôi pdf, nội dung chữ) | 400 VALIDATION_ERROR, lỗi tại businessLicense (kiểm theo nội dung) | 400 | đạt |
| SC-003 sau ca lỗi 'businessLicense là gia.pdf': số hàng restaurants\|restaurant_documents\|outbox_events của chủ quán không đổi | 0\|0\|0 | 0\|0\|0 | đạt |
| SC-003 sau ca lỗi 'businessLicense là gia.pdf': kho tệp không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| US1: businessLicense là PDF thật nhưng khai báo image/png | 400 VALIDATION_ERROR, lỗi tại businessLicense (khai báo mâu thuẫn nội dung) | 400 | đạt |
| SC-003 sau ca lỗi 'businessLicense khai báo sai loại': số hàng restaurants\|restaurant_documents\|outbox_events của chủ quán không đổi | 0\|0\|0 | 0\|0\|0 | đạt |
| SC-003 sau ca lỗi 'businessLicense khai báo sai loại': kho tệp không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| US1: businessLicense là lon.pdf (10 MiB + 1 byte, đầu %PDF-) | 413 PAYLOAD_TOO_LARGE, lỗi tại businessLicense | 413 | đạt |
| SC-003 sau ca lỗi 'businessLicense 10 MiB + 1 byte': số hàng restaurants\|restaurant_documents\|outbox_events của chủ quán không đổi | 0\|0\|0 | 0\|0\|0 | đạt |
| SC-003 sau ca lỗi 'businessLicense 10 MiB + 1 byte': kho tệp không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| US1: token khách hàng gọi POST /restaurants/me | 403 FORBIDDEN | 403 | đạt |
| US1: token Admin gọi POST /restaurants/me | 403 FORBIDDEN | 403 | đạt |
| US1: không token gọi POST /restaurants/me | 401 UNAUTHENTICATED | 401 | đạt |
| US1: nộp hồ sơ hợp lệ (chủ quán 2, SĐT dấu chấm, một loại hình, PNG làm giấy phép, PDF làm giấy ATTP) | 201, PENDING, phone 0987654321, một loại hình id 3 position 1, hai giấy PENDING | 201 | đạt |
| US2: token chủ quán gọi GET /admin/restaurants/pending | 403 FORBIDDEN | 403 | đạt |
| US2: token khách hàng gọi GET /admin/restaurants/pending | 403 FORBIDDEN | 403 | đạt |
| US2: token chủ quán gọi POST /admin/restaurants/{id}/approve | 403 FORBIDDEN | 403 | đạt |
| US2: hàng chờ với size=101 | 400 VALIDATION_ERROR | 400 | đạt |
| US2: hồ sơ 96 có trong hàng chờ (tìm theo id qua các trang), tên, ownerId, documentCounts đúng | thấy; name, ownerId đúng; pending=2, approved=0, rejected=0 | thấy (2 hồ sơ qua 1 trang); pending=2 approved=0 rejected=0 | đạt |
| US2: hàng chờ sắp theo submittedAt tăng dần (rồi id) trên các trang đã duyệt | đúng thứ tự | 2 hồ sơ qua 1 trang | đạt |
| US2: hồ sơ 97 có trong hàng chờ | thấy | thấy (2 hồ sơ qua 1 trang); pending=2 approved=0 rejected=0 | đạt |
| US2: Admin xem chi tiết hồ sơ chủ quán 1 | 200, đúng id, PENDING, hai giấy, ownerId đúng | 200 | đạt |
| US2: Admin xem chi tiết hồ sơ không tồn tại | 404 RESTAURANT_NOT_FOUND | 404 | đạt |
| US2: Admin tải tệp gpkd.pdf | 200, Content-Type đúng, Content-Disposition attachment filename*, nosniff, Cache-Control private no-store, SHA-256 khớp tệp đã nộp | 200 | đạt |
| US2: Admin tải tệp attp.png | 200, Content-Type đúng, Content-Disposition attachment filename*, nosniff, Cache-Control private no-store, SHA-256 khớp tệp đã nộp | 200 | đạt |
| US2: chủ quán 1 tải lại giấy phép của mình | 200, SHA-256 khớp tệp đã nộp | 200 | đạt |
| US2: Admin tải giấy không tồn tại | 404 DOCUMENT_NOT_FOUND | 404 | đạt |
| US2: duyệt hồ sơ khi cả hai giấy còn PENDING | 409 DOCUMENTS_NOT_APPROVED, errors[] nêu loại giấy chưa đạt | 409 | đạt |
| DB: sau duyệt bị chặn, hồ sơ 96 không đổi (trạng thái và version như lúc nộp) và không có sự kiện | PENDING\|PAUSED\|0 và 0 sự kiện | PENDING\|PAUSED\|0 và 0 sự kiện | đạt |
| US2: từ chối giấy với reason trống | 400 VALIDATION_ERROR, lỗi tại reason | 400 | đạt |
| US2: từ chối giấy với reason 501 ký tự | 400 VALIDATION_ERROR, lỗi tại reason | 400 | đạt |
| DB: giấy 276 vẫn PENDING sau hai lần từ chối sai | PENDING | PENDING | đạt |
| US2: duyệt giấy phép kinh doanh (chủ quán 1) | 200, DocumentView APPROVED, reviewedBy có giá trị | 200 | đạt |
| US2: duyệt giấy ATTP (chủ quán 1) | 200, DocumentView APPROVED | 200 | đạt |
| US2: duyệt lại giấy đã duyệt | 409 ALREADY_PROCESSED | 409 | đạt |
| US2: từ chối giấy đã duyệt | 409 ALREADY_PROCESSED | 409 | đạt |
| DB: xử lý giấy không ghi sự kiện (hồ sơ 96) | 0 sự kiện | 0 | đạt |
| US2: duyệt hồ sơ chủ quán 1 khi cả hai giấy đã APPROVED | 200, APPROVED, reviewedBy có giá trị, reviewNote null, operatingStatus PAUSED | 200 | đạt |
| DB: hồ sơ 96 có đúng một RestaurantApproved và không sự kiện nào khác | 1 và 1 | 1 và 1 | đạt |
| DB: RestaurantApproved của hồ sơ 96 có status, topic, aggregate_type, payload đúng hợp đồng | PENDING\|restaurant-events\|Restaurant\|96\|186\|eventId-ok | PENDING\|restaurant-events\|Restaurant\|96\|186\|eventId-ok | đạt |
| DB: payload RestaurantApproved không chứa số điện thoại hay tên tệp | 0 | 0 | đạt |
| US2: duyệt lại hồ sơ đã duyệt | 409 ALREADY_PROCESSED | 409 | đạt |
| US2: từ chối hồ sơ đã duyệt | 409 ALREADY_PROCESSED | 409 | đạt |
| DB: sau các lần duyệt hoặc từ chối bị chặn, hồ sơ 96 vẫn đúng một sự kiện | 1 | 1 | đạt |
| DB: restaurants của hồ sơ 96 sau khi duyệt | APPROVED\|PAUSED\| | APPROVED\|PAUSED\|1 | đạt |
| US2: chủ quán 1 xem hồ sơ sau khi được duyệt | 200, APPROVED, PAUSED, hai giấy APPROVED | 200 | đạt |
| US2: hồ sơ 96 đã duyệt không còn trong hàng chờ | không thấy | không thấy (1 hồ sơ qua 1 trang) | đạt |
| US2: từ chối giấy ATTP hợp lệ (chủ quán 2) | 200, DocumentView REJECTED kèm lý do | 200 | đạt |
| US2: chi tiết hồ sơ chủ quán 2 sau khi từ chối một giấy | 200, hồ sơ vẫn PENDING, giấy ATTP REJECTED | 200 | đạt |
| DB: từ chối giấy không ghi sự kiện (hồ sơ 97) | 0 sự kiện | 0 | đạt |
| US2: từ chối hồ sơ với reason trống | 400 VALIDATION_ERROR, lỗi tại reason | 400 | đạt |
| US2: từ chối hồ sơ chủ quán 2 kèm lý do | 200, REJECTED, reviewNote là lý do, reviewedBy có giá trị | 200 | đạt |
| DB: hồ sơ 97 có đúng một RestaurantRejected và không sự kiện nào khác | 1 và 1 | 1 và 1 | đạt |
| DB: RestaurantRejected của hồ sơ 97 có payload đúng hợp đồng (kèm reason) | PENDING\|restaurant-events\|97\|187\|Dia chi khong khop giay phep | PENDING\|restaurant-events\|97\|187\|Dia chi khong khop giay phep | đạt |
| US2: từ chối lại hồ sơ đã từ chối | 409 ALREADY_PROCESSED | 409 | đạt |
| US2: duyệt hồ sơ đã bị từ chối | 409 ALREADY_PROCESSED | 409 | đạt |
| DB: sau các thao tác bị chặn, hồ sơ 97 vẫn đúng một sự kiện | 1 | 1 | đạt |
| US2: chủ quán 2 xem hồ sơ sau khi bị từ chối | 200, REJECTED, reviewNote là lý do | 200 | đạt |
| US2: hồ sơ 97 đã từ chối không còn trong hàng chờ | không thấy | không thấy (0 hồ sơ qua 1 trang) | đạt |
| DB: restaurant_documents của hồ sơ 97 (file_url dạng <uuid>.png/.pdf, không chứa tên gốc) | hai hàng đúng, giấy ATTP REJECTED | 2 hàng đúng | đạt |
| DB: restaurant_documents của hồ sơ 96 sau khi duyệt (file_url không đổi, không chứa tên gốc) | hai hàng APPROVED đúng | 2 hàng đúng | đạt |
| Kho tệp sau toàn bộ US1 và US2: không có tệp mồ côi hay .part mới (mọi tệp mới đều là file_url của hồ sơ trong lượt này) | 0 tệp | 0 tệp:  | đạt |
| SC-001 nộp hồ sơ hai tệp PDF 5 MiB (chủ quán 3) dưới 5 giây | 201 và dưới 5000 ms | mã 201; Measure-Command 519 ms; curl time_total 420 ms; ngưỡng dưới 5000 ms | đạt |
| SC-010 GET /cuisine-types (12 phần tử) dưới 1 giây | 200, 12 phần tử, dưới 1000 ms | mã 200; 12 phần tử; Measure-Command 121 ms; curl time_total 26 ms; ngưỡng dưới 1000 ms | đạt |
| SC-002 lời gọi 1/7: hàng chờ (một trang) có hồ sơ chủ quán 3 | thấy hồ sơ ở trang đầu | thấy; pending=2 | đạt |
| SC-002 lời gọi 2/7: chi tiết hồ sơ chủ quán 3 | 200, PENDING, hai giấy | 200 | đạt |
| SC-002 lời gọi 3/7: tải tệp giấy BUSINESS_LICENSE (5 MiB) | 200, SHA-256 khớp tệp 5 MiB đã nộp | 200 | đạt |
| SC-002 lời gọi 4/7: tải tệp giấy FOOD_SAFETY_CERTIFICATE (5 MiB) | 200, SHA-256 khớp tệp 5 MiB đã nộp | 200 | đạt |
| SC-002 lời gọi 5/7: duyệt giấy BUSINESS_LICENSE | 200, APPROVED | 200 | đạt |
| SC-002 lời gọi 6/7: duyệt giấy FOOD_SAFETY_CERTIFICATE | 200, APPROVED | 200 | đạt |
| SC-002 lời gọi 7/7: duyệt hồ sơ chủ quán 3 | 200, APPROVED | 200 | đạt |
| SC-002 số lời gọi curl.exe của lượt Admin | 7 | 7 | đạt |
| SC-002 hồ sơ 98 cuối lượt ở trạng thái APPROVED (kiểm DB, không bằng lời gọi thứ tám) | APPROVED\|PAUSED\|<version> | APPROVED\|PAUSED\|1 | đạt |
| DB: hồ sơ 98 có đúng một RestaurantApproved và không sự kiện nào khác | 1 và 1 | 1 và 1 | đạt |
| DB: payload RestaurantApproved của chủ quán 3 không chứa số điện thoại hay tên tệp | 0 | 0 | đạt |
| DB: restaurant_documents của hồ sơ 98 (file_url dạng <uuid>.pdf, không chứa tên gốc) | hai hàng APPROVED đúng cỡ 5 MiB | 2 hàng đúng | đạt |
| Kho tệp sau phần đo giờ: không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| Đăng ký chu quan 4 (US3) (merchant) | 201, roles=[MERCHANT] | 201 | đạt |
| Đăng nhập chu quan 4 (US3) | 200, roles=[MERCHANT], có accessToken | 200 | đạt |
| US3: chủ quán 4 nộp hồ sơ hợp lệ (loại hình 5 rồi 6) | 201, PENDING, ownerId đúng | 201 | đạt |
| US3 khóa: PUT /restaurants/me khi hồ sơ PENDING | 409 RESTAURANT_LOCKED | 409 [version đã gửi 0; version DB ngay sau: 0] | đạt |
| Sau ca lỗi 'PUT khi PENDING': hồ sơ 99 không đổi (trạng thái\|version\|tên\|số giấy\|số sự kiện) | PENDING\|0\|Quan Smoke4 475503 D\|2\|0 | PENDING\|0\|Quan Smoke4 475503 D\|2\|0 | đạt |
| Sau ca 'PUT khi PENDING': kho tệp không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| US3 khóa: tải giấy khi hồ sơ PENDING | 409 RESTAURANT_LOCKED | 409 | đạt |
| Sau ca lỗi 'tải giấy khi PENDING': hồ sơ 99 không đổi (trạng thái\|version\|tên\|số giấy\|số sự kiện) | PENDING\|0\|Quan Smoke4 475503 D\|2\|0 | PENDING\|0\|Quan Smoke4 475503 D\|2\|0 | đạt |
| Sau ca 'tải giấy khi PENDING': kho tệp không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| US3 khóa: gửi lại khi hồ sơ PENDING (hợp đồng mục 5 và quickstart US3) | 409 RESTAURANT_STATE_INVALID | 409 [version đã gửi 0; version DB ngay sau: 0] | đạt |
| Sau ca lỗi 'gửi lại khi PENDING': hồ sơ 99 không đổi (trạng thái\|version\|tên\|số giấy\|số sự kiện) | PENDING\|0\|Quan Smoke4 475503 D\|2\|0 | PENDING\|0\|Quan Smoke4 475503 D\|2\|0 | đạt |
| Sau ca 'gửi lại khi PENDING': kho tệp không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| US3 vòng 1: Admin approve giấy FOOD_SAFETY_CERTIFICATE | 200, giấy APPROVED | 200 | đạt |
| US3 vòng 1: Admin reject giấy BUSINESS_LICENSE | 200, giấy REJECTED | 200 | đạt |
| US3 vòng 1: Admin từ chối hồ sơ | 200, REJECTED, reviewNote là lý do, reviewedBy có giá trị | 200 | đạt |
| DB vòng 1: hồ sơ 99 có đúng 1 RestaurantRejected (mỗi lần Admin từ chối một lần) và không sự kiện nào khác | 1 và 1 | 1 và 1 | đạt |
| US3 vòng 1: chủ quán xem hồ sơ bị từ chối | 200, REJECTED, reviewNote là lý do mới nhất | 200 | đạt |
| US3 vòng 1: mỗi giấy hiện đúng trạng thái và ghi chú | 200, giấy phép REJECTED kèm ghi chú, giấy ATTP APPROVED | 200 | đạt |
| US3 vòng 1: gửi lại khi giấy phép còn REJECTED | 409 DOCUMENTS_REJECTED, errors[] nêu BUSINESS_LICENSE | 409 [version đã gửi 1; version DB ngay sau: 1] | đạt |
| Sau ca lỗi 'gửi lại khi giấy REJECTED': hồ sơ 99 không đổi (trạng thái\|version\|tên\|số giấy\|số sự kiện) | REJECTED\|1\|Quan Smoke4 475503 D\|2\|1 | REJECTED\|1\|Quan Smoke4 475503 D\|2\|1 | đạt |
| Sau ca 'gửi lại khi giấy REJECTED': kho tệp không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| US3 vòng 1: gửi lại với version lệch khi giấy phép còn REJECTED | 409 STALE_VERSION (không phải DOCUMENTS_REJECTED) | 409 [version đã gửi 0; version DB ngay sau: 1] | đạt |
| Sau ca lỗi 'gửi lại với version lệch khi giấy REJECTED': hồ sơ 99 không đổi (trạng thái\|version\|tên\|số giấy\|số sự kiện) | REJECTED\|1\|Quan Smoke4 475503 D\|2\|1 | REJECTED\|1\|Quan Smoke4 475503 D\|2\|1 | đạt |
| Sau ca 'gửi lại với version lệch khi giấy REJECTED': kho tệp không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| US3 vòng 1: thay giấy ATTP đã APPROVED khi hồ sơ REJECTED | 409 DOCUMENT_LOCKED | 409 | đạt |
| Sau ca lỗi 'thay giấy đã APPROVED': hồ sơ 99 không đổi (trạng thái\|version\|tên\|số giấy\|số sự kiện) | REJECTED\|1\|Quan Smoke4 475503 D\|2\|1 | REJECTED\|1\|Quan Smoke4 475503 D\|2\|1 | đạt |
| Sau ca 'thay giấy đã APPROVED': kho tệp không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| US3 vòng 1: sửa thông tin và đổi thứ tự loại hình (6 rồi 5) | 200, vẫn REJECTED, version tăng 1, loại hình [6 position 1, 5 position 2] | 200 [version đã gửi 1; version DB ngay sau: 2] | đạt |
| DB: restaurant_cuisines của hồ sơ 99 theo position | 6,5 | 6,5 | đạt |
| US3 STALE_VERSION: PUT với version cũ | 409 STALE_VERSION | 409 [version đã gửi 1; version DB ngay sau: 2] | đạt |
| Sau ca lỗi 'PUT với version cũ': hồ sơ 99 không đổi (trạng thái\|version\|tên\|số giấy\|số sự kiện) | REJECTED\|2\|Quan Smoke4 475503 D sua 1\|2\|1 | REJECTED\|2\|Quan Smoke4 475503 D sua 1\|2\|1 | đạt |
| Sau ca 'PUT với version cũ': kho tệp không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| US3 vòng 1: thay giấy phép REJECTED bằng tệp mới | 201, DocumentView PENDING loại BUSINESS_LICENSE | 201 | đạt |
| DB: giấy phép của hồ sơ 99 sau khi thay (giấy cũ SUPERSEDED, giấy mới PENDING) | PENDING:1,SUPERSEDED:1 | PENDING:1,SUPERSEDED:1 | đạt |
| US3 vòng 1: tệp của giấy cũ vẫn nằm trong kho sau khi bị thay | còn tệp | còn tệp: True | đạt |
| US3 vòng 1: chủ quán không còn thấy giấy SUPERSEDED | 200, đúng hai giấy hiển thị, giấy phép PENDING | 200 | đạt |
| US3 STALE_VERSION: gửi lại với version cũ | 409 STALE_VERSION | 409 [version đã gửi 1; version DB ngay sau: 2] | đạt |
| Sau ca lỗi 'gửi lại với version cũ': hồ sơ 99 không đổi (trạng thái\|version\|tên\|số giấy\|số sự kiện) | REJECTED\|2\|Quan Smoke4 475503 D sua 1\|3\|1 | REJECTED\|2\|Quan Smoke4 475503 D sua 1\|3\|1 | đạt |
| Sau ca 'gửi lại với version cũ': kho tệp không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| US3 vòng 1: version đọc từ GET /restaurants/me khớp DB trước khi gửi lại | mã 200, version 2 | GET /restaurants/me trả mã 200, version 2; DB 2 | đạt |
| US3 vòng 1: chủ quán gửi lại hồ sơ | 200, PENDING, reviewNote, reviewedBy, reviewedAt đều null, version tăng 1 | 200 [version đã gửi 2; version DB ngay sau: 3] | đạt |
| DB vòng 1: hồ sơ 99 sau khi gửi lại | PENDING\|null\|null\|3 | PENDING\|null\|null\|3 | đạt |
| US3 vòng 1: hồ sơ 99 xuất hiện lại trong hàng chờ của Admin | thấy | thấy (1 hồ sơ qua 1 trang); pending=1 approved=1 rejected=0 | đạt |
| US3 khóa: PUT sau khi gửi lại (hồ sơ PENDING) | 409 RESTAURANT_LOCKED | 409 [version đã gửi 3; version DB ngay sau: 3] | đạt |
| US3 khóa: tải giấy sau khi gửi lại (hồ sơ PENDING) | 409 RESTAURANT_LOCKED | 409 | đạt |
| Sau ca lỗi 'khóa sau khi gửi lại': hồ sơ 99 không đổi (trạng thái\|version\|tên\|số giấy\|số sự kiện) | PENDING\|3\|Quan Smoke4 475503 D sua 1\|3\|1 | PENDING\|3\|Quan Smoke4 475503 D sua 1\|3\|1 | đạt |
| Sau ca 'khóa sau khi gửi lại': kho tệp không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| US3 vòng 2: Admin từ chối hồ sơ | 200, REJECTED, reviewNote là lý do, reviewedBy có giá trị | 200 | đạt |
| DB vòng 2: hồ sơ 99 có đúng 2 RestaurantRejected (mỗi lần Admin từ chối một lần) và không sự kiện nào khác | 2 và 2 | 2 và 2 | đạt |
| US3 vòng 2: chủ quán xem hồ sơ bị từ chối | 200, REJECTED, reviewNote là lý do mới nhất | 200 | đạt |
| US3 vòng 2: sửa thông tin và loại hình (7 rồi 5) | 200, vẫn REJECTED, version tăng 1, loại hình [7, 5] | 200 [version đã gửi 4; version DB ngay sau: 5] | đạt |
| DB: restaurant_cuisines của hồ sơ 99 theo position (vòng 2) | 7,5 | 7,5 | đạt |
| US3 vòng 2: thay giấy phép đang PENDING bằng tệp PNG mới (hồ sơ REJECTED) | 201, PENDING | 201 | đạt |
| DB: giấy phép của hồ sơ 99 sau vòng 2 (hai giấy cũ SUPERSEDED, giấy mới PENDING) | PENDING:1,SUPERSEDED:2 | PENDING:1,SUPERSEDED:2 | đạt |
| US3 vòng 2: version đọc từ GET /restaurants/me khớp DB trước khi gửi lại | mã 200, version 5 | GET /restaurants/me trả mã 200, version 5; DB 5 | đạt |
| US3 vòng 2: chủ quán gửi lại hồ sơ | 200, PENDING, reviewNote, reviewedBy, reviewedAt đều null, version tăng 1 | 200 [version đã gửi 5; version DB ngay sau: 6] | đạt |
| DB vòng 2: hồ sơ 99 sau khi gửi lại | PENDING\|null\|null\|6 | PENDING\|null\|null\|6 | đạt |
| US3 vòng 2: hồ sơ 99 xuất hiện lại trong hàng chờ của Admin | thấy | thấy (1 hồ sơ qua 1 trang); pending=1 approved=1 rejected=0 | đạt |
| US3 vòng 3: Admin reject giấy BUSINESS_LICENSE | 200, giấy REJECTED | 200 | đạt |
| US3 vòng 3: Admin từ chối hồ sơ | 200, REJECTED, reviewNote là lý do, reviewedBy có giá trị | 200 | đạt |
| DB vòng 3: hồ sơ 99 có đúng 3 RestaurantRejected (mỗi lần Admin từ chối một lần) và không sự kiện nào khác | 3 và 3 | 3 và 3 | đạt |
| US3 vòng 3: chủ quán xem hồ sơ bị từ chối | 200, REJECTED, reviewNote là lý do mới nhất | 200 | đạt |
| US3 vòng 3: gửi lại khi giấy phép còn REJECTED | 409 DOCUMENTS_REJECTED, errors[] nêu BUSINESS_LICENSE | 409 [version đã gửi 7; version DB ngay sau: 7] | đạt |
| Sau ca lỗi 'vòng 3: gửi lại khi giấy REJECTED': hồ sơ 99 không đổi (trạng thái\|version\|tên\|số giấy\|số sự kiện) | REJECTED\|7\|Quan Smoke4 475503 D sua 2\|4\|3 | REJECTED\|7\|Quan Smoke4 475503 D sua 2\|4\|3 | đạt |
| Sau ca 'vòng 3: gửi lại khi giấy REJECTED': kho tệp không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| US3 vòng 3: sửa thông tin và loại hình (5 rồi 6) | 200, vẫn REJECTED, version tăng 1 | 200 [version đã gửi 7; version DB ngay sau: 8] | đạt |
| US3 vòng 3: thay giấy phép REJECTED bằng tệp mới | 201, PENDING | 201 | đạt |
| DB: giấy phép của hồ sơ 99 sau vòng 3 (ba giấy cũ SUPERSEDED, giấy mới PENDING) | PENDING:1,SUPERSEDED:3 | PENDING:1,SUPERSEDED:3 | đạt |
| US3 vòng 3: version đọc từ GET /restaurants/me khớp DB trước khi gửi lại | mã 200, version 8 | GET /restaurants/me trả mã 200, version 8; DB 8 | đạt |
| US3 vòng 3: chủ quán gửi lại hồ sơ | 200, PENDING, reviewNote, reviewedBy, reviewedAt đều null, version tăng 1 | 200 [version đã gửi 8; version DB ngay sau: 9] | đạt |
| DB vòng 3: hồ sơ 99 sau khi gửi lại | PENDING\|null\|null\|9 | PENDING\|null\|null\|9 | đạt |
| US3 vòng 3: hồ sơ 99 xuất hiện lại trong hàng chờ của Admin | thấy | thấy (1 hồ sơ qua 1 trang); pending=1 approved=1 rejected=0 | đạt |
| US3 kết thúc: Admin approve giấy BUSINESS_LICENSE | 200, giấy APPROVED | 200 | đạt |
| US3 kết thúc: Admin duyệt hồ sơ chủ quán 4 sau ba vòng | 200, APPROVED | 200 | đạt |
| DB: hồ sơ 99 có 3 RestaurantRejected, 1 RestaurantApproved, tổng 4 sự kiện | 3, 1, 4 | 3, 1, 4 | đạt |
| US3: hồ sơ 99 đã duyệt không còn trong hàng chờ | không thấy | không thấy (0 hồ sơ qua 1 trang) | đạt |
| DB: file_url của mọi giấy hồ sơ 99 (kể cả SUPERSEDED) không chứa tên gốc hay dấu phân cách | 0 | 0 | đạt |
| Sau ca 'sau toàn bộ US3': kho tệp không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| US4: quán đã duyệt sửa tên, địa chỉ, phí giao 15000 và loại hình (1 rồi 3) | 200, vẫn APPROVED, operatingStatus không đổi, version +1, phí giao 15000, loại hình [1, 3] | 200 [version đã gửi 1; version DB ngay sau: 2] | đạt |
| DB: hồ sơ 96 sau khi quán đã duyệt sửa thông tin (hiệu lực ngay) | APPROVED\|PAUSED\|15000\|99 Le Loi\|Quan Smoke4 475503 A sua | APPROVED\|PAUSED\|15000\|99 Le Loi\|Quan Smoke4 475503 A sua | đạt |
| DB: restaurant_cuisines của hồ sơ 96 theo position | 1,3 | 1,3 | đạt |
| DB: sửa thông tin quán đã duyệt không ghi sự kiện mới (hồ sơ 96) | 1 sự kiện | 1 sự kiện | đạt |
| US4: hồ sơ 96 sau khi sửa không vào hàng chờ | không thấy | không thấy (0 hồ sơ qua 1 trang) | đạt |
| US4 phí giao biên 0 | 200, deliveryFee 0, version +1 | 200 [version đã gửi 2; version DB ngay sau: 3] | đạt |
| DB: phí giao của hồ sơ 96 sau ca 'biên 0' | 0 | 0 | đạt |
| US4 phí giao biên 1000000 | 200, deliveryFee 1000000, version +1 | 200 [version đã gửi 3; version DB ngay sau: 4] | đạt |
| DB: phí giao của hồ sơ 96 sau ca 'biên 1000000' | 1000000 | 1000000 | đạt |
| US4 phí giao 1000001 | 400 VALIDATION_ERROR, lỗi tại deliveryFee | 400 [version đã gửi 4; version DB ngay sau: 4] | đạt |
| DB: phí giao của hồ sơ 96 không đổi sau ca '1000001' | 1000000 | 1000000 | đạt |
| Sau ca lỗi 'phí giao 1000001': hồ sơ 96 không đổi (trạng thái\|version\|tên\|số giấy\|số sự kiện) | APPROVED\|4\|Quan Smoke4 475503 A sua\|2\|1 | APPROVED\|4\|Quan Smoke4 475503 A sua\|2\|1 | đạt |
| Sau ca 'phí giao 1000001': kho tệp không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| US4 phí giao -1 | 400 VALIDATION_ERROR, lỗi tại deliveryFee | 400 [version đã gửi 4; version DB ngay sau: 4] | đạt |
| DB: phí giao của hồ sơ 96 không đổi sau ca '-1' | 1000000 | 1000000 | đạt |
| Sau ca lỗi 'phí giao -1': hồ sơ 96 không đổi (trạng thái\|version\|tên\|số giấy\|số sự kiện) | APPROVED\|4\|Quan Smoke4 475503 A sua\|2\|1 | APPROVED\|4\|Quan Smoke4 475503 A sua\|2\|1 | đạt |
| Sau ca 'phí giao -1': kho tệp không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| US4 phí giao 1.5 | 400 VALIDATION_ERROR, lỗi tại deliveryFee | 400 [version đã gửi 4; version DB ngay sau: 4] | đạt |
| DB: phí giao của hồ sơ 96 không đổi sau ca '1.5' | 1000000 | 1000000 | đạt |
| Sau ca lỗi 'phí giao 1.5': hồ sơ 96 không đổi (trạng thái\|version\|tên\|số giấy\|số sự kiện) | APPROVED\|4\|Quan Smoke4 475503 A sua\|2\|1 | APPROVED\|4\|Quan Smoke4 475503 A sua\|2\|1 | đạt |
| Sau ca 'phí giao 1.5': kho tệp không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| US4 phí giao chuỗi abc | 400 VALIDATION_ERROR, lỗi tại deliveryFee | 400 [version đã gửi 4; version DB ngay sau: 4] | đạt |
| DB: phí giao của hồ sơ 96 không đổi sau ca 'chuỗi abc' | 1000000 | 1000000 | đạt |
| Sau ca lỗi 'phí giao chuỗi abc': hồ sơ 96 không đổi (trạng thái\|version\|tên\|số giấy\|số sự kiện) | APPROVED\|4\|Quan Smoke4 475503 A sua\|2\|1 | APPROVED\|4\|Quan Smoke4 475503 A sua\|2\|1 | đạt |
| Sau ca 'phí giao chuỗi abc': kho tệp không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| US4 phí giao: PUT không gửi deliveryFee giữ nguyên phí đang có | 200, deliveryFee vẫn 1000000, version +1 | 200 [version đã gửi 4; version DB ngay sau: 5] | đạt |
| US4 nhận đơn PAUSED sang OPEN | 200, operatingStatus OPEN, version +1, vẫn APPROVED | 200 [version đã gửi 5; version DB ngay sau: 6] | đạt |
| DB: hồ sơ 96 sau ca nhận đơn 'PAUSED sang OPEN' | APPROVED\|OPEN\|6 | APPROVED\|OPEN\|6 | đạt |
| US4 STALE_VERSION: tab cũ gửi PUT thông tin sau khi bật nhận đơn (hệ quả đã biết, version đã tăng) | 409 STALE_VERSION | 409 [version đã gửi 5; version DB ngay sau: 6] | đạt |
| Sau ca lỗi 'tab cũ sau khi bật nhận đơn': hồ sơ 96 không đổi (trạng thái\|version\|tên\|số giấy\|số sự kiện) | APPROVED\|6\|Quan Smoke4 475503 A sua\|2\|1 | APPROVED\|6\|Quan Smoke4 475503 A sua\|2\|1 | đạt |
| Sau ca 'tab cũ sau khi bật nhận đơn': kho tệp không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| US4 nhận đơn lặp lại OPEN (giữ nguyên, version không đổi) | 200, operatingStatus OPEN, version +0, vẫn APPROVED | 200 [version đã gửi 6; version DB ngay sau: 6] | đạt |
| DB: hồ sơ 96 sau ca nhận đơn 'lặp lại OPEN (giữ nguyên, version không đổi)' | APPROVED\|OPEN\|6 | APPROVED\|OPEN\|6 | đạt |
| US4 nhận đơn OPEN sang PAUSED | 200, operatingStatus PAUSED, version +1, vẫn APPROVED | 200 [version đã gửi 6; version DB ngay sau: 7] | đạt |
| DB: hồ sơ 96 sau ca nhận đơn 'OPEN sang PAUSED' | APPROVED\|PAUSED\|7 | APPROVED\|PAUSED\|7 | đạt |
| US4 nhận đơn lặp lại PAUSED (giữ nguyên, version không đổi) | 200, operatingStatus PAUSED, version +0, vẫn APPROVED | 200 [version đã gửi 7; version DB ngay sau: 7] | đạt |
| DB: hồ sơ 96 sau ca nhận đơn 'lặp lại PAUSED (giữ nguyên, version không đổi)' | APPROVED\|PAUSED\|7 | APPROVED\|PAUSED\|7 | đạt |
| US4 nhận đơn: status ngoài OPEN và PAUSED (CLOSED) | 400 VALIDATION_ERROR | 400 | đạt |
| US4 nhận đơn: thiếu status | 400 VALIDATION_ERROR | 400 | đạt |
| Sau ca lỗi 'status sai hoặc thiếu': hồ sơ 96 không đổi (trạng thái\|version\|tên\|số giấy\|số sự kiện) | APPROVED\|7\|Quan Smoke4 475503 A sua\|2\|1 | APPROVED\|7\|Quan Smoke4 475503 A sua\|2\|1 | đạt |
| Sau ca 'status sai hoặc thiếu': kho tệp không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| US4 nhận đơn: quán REJECTED (chủ quán 2) gửi OPEN | 409 RESTAURANT_STATE_INVALID | 409 [version đã gửi 1; version DB ngay sau: 1] | đạt |
| Sau ca lỗi 'quán REJECTED gửi OPEN': hồ sơ 97 không đổi (trạng thái\|version\|tên\|số giấy\|số sự kiện) | REJECTED\|1\|Quan Smoke4 475503 B\|2\|1 | REJECTED\|1\|Quan Smoke4 475503 B\|2\|1 | đạt |
| Sau ca 'quán REJECTED gửi OPEN': kho tệp không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| US4 nhận đơn: quán REJECTED (chủ quán 2) gửi PAUSED | 200, vẫn PAUSED và REJECTED, version không đổi | 200 [version đã gửi 1; version DB ngay sau: 1] | đạt |
| Sau ca lỗi 'quán REJECTED gửi PAUSED': hồ sơ 97 không đổi (trạng thái\|version\|tên\|số giấy\|số sự kiện) | REJECTED\|1\|Quan Smoke4 475503 B\|2\|1 | REJECTED\|1\|Quan Smoke4 475503 B\|2\|1 | đạt |
| Sau ca 'quán REJECTED gửi PAUSED': kho tệp không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| US4 nhận đơn chủ quán 1 về OPEN cho US5 | 200, operatingStatus OPEN, version +1, vẫn APPROVED | 200 [version đã gửi 7; version DB ngay sau: 8] | đạt |
| DB: hồ sơ 96 sau ca nhận đơn 'chủ quán 1 về OPEN cho US5' | APPROVED\|OPEN\|8 | APPROVED\|OPEN\|8 | đạt |
| US4 nhận đơn chủ quán 3 PAUSED sang OPEN cho US5 | 200, operatingStatus OPEN, version +1, vẫn APPROVED | 200 [version đã gửi 1; version DB ngay sau: 2] | đạt |
| DB: hồ sơ 98 sau ca nhận đơn 'chủ quán 3 PAUSED sang OPEN cho US5' | APPROVED\|OPEN\|2 | APPROVED\|OPEN\|2 | đạt |
| US5: quán APPROVED và OPEN (chủ quán 3) nộp giấy ATTP mới | 201, DocumentView PENDING loại FOOD_SAFETY_CERTIFICATE | 201 | đạt |
| US5: quán APPROVED và OPEN (chủ quán 1) nộp giấy phép mới lần 1 (PNG) | 201, PENDING | 201 | đạt |
| US5: chủ quán 1 nộp tiếp giấy phép mới lần 2 (PDF) | 201, PENDING | 201 | đạt |
| DB: giấy phép của hồ sơ 96 sau hai lần nộp mới (giấy cũ vẫn APPROVED, giấy chờ trước SUPERSEDED, chỉ một PENDING) | APPROVED:1,PENDING:1,SUPERSEDED:1 | APPROVED:1,PENDING:1,SUPERSEDED:1 | đạt |
| DB: giấy ATTP của hồ sơ 98 sau khi nộp mới (giấy cũ vẫn APPROVED, giấy mới PENDING) | APPROVED:1,PENDING:1 | APPROVED:1,PENDING:1 | đạt |
| SC-009 hồ sơ 96: sau khi nộp giấy mới vẫn APPROVED và OPEN, version và updated_at của hàng restaurants không đổi | APPROVED\|OPEN\|8\|2026-11-24 23:16:32.165585+00 | APPROVED\|OPEN\|8\|2026-11-24 23:16:32.165585+00 | đạt |
| SC-009 hồ sơ 98: sau khi nộp giấy mới vẫn APPROVED và OPEN, version và updated_at của hàng restaurants không đổi | APPROVED\|OPEN\|2\|2026-11-24 23:16:33.322852+00 | APPROVED\|OPEN\|2\|2026-11-24 23:16:33.322852+00 | đạt |
| US5: chủ quán 1 xem hồ sơ: APPROVED, OPEN, giấy phép cũ APPROVED và giấy mới PENDING cùng hiển thị | 200, hai giấy phép hiển thị (APPROVED, PENDING), không SUPERSEDED | 200 | đạt |
| US5: pending-documents có hồ sơ 96 với đúng một giấy chờ (giấy phép lần 2) | thấy, 1 giấy PENDING, đúng giấy lần 2 | thấy (2 hồ sơ qua 1 trang); 1 giấy chờ | đạt |
| US5: pending-documents có hồ sơ 98 với đúng một giấy chờ (ATTP) | thấy, 1 giấy PENDING | thấy (2 hồ sơ qua 1 trang); 1 giấy chờ | đạt |
| US5: pending-documents sắp theo oldestPendingAt tăng dần rồi id; quán 98 (giấy chờ cũ hơn) đứng trước quán 96 | đúng thứ tự | 2 quán trên 1 trang; quán 98 trước quán 96: True | đạt |
| US5: hồ sơ 96 (đã duyệt) không xuất hiện ở hàng chờ hồ sơ (pending) | không thấy | không thấy (0 hồ sơ qua 1 trang) | đạt |
| US5 quán 1: Admin approve giấy BUSINESS_LICENSE | 200, giấy APPROVED | 200 | đạt |
| DB: giấy phép của hồ sơ 96 sau khi Admin duyệt giấy mới (giấy mới APPROVED, giấy cũ SUPERSEDED) | APPROVED:1,SUPERSEDED:2 | APPROVED:1,SUPERSEDED:2 | đạt |
| DB: giấy phép APPROVED của hồ sơ 96 là giấy mới | 288 | 288 | đạt |
| US5: hồ sơ 96 không còn trong pending-documents sau khi duyệt giấy mới | không thấy | không thấy (1 hồ sơ qua 1 trang) | đạt |
| US5 quán 3: Admin reject giấy FOOD_SAFETY_CERTIFICATE | 200, giấy REJECTED | 200 | đạt |
| DB: giấy ATTP của hồ sơ 98 sau khi Admin từ chối giấy mới (giấy mới REJECTED, giấy cũ vẫn APPROVED) | APPROVED:1,REJECTED:1 | APPROVED:1,REJECTED:1 | đạt |
| US5: hồ sơ 98 không còn trong pending-documents sau khi từ chối giấy mới | không thấy | không thấy (0 hồ sơ qua 1 trang) | đạt |
| US5: chủ quán 3 thấy lý do từ chối ở documents; quán vẫn APPROVED và OPEN; giấy ATTP cũ vẫn APPROVED | 200, ATTP [APPROVED, REJECTED kèm lý do], APPROVED, OPEN | 200 | đạt |
| DB: nộp, duyệt và từ chối giấy mới không ghi sự kiện (hồ sơ 96 và 98) | 1 và 1 sự kiện | 1 và 1 sự kiện | đạt |
| SC-009 hồ sơ 96 và 98 sau khi Admin xử lý giấy: vẫn APPROVED và OPEN, hàng restaurants không đổi | APPROVED\|OPEN\|8\|2026-11-24 23:16:32.165585+00 và APPROVED\|OPEN\|2\|2026-11-24 23:16:33.322852+00 | APPROVED\|OPEN\|8\|2026-11-24 23:16:32.165585+00 và APPROVED\|OPEN\|2\|2026-11-24 23:16:33.322852+00 | đạt |
| Sau ca 'sau US5': kho tệp không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| US5: tệp của các giấy SUPERSEDED của hồ sơ 96 vẫn còn trong kho (theo thiết kế) | 2 tệp còn | 2 tệp còn | đạt |
| US5 IDOR (đối chứng): chủ quán 4 tải giấy của chính mình | 200 | 200 | đạt |
| US5 IDOR: chủ quán 1 tải giấy của chủ quán 4 theo documentId đoán được | 404 DOCUMENT_NOT_FOUND | 404 | đạt |
| US5 IDOR (đối chứng): chủ quán 1 tải documentId không tồn tại | 404 DOCUMENT_NOT_FOUND | 404 | đạt |
| US5 IDOR: thân lỗi của documentId của người khác giống hệt thân của documentId không tồn tại (cùng code và message; chỉ timestamp và traceId được khác) | code và message trùng | đoán: DOCUMENT_NOT_FOUND / Không tìm thấy giấy tờ; không tồn tại: DOCUMENT_NOT_FOUND / Không tìm thấy giấy tờ | đạt |
| US5 IDOR (đường Admin): documentId của quán 99 gọi qua quán 96 cho cùng thân lỗi với documentId không tồn tại | 404 DOCUMENT_NOT_FOUND, code và message trùng | 404 DOCUMENT_NOT_FOUND / 404 DOCUMENT_NOT_FOUND | đạt |
| Sau ca 'sau các ca IDOR': kho tệp không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| US5: không còn giấy chờ của quán đã duyệt nào do lượt này tạo (mọi giấy chờ đã được Admin duyệt hoặc từ chối) | 0 | 0 | đạt |
| T092 (a): token chủ quán kèm header giả X-User-Roles: ADMIN và X-User-Id: 1 gọi /admin/restaurants/pending | 403 FORBIDDEN (vai trò lấy từ token, header giả bị bỏ) | 403 | đạt |
| T092 (a): GET /restaurants/me với cùng token và header giả | 200, đúng quán của chủ quán 1 (ownerId bằng id thật trong token, không phải 1) | 200 | đạt |
| T092 (b): payload thật của token chủ quán có claim roles = ["MERCHANT"] | có claim roles chứa MERCHANT | các claim: exp,iat,jti,roles,sub; payload: {"sub":"186","exp":1795563107,"iat":1795562207,"jti":"08b1115f-572b-49d0-bb3a-5e023a7d6bcf","roles":["MERCHANT"]} | đạt |
| T092 (b) đối chứng dương: token giải mã rồi mã hóa lại base64url KHÔNG đổi gì vẫn gọi được đường chủ quán | 200, đúng quán chủ quán 1, token mã hóa lại giống nguyên bản | mã 200; ownerId 186; token mã hóa lại giống nguyên bản: True | đạt |
| T092 (b): token sửa có roles ["ADMIN"], payload khác bản gốc, header và chữ ký giữ nguyên | roles ADMIN; chỉ payload đổi | payload sau khi sửa: {"sub":"186","exp":1795563107,"iat":1795562207,"jti":"08b1115f-572b-49d0-bb3a-5e023a7d6bcf","roles":["ADMIN"]} | đạt |
| T092 (b): token sửa payload (roles thành ADMIN, giữ chữ ký) gọi /admin/restaurants/pending | 401 UNAUTHENTICATED (chữ ký không khớp) | 401 | đạt |
| T092 (b): token sửa payload gọi cả đường chủ quán /restaurants/me | 401 UNAUTHENTICATED | 401 | đạt |
| T092 (c): token khách hàng gọi đường Merchant GET /restaurants/me | 403 FORBIDDEN | 403 | đạt |
| T092 (c): token khách hàng gọi đường Admin GET /admin/restaurants/pending | 403 FORBIDDEN | 403 | đạt |
| T092 (c): không token gọi đường Merchant GET /restaurants/me | 401 UNAUTHENTICATED | 401 | đạt |
| T092 (c): không token gọi đường Admin GET /admin/restaurants/pending | 401 UNAUTHENTICATED | 401 | đạt |
| Đăng ký chu quan 5 (T092 song song) (merchant) | 201, roles=[MERCHANT] | 201 | đạt |
| Đăng nhập chu quan 5 (T092 song song) | 200, roles=[MERCHANT], có accessToken | 200 | đạt |
| T092 (e): chủ quán 5 nộp hồ sơ hợp lệ | 201, PENDING | 201 | đạt |
| T092 (e): Admin approve giấy BUSINESS_LICENSE | 200, giấy APPROVED | 200 | đạt |
| T092 (e): Admin approve giấy FOOD_SAFETY_CERTIFICATE | 200, giấy APPROVED | 200 | đạt |
| T092 (e): hai curl.exe song song duyệt cùng một hồ sơ (kiểm nhanh một lần; kiểm kỹ ở ConcurrentReviewTest) | đúng một 200 và một 409 ALREADY_PROCESSED, không 5xx | curl 1: mã 200, thoát 0, thân: {"id":100,"version":1,"ownerId":191,"name":"Quan Smoke4 475503 E","phone":"0944555666","street":"12 Nguyen Trai","ward":"Phuong Ben Thanh","province":"TP. Ho Chi Minh","deliveryFee":0,"approvalStatus":"APPROVED","reviewNote":null,"reviewedBy":1,"reviewedAt":"2026-11-24T23:16:53.663394Z","operatingStatus":"PAUSED","submittedAt":"2026-11-24T23:16:51.918747Z","cuisines":[{"id":8,"name":"Gà rán, đồ ăn… \|\| curl 2: mã 409, thoát 0, thân: {"code":"ALREADY_PROCESSED","message":"Đã được xử lý","timestamp":"2026-11-24T23:16:53.715284600Z","traceId":"df09e456-741a-435f-9766-e1a53c173777"} | đạt |
| DB: hồ sơ 100 có đúng một RestaurantApproved (và không sự kiện nào khác) sau hai lần duyệt song song | 1 và 1 | 1 và 1 (trước đó 0) | đạt |
| DB: hồ sơ 100 sau hai lần duyệt song song | APPROVED\|PAUSED\|<version> | APPROVED\|PAUSED\|1 | đạt |
| T092 (e): hồ sơ 100 đã duyệt không còn trong hàng chờ | không thấy | không thấy (0 hồ sơ qua 1 trang) | đạt |
| Sau ca 'sau ca duyệt song song': kho tệp không có tệp mồ côi hay .part mới | 0 tệp | 0 tệp:  | đạt |
| T092 (d): tệp của giấy 277 (hồ sơ 97) có trong kho rồi đã bị xóa tay | tồn tại rồi biến mất | tồn tại: True; sau khi xóa còn: False | đạt |
| T092 (d): tải giấy đã mất tệp qua đường chủ quán | 500 DOCUMENT_FILE_MISSING; thân không chứa đường dẫn kho, tên tệp lưu, ổ đĩa hay tên lớp ngoại lệ | mã 500; code DOCUMENT_FILE_MISSING; chuỗi lộ: không; thân: {"code":"DOCUMENT_FILE_MISSING","message":"Không đọc được tệp giấy tờ","timestamp":"2026-11-24T23:16:57.036719100Z","traceId":"5099f72d-61d0-453a-a0aa-d3222739eada"} | đạt |
| T092 (d): tải giấy đã mất tệp qua đường Admin | 500 DOCUMENT_FILE_MISSING; thân không chứa đường dẫn kho, tên tệp lưu, ổ đĩa hay tên lớp ngoại lệ | mã 500; code DOCUMENT_FILE_MISSING; chuỗi lộ: không; thân: {"code":"DOCUMENT_FILE_MISSING","message":"Không đọc được tệp giấy tờ","timestamp":"2026-11-24T23:16:57.329028100Z","traceId":"0afeaee5-46f7-402a-8338-68d4cc0d906e"} | đạt |
| DB: trạng thái giấy 277 không đổi sau hai lần tải thất bại | PENDING | PENDING | đạt |

**TỔNG KẾT: 299 kịch bản, 299 đạt, 0 không đạt, 0 không kiểm được**

Số đo:
- SC-001 chủ quán 3 nộp hồ sơ với hai tệp PDF 5 MiB (curl.exe -F, qua Gateway): Measure-Command 519 ms, curl time_total 420 ms; ngưỡng dưới 5000 ms; điều kiện đo: máy phát triển, PostgreSQL và Redis cục bộ, service đã làm nóng, đo một lần
- SC-010 GET /cuisine-types không token (qua Gateway): Measure-Command 121 ms, curl time_total 26 ms; ngưỡng dưới 1000 ms; điều kiện đo: máy phát triển, PostgreSQL và Redis cục bộ, service đã làm nóng, đo một lần (một lần làm nóng trước, bỏ kết quả)
- SC-002 lượt Admin trên hồ sơ chủ quán 3: 7 lời gọi curl.exe (mong đợi 7: hàng chờ, chi tiết, hai lần tải, hai lần duyệt giấy, duyệt hồ sơ); trạng thái cuối trong DB: APPROVED|PAUSED|1
