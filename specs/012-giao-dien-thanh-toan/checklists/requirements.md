# Specification Quality Checklist: Giao diện thanh toán VNPay cho khách hàng

**Purpose**: Kiểm tra spec đủ và đúng chất lượng trước khi sang `/speckit-clarify` hoặc `/speckit-plan`
**Created**: 2026-12-16
**Feature**: [spec.md](../spec.md)

## Content Quality

- [x] No implementation details (languages, frameworks, APIs) — xem ghi chú 1
- [x] Focused on user value and business needs
- [x] Written for non-technical stakeholders — xem ghi chú 1
- [x] All mandatory sections completed

## Requirement Completeness

- [x] No [NEEDS CLARIFICATION] markers remain — xem ghi chú 2
- [x] Requirements are testable and unambiguous
- [x] Success criteria are measurable
- [x] Success criteria are technology-agnostic (no implementation details) — xem ghi chú 3
- [x] All acceptance scenarios are defined
- [x] Edge cases are identified
- [x] Scope is clearly bounded
- [x] Dependencies and assumptions identified

## Feature Readiness

- [x] All functional requirements have clear acceptance criteria
- [x] User scenarios cover primary flows
- [x] Feature meets measurable outcomes defined in Success Criteria
- [x] No implementation details leak into specification — xem ghi chú 1

## Notes

1. **Chi tiết kỹ thuật có chủ đích.** Giống 009 và 011, đây là tính năng giao diện gắn với hợp đồng API đã có, nên spec nhắc tên đường dẫn trang, mã lỗi (`PAYMENT_*`), trạng thái (`PREPARING`, `FAILED`...) và biến cấu hình (`PAYMENT_PROVIDER`). Đó là thuật ngữ nghiệp vụ và hợp đồng đã chốt ở 008, 009, 011, không phải lựa chọn cài đặt mới. Không nêu thư viện, cấu trúc mã hay cách viết hàm; những thứ đó để ở "Điều kiện cho plan".
2. **Không có marker `[NEEDS CLARIFICATION]` theo chủ ý.** Các điểm chưa chốt ban đầu nằm ở mục riêng (Q1–Q8). Sau vòng `/speckit-clarify` ngày 2026-12-16 cả tám câu đã chốt, được ghi ở mục Clarifications của spec và áp dụng vào yêu cầu; mục câu hỏi còn mở ghi "Không còn".
3. **Tiêu chí thành công SC-004, SC-007, SC-009, SC-011** nhắc "tab ẩn", "`localStorage`/`sessionStorage`", "`PAYMENT_PROVIDER`", "IPN": là ràng buộc bảo mật và vận hành đã chốt từ đầu vào, không phải chọn công nghệ. Các tiêu chí còn lại đo bằng thời gian, số lần, tỷ lệ khớp hoặc số chỗ vi phạm.
4. **Cách hỏi ở vòng clarify:** tám câu gộp thành bốn lượt để không vượt giới hạn 5 câu: một lượt gộp Q2, Q4, Q5, Q6, Q7 (sinh viên chấp nhận đề xuất mặc định), rồi Q1 (chọn A), Q3 (chọn C), Q8 (chọn A).
5. **Q8 đã chốt A, nới nhẹ mô tả đầu vào.** Trang kết quả gọi thêm `GET /orders/{orderId}` (đã có, chỉ đọc) chỉ để hiển thị tên quán, trạng thái đơn, lý do hủy (ảnh 04, 05; phân biệt "hết hạn" với "khách tự hủy"). Nguyên tắc giữ nguyên: **kết quả thanh toán chỉ lấy từ payment-service**; lời gọi đơn lỗi thì bỏ các dòng đó.
6. **Lệch giữa ảnh tham chiếu và hệ thống** được liệt kê trong bảng "Khác với ảnh tham chiếu" của spec và ở `docs/tham-chieu/ghi-chu.md` mục "012 – thanh toán": câu "đặt lại từ giỏ hàng" (ảnh 05), "Liên hệ hỗ trợ" (ảnh 09), "Đột đơn" (ảnh 07), ngày thanh toán sau ngày hủy (ảnh 09), "trong 10 phút" cứng (ảnh 01), dòng phí theo khoảng cách và khuyến mãi (ảnh 01, 07), tóm tắt món ở danh sách (ảnh 06), tiến trình dọc và địa chỉ quán (ảnh 07).
7. **Hai ngoại lệ backend đã chốt:** (1) đường nhỏ ở payment-service chỉ tồn tại khi `PAYMENT_PROVIDER=mock` (Q1-A, FR-515); (2) trường `paymentRemainingSeconds` thêm vào `GET /payments/orders/{orderId}` (Q3-C, FR-572). `plan.md` phải liệt kê, có hợp đồng và kiểm thử; không đổi `OrderDetail`, Gateway hay database.
8. Kết quả kiểm: 16/16 mục đạt khi viết spec; sau vòng clarify 2026-12-16 vẫn 16/16 (không có mục nào đổi trạng thái).
