# Specification Quality Checklist: phát sự kiện đơn hàng lên Kafka và payment-service nền cho COD

**Purpose**: Validate specification completeness and quality before proceeding to planning
**Created**: 2026-12-08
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

- Spec là hạ tầng backend thuần, nên có nêu Kafka, topic `order-events`, khóa thông điệp, Kafka UI, Outbox, Idempotent Consumer, tên bảng và cột của `V1__init_schema.sql`, `version`. Đây là **ràng buộc đã chốt** của dự án (constitution Nguyên tắc II và IV, `cat-giam-pham-vi.md` mục 6A, hợp đồng 008) và theo cách viết của spec 008, không phải lựa chọn cài đặt mới. Không nêu ngôn ngữ, thư viện hay phiên bản; những thứ đó để plan (điều kiện P1).
- SC-001 đến SC-007 có số đo cụ thể (thời gian, số lần, số dòng) và kiểm được bằng smoke hoặc test tích hợp; SC-008 là kiểm đột biến cho hai điểm lõi theo quy trình gọn (`cat-giam-pham-vi.md` mục 6 điều 2).
- Không có điểm `[NEEDS CLARIFICATION]` trong thân spec. 5 câu hỏi C1–C5 **đã chốt** ở `/speckit-clarify` 2026-12-08 (C1 = A, C2 = C, C3 = A, C4 = C, C5 = A) và đã ghi vào FR-004, FR-006, FR-031, FR-034, FR-035, FR-038, FR-041, US1 kịch bản 6, US2 kịch bản 10–13, Edge Cases, SC-010, SC-011. Không còn câu hỏi mở.
- **Sau `/speckit-plan` (2026-12-09):** 16/16 mục vẫn đạt; spec không đổi. Điều kiện P1–P9 đã chốt ở `plan.md` và `research.md` D130–D144 (P5, P7, P9 do sinh viên chọn: A, A, A). Plan có 5 điểm "Lệch so với spec.md" chờ sinh viên duyệt (giá trị thông điệp là nội dung JSON tương đương `payload` do `JSONB`, đã sửa vào FR-002 ngày 2026-12-09; ghi `processed_events` cho mọi sự kiện hợp lệ; mỗi lượt một sự kiện mỗi đơn; payment-service ghi topic thông điệp hỏng; order-service chờ Kafka lúc khởi động trong Compose). Không tạo migration mới (D144). Mọi FR có nơi kiểm: lớp test ở `quickstart.md` mục 2, smoke ở mục 5, đột biến SC-008 ở mục 4.
- Một quy tắc suy ra khi ghi C3, sinh viên nên xác nhận khi duyệt: FR-034 thêm trường hợp đối xứng `OrderCompleted` khi bản ghi đã `CANCELLED` thì giữ `CANCELLED` và ghi cảnh báo (cũng không thể xảy ra theo máy trạng thái 008).
- Các điểm kỹ thuật sinh viên yêu cầu ghi lại mà không quyết nằm ở "Điều kiện cho plan" P1–P9 (phiên bản Kafka client, chọn dòng khi nhiều bản, topic và partition, thông điệp lỗi ở bên nhận, kiểm thử có Kafka thật và đột biến, cổng, dữ liệu outbox cũ và script dọn, tích hợp dự án, vị trí khung consumer dùng chung).
- Một điểm spec suy ra từ mô tả đầu vào, sinh viên nên xác nhận khi duyệt: FR-005 (mất kết nối Kafka **không** làm dòng tiến tới `FAILED`), vì nếu không thì yêu cầu "Kafka tạm không có thì sự kiện không mất và được phát lại khi Kafka trở lại" mâu thuẫn với "quá số lần thì `FAILED`" khi Kafka ngừng lâu.
