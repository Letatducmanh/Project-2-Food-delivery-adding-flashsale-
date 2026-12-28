import { describe, expect, it } from "vitest"
import { describeDishTask, dishDecisionLines, dishDoneText } from "@/features/admin-dishes/dishReviewText"
import { adminDish } from "@/test/adminData"

const task = { id: 31, name: "Bún bò Huế" }
const AT = "2026-12-28T04:05:00Z"

describe("hộp thoại", () => {
  it("từ chối", () => {
    expect(describeDishTask({ ...task, kind: "reject" })).toEqual({
      title: "Từ chối món Bún bò Huế?",
      description: "Chủ quán thấy lý do này, sửa món rồi gửi duyệt lại.",
      confirmLabel: "Từ chối món",
    })
  })

  it("gỡ: nói rõ không gửi lại được và Flash Sale không tự hủy", () => {
    expect(describeDishTask({ ...task, kind: "remove" })).toEqual({
      title: "Gỡ món Bún bò Huế?",
      description:
        "Khách không thấy món này nữa. Chủ quán không sửa hay gửi lại được, phải tạo món mới. Đăng ký Flash Sale của món không tự hủy. Không thể hoàn tác.",
      confirmLabel: "Gỡ món",
    })
  })
})

it("câu báo xong", () => {
  expect((["approve", "reject", "remove"] as const).map((kind) => dishDoneText({ ...task, kind }))).toEqual([
    "Đã duyệt món Bún bò Huế.",
    "Đã từ chối món Bún bò Huế.",
    "Đã gỡ món Bún bò Huế.",
  ])
})

describe("thẻ quyết định", () => {
  it.each([
    ["PENDING", null, { text: "Duyệt xong khách nhìn thấy món ngay." }],
    // Ghi chú còn sót ở món đã duyệt thì không hiện.
    ["APPROVED", "Sót lại", { text: "Đã duyệt lúc 28/12/2026 11:05." }],
    ["REJECTED", "Ảnh mờ", { text: "Đã từ chối lúc 28/12/2026 11:05.", reason: "Ảnh mờ", next: "Chờ chủ quán sửa và gửi lại." }],
    ["REMOVED", "Sai nguồn gốc", { text: "Đã gỡ lúc 28/12/2026 11:05.", reason: "Sai nguồn gốc" }],
  ] as const)("%s", (approvalStatus, reviewNote, expected) => {
    expect(dishDecisionLines(adminDish(31, { approvalStatus, reviewNote, reviewedAt: AT }))).toEqual(expected)
  })
})
