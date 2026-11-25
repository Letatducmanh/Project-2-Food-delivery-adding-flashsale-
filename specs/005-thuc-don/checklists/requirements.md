# Specification Quality Checklist: Thực đơn và kiểm duyệt món

**Purpose**: Validate specification completeness and quality before proceeding to planning
**Created**: 2026-11-25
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

- **Spec sẵn sàng cho `/speckit-plan`.** Cả 13 điểm chờ làm rõ (C1–C11 do sinh viên yêu cầu hỏi ở bước làm rõ, C12–C13 phát sinh khi viết spec) đã chốt ở hai lượt `/speckit-clarify` ngày 2026-11-25; spec không còn thẻ `[CHỜ LÀM RÕ Cn]` và mục "Điểm chờ làm rõ" đã bỏ. Mọi ô đều đạt.
- Spec không dùng chuỗi `[NEEDS CLARIFICATION]` ở bất kỳ lúc nào (xem lý do ở lần tạo spec: 11 điểm vượt giới hạn 3 dấu nên dùng thẻ riêng).
- Các ô "implementation details" đạt theo mức của 004: spec nhắc Gateway, outbox, `version`, `V3`, Testcontainers vì đó là ràng buộc đã chốt trong `CLAUDE.md` và mô tả đầu vào, không phải lựa chọn mới. Tên bảng và cột không được dùng làm yêu cầu.
- **Giả định do người viết spec đưa ra, sinh viên chưa xác nhận riêng** (ghi ở Assumptions): ảnh món chấp nhận JPEG và PNG; "gửi lại" món bị từ chối là sửa tên, mô tả, ảnh hoặc đổi giá, không có thao tác gửi lại riêng không kèm thay đổi; không có thao tác sắp xếp món trong danh mục; sửa món, đổi giá, đổi danh mục mang `version`, còn/hết món thì không; danh sách danh mục trả đủ, không phân trang; ảnh công khai của món vừa bị gỡ hoặc sửa không được lưu trong bộ nhớ đệm trình duyệt quá thời hạn ngắn (FR-037, giá trị chốt ở plan).
- **Kết quả chính của làm rõ:** hoãn giấy tờ món (C3); ngoài phạm vi: ảnh quán, mô tả, giờ mở cửa (C1) và xóa cache thực đơn, chuyển sang 006 (C10); ảnh món bắt buộc, công khai chỉ khi đã duyệt (C2); ghi `DishApproved` và `DishRejected`, không ghi sự kiện gỡ (C6); món chờ duyệt khóa sửa, đổi giá, còn/hết, đổi danh mục nhưng xóa được (C4, C9, C13); hàng chờ xếp theo lần gửi gần nhất (C5); tạm ngưng nhận đơn vẫn sửa được thực đơn (C7); giá tối đa 10 000 000 đồng, ảnh tối đa 5 MiB, không trần số lượng, tên danh mục trùng không phân biệt hoa thường (C8, cần `V3`); phân trang 20/100 (C11); Admin có chi tiết món theo mã và danh sách món theo quán (C12).
- **Việc phải làm khi hoàn thành 005:** sửa mục 13.4 của `docs/tien-do-thiet-ke-csdl.md` (đang ghi "ảnh quán dự kiến làm cùng ảnh món ở 005") và ghi vào kế hoạch 006 việc xóa cache thực đơn cùng giấy tờ món hoãn.
- Việc kế tiếp: `/speckit-plan`.
