# Specification Quality Checklist: flashsale-service, giữ suất Flash Sale nguyên tử và phát sự kiện outbox lên Kafka

**Purpose**: Validate specification completeness and quality before proceeding to planning
**Created**: 2026-12-23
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

- **Chi tiết kỹ thuật có chủ ý:** spec nhắc Redis, Lua, Kafka, outbox, tên bảng và ràng buộc vì đó là quyết định đã chốt của đồ án (Hiến chương, `docs/thiet-ke-csdl.md` mục 5, `contracts/redis-keys.md` của 013) và sinh viên ghi thẳng trong lệnh; cùng cách viết với spec 010, 013. Không chọn thư viện, đường dẫn API, tên mã lỗi, ngưỡng hay cấu trúc mã: các điểm đó nằm ở "Điều kiện cho plan".
- **SC kỹ thuật:** SC-001 đến SC-005 đo bằng bất biến dữ liệu và test (trọng tâm kiểm thử của đồ án), không bằng thời gian phản hồi; load test k6 nằm ngoài phạm vi.
- **Đã clarify 2026-12-23:** sáu điểm (a)–(f) và hai chỗ sửa thêm đã ghi vào mục Clarifications và áp vào FR-104, FR-107, FR-109, FR-110, FR-115 đến FR-117, FR-201 đến FR-203, FR-307, SC-003 đến SC-005, SC-007, Edge Cases, kịch bản US1-2, 6, 8, 11, 12, 17, 18, US2-1, 4, 5, 8, 11, US3-2, 8. Mục "Câu hỏi để lại" đã bỏ. Không còn dấu [NEEDS CLARIFICATION] hay câu hỏi mở.
- **Chi tiết kỹ thuật có chủ ý** (cùng cách viết với 010, 013): FR-115 đến FR-117 và SC-004 nêu thẳng tên script Lua và tập `fs:buyers` vì đó là hành vi sinh viên đã chốt; ngưỡng 2/5/20 nằm ở FR-201, FR-202 là giá trị mặc định lấy từ cấu hình.
- **Ba chỗ diễn giải, sinh viên đã duyệt (2026-12-23):** A11 (ánh xạ phiên `CANCELLED` sang "phiên đã kết thúc"), A12 (409 "đã mua" không kèm mã giữ chỗ khi không tra được), A13 (cách đọc lại lượt giữ sau lỗi). A10 ghi hạn chế đã chấp nhận của (b).
- Kiểm hai vòng (sau specify và sau clarify), không có mục nào trượt.
