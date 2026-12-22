# Specification Quality Checklist: flashsale-service, quản lý phiên Flash Sale, đăng ký và duyệt món, tự mở và đóng phiên

**Purpose**: Kiểm tra spec đầy đủ và đạt chất lượng trước khi sang `/speckit-clarify` hoặc `/speckit-plan`
**Created**: 2026-12-17
**Feature**: [spec.md](../spec.md)

## Content Quality

- [x] Không có chi tiết cài đặt thừa (ngôn ngữ, framework, tên lớp). Ngoại lệ có chủ đích: tên service, OpenFeign, Circuit Breaker, Redis, Flyway, `X-User-*` vì Hiến chương và yêu cầu của sinh viên quy định cứng; không có tên lớp, bảng cấu hình hay mã
- [x] Tập trung vào giá trị người dùng (Admin, chủ quán, khách) và nghiệp vụ Flash Sale
- [x] Viết cho người đọc không chuyên kỹ thuật ở phần câu chuyện người dùng và tiêu chí thành công (phần Điều kiện cho plan viết cho người làm)
- [x] Đủ các mục bắt buộc (User Scenarios, Requirements, Success Criteria, Assumptions)

## Requirement Completeness

- [x] Không còn đánh dấu `[NEEDS CLARIFICATION]` trong spec; bảy câu hỏi (a)–(g) đã được sinh viên chốt ở mục Clarifications (2026-12-18) và đã áp vào FR, kịch bản, Edge Cases, Assumptions
- [x] Yêu cầu kiểm thử được và không mơ hồ (FR-001–FR-404, mỗi FR có ca kiểm ở Acceptance Scenarios hoặc SC)
- [x] Tiêu chí thành công đo được (SC-001–SC-013, có số lần lặp, ngưỡng thời gian, tỷ lệ)
- [x] Tiêu chí thành công không phụ thuộc cách cài đặt (chỉ nhắc Redis khi nó là đối tượng của yêu cầu phục hồi, SC-006)
- [x] Mọi kịch bản chấp nhận đã có (3 user story, 9 + 17 + 15 kịch bản)
- [x] Đã nêu các trường hợp biên (đua Admin và bộ lập lịch, hai bản service, Redis hoặc restaurant-service lỗi, lỡ giờ mở hoặc đóng, món bị bỏ qua lúc nạp, phiên rỗng, giờ chạm đầu mút, phương thức khác GET ở đường công khai)
- [x] Phạm vi được giới hạn rõ (không gồm giữ suất, tạo đơn Flash Sale, hoàn kho, đối soát, xóa khóa khi đóng, gỡ món UC35.3, giao diện, notification-service)
- [x] Đã nêu phụ thuộc và giả định (restaurant-service `order-lookup`, Redis, `V1` có sẵn, route Gateway có sẵn; A1–A12; 12 điều kiện cho plan)

## Feature Readiness

- [x] Mọi yêu cầu chức năng có tiêu chí chấp nhận rõ
- [x] Các kịch bản người dùng bao phủ luồng chính (quản lý phiên, đăng ký và duyệt, nạp, mở, đóng, khách xem)
- [x] Tính năng đáp ứng các kết quả đo được ở Success Criteria
- [x] Không có chi tiết cài đặt rò vào spec (đường dẫn cụ thể, cổng, tên khóa cấu hình, thuật toán nạp nguyên tử để cho plan)

## Notes

- Clarify 2026-12-18: sinh viên chốt (a)–(g), sửa A7 (một Merchant một quán) và FR-308 (thêm `sessionId`, `itemId`, `restaurantId`, `dishId`). Không hỏi thêm câu nào. Số điều kiện cho plan tăng từ 10 lên 12 (hợp đồng `FlashSaleSessionStarted`, chia lô `order-lookup`); các điều kiện (1)–(5) vẫn cần sinh viên duyệt ở bước plan.
- Ba chỗ diễn giải cần sinh viên xem lại: A10 (lượt quét mở phiên tự nạp lại, không cần cờ "đã nạp"), A11 (kiểm lại chỉ quyết định nạp hay không, không rút món đã nạp; sau `ACTIVE` không nạp thêm), A12 (sự kiện mở ghi cả khi mở muộn và phiên rỗng, không ghi khi `ENDED` thẳng; dòng cũ tích lại tới spec 014).
- Phát hiện khi đọc nguồn, đã ghi vào spec:
  - `order-lookup` chỉ trả `hasImage`, không trả khóa ảnh; ảnh bản chụp theo cách 008 (A4).
  - `uq_flash_sale_items_session_dish` chặn bản ghi thứ hai cùng món cùng phiên, khớp với quyết định "không đăng ký lại" nên không cần migration (A9).
  - Route `flashsale-service` ở Gateway đã có từ 001, chưa có luật vai trò; cổng 8090, 8091 đã thuộc payment-service nên cần cổng khác 8088, 8089, 8090, 8091 (điều kiện 6).
- Không dựng lại container, không seed, không chạy smoke, không commit, không `git add`.
