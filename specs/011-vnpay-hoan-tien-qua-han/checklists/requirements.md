# Specification Quality Checklist: thanh toán VNPay, IPN, hoàn tiền và hủy đơn quá hạn

**Purpose**: Validate specification completeness and quality before proceeding to planning
**Created**: 2026-12-09
**Feature**: [spec.md](../spec.md)

## Content Quality

- [x] No implementation details (languages, frameworks, APIs)
- [x] Focused on user value and business needs
- [x] Written for non-technical stakeholders
- [x] All mandatory sections completed

## Requirement Completeness

- [x] No [NEEDS CLARIFICATION] markers remain
- [x] Requirements are testable and unambiguous
- [x] Success criteria are measurable
- [x] Success criteria are technology-agnostic (no implementation details)
- [x] All acceptance scenarios are defined
- [x] Edge cases are identified
- [x] Scope is clearly bounded
- [x] Dependencies and assumptions identified

## Feature Readiness

- [x] All functional requirements have clear acceptance criteria
- [x] User scenarios cover primary flows
- [x] Feature meets measurable outcomes defined in Success Criteria
- [x] No implementation details leak into specification

## Notes

- **Chi tiết kỹ thuật có mặt có chủ đích.** Giống 008 và 010, spec nêu Kafka, `payment-events`, Outbox, Idempotent Consumer, tên bảng và cột của `V1`, HMAC-SHA512, mã phản hồi IPN, `version`. Đây là **ràng buộc đã chốt** của dự án (Hiến chương Nguyên tắc II và IV, `cat-giam-pham-vi.md` mục 6A, UC41) và nội dung mô tả đầu vào của sinh viên, không phải lựa chọn cài đặt mới. Spec không nêu ngôn ngữ, thư viện hay phiên bản; mọi thứ đó nằm ở "Điều kiện cho plan" P1–P8.
- **Không có `[NEEDS CLARIFICATION]` trong thân spec theo chủ ý của sinh viên:** bảy câu hỏi (Q1 ĐM-02, Q2 ĐM-05, Q3 ĐM-12, Q4 số lần và nhịp thử lại hoàn tiền, Q5 đơn chưa có `payments` khi lấy liên kết, Q6 `PaymentFailed` khi khách đóng cổng, Q7 đường hỏi trạng thái thanh toán) **đã chốt ở mục Clarifications của spec.md (phiên 2026-12-09)**; F4 chỉ ghi nhận. Các câu trả lời đã được áp vào FR và SC tương ứng (ví dụ FR-217 cho Q2).
- **Bốn điểm phát hiện thêm (F1–F4)** khi đối chiếu `V1`, chưa có trong mô tả đầu vào, **đã chốt ở mục Clarifications của spec.md (phiên 2026-12-09); F4 chỉ ghi nhận**: (F1) chỉ mục "một `SUCCESS` mỗi thanh toán" làm giao dịch thành công thứ hai (khách trả ở hai liên kết) không ghi được theo cấu trúc hiện có; (F2) `payment_status` của đơn đã hủy và việc order-service có nhận `PaymentRefunded` không; (F3) ràng buộc `paid_at` khi `REFUNDED` với đường `CANCELLED` → hoàn tiền; (F4) `OrderCancelled.paymentStatus` không dùng để quyết định.
- **Hai điều spec suy ra, đã chốt ở mục Clarifications của spec.md (phiên 2026-12-09):** (1) khách hủy được đơn ở `PENDING_PAYMENT` (đã chốt cho phép; UC17 tiền điều kiện và mục (5) của mô tả "hủy và IPN thành công đến cùng lúc"; 008 hiện chỉ cho hủy từ `PENDING_CONFIRMATION`, nên 011 mở rộng máy trạng thái: FR-164, A6); (2) ân hạn cấu hình cho việc hủy `PAYMENT_TIMEOUT` (đã chốt có ân hạn `G` từ cấu hình, FR-303; mô tả nêu "ân hạn" trong danh sách giá trị lấy từ cấu hình nhưng không nói áp dụng ở đâu, spec đặt ở bộ lập lịch, giá trị mặc định để plan).
- **Gateway đã có hai route và hai đường công khai VNPay tạm từ 001** (`/vnpay/ipn`, `/vnpay/return`, không giới hạn tốc độ); FR-401 và điều kiện P3 giao cho plan kiểm và chỉnh, không giả định chúng đã đúng.
- **Quy tắc `ĐM-05` cũ ghi "sửa `V1` được vì chưa có database thật"** đã lỗi thời (`V1` của payment_db đã chạy ở 010); Q2 và FR-217 ghi rõ: thay đổi bằng migration mới, không sửa `V1`.
- **Ba điểm nối (a), (b), (c)** của mục 7.3.1 nằm ở FR-113, FR-138, FR-216 và ở mục Assumptions riêng; 011 không làm job hay endpoint củng cố.
- Lần kiểm 1/3: 16/16 mục đạt. Chưa kiểm được với tài liệu VNPay (việc của plan, P1): các mã phản hồi và điều kiện thành công IPN trong spec lấy từ UC41 và mô tả đầu vào, có ghi "đối chiếu tài liệu hiện hành, lệch thì dừng và hỏi" (FR-132).
