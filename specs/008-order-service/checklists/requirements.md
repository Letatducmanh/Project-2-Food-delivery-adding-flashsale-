# Specification Quality Checklist: order-service – giỏ hàng, đặt hàng COD và vòng đời đơn

**Purpose**: Validate specification completeness and quality before proceeding to planning
**Created**: 2026-12-07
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

- Spec là backend thuần, nên có nêu tên service, Gateway, header `X-User-Id`/`Idempotency-Key`, mã HTTP (`400`, `403`, `409`), Circuit Breaker, Bulkhead, outbox và tên bảng của `V1__init_schema.sql`. Đây là **ràng buộc đã chốt** của dự án (CLAUDE.md, constitution, `cat-giam-pham-vi.md` mục 6A) và theo cách viết của spec 004–007, không phải lựa chọn cài đặt mới. Không nêu ngôn ngữ, thư viện hay phiên bản; những thứ đó để plan (điều kiện P2).
- Không có điểm `[NEEDS CLARIFICATION]`. Các điểm sinh viên yêu cầu "không tự quyết" nằm ở mục Assumptions, phần "Điều kiện cho plan" P1–P7 (đường đọc nội bộ restaurant-service và chặn ở Gateway, OpenFeign và Circuit Breaker, sinh mã đơn, tên vai trò khách, nơi lưu khóa chống trùng, định dạng lỗi, kích thước spec).
- Điểm đề xuất hỏi ở clarify (một vòng ngắn, có thể bỏ): A6 (cách nhận ra giá đổi khi giỏ không lưu giá), A8 (ĐM-01 COD bùng hàng, đề xuất không làm); các giả định A1, A3, A5, A7 nếu sinh viên muốn khác.
- SC-001 và SC-009 dựa vào smoke và kiểm đột biến theo quy trình gọn (`cat-giam-pham-vi.md` mục 6).
