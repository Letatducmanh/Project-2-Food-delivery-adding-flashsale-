import { describe, expect, it } from "vitest"
import { describeCancel, describeReview, reviewDoneText, sessionHint } from "@/features/admin-flash-sale/sessionText"
import { adminRegistration, adminSession } from "@/test/adminData"

const item = adminRegistration(31, { dishName: "Cơm niêu cá kho tộ", restaurantName: "Cơm Niêu Hương Sen", salePrice: 45_000, totalQuantity: 1_000, maxPerCustomer: 2 })

it("hộp hủy phiên", () => {
  expect(describeCancel(adminSession(7, { name: "Flash Sale tối 18h" }))).toEqual({
    title: "Hủy phiên Flash Sale tối 18h?",
    description: "Khách không thấy phiên này nữa và quán không đăng ký thêm được. Các món đã đăng ký không được bán. Không thể hoàn tác.",
    confirmLabel: "Hủy phiên",
  })
})

describe("hộp duyệt đăng ký", () => {
  it("duyệt: đủ quán, giá, số suất, mức mỗi khách", () => {
    expect(describeReview({ kind: "approve", item })).toEqual({
      title: "Duyệt Cơm niêu cá kho tộ vào phiên?",
      description: "Cơm Niêu Hương Sen bán 45.000₫, 1.000 suất, tối đa 2 mỗi khách. Duyệt rồi không gỡ khỏi phiên được.",
      confirmLabel: "Duyệt",
    })
  })

  it("từ chối", () => {
    expect(describeReview({ kind: "reject", item })).toEqual({
      title: "Từ chối Cơm niêu cá kho tộ?",
      description: "Chủ quán thấy lý do này. Món này không đăng ký lại vào phiên này được.",
      confirmLabel: "Từ chối",
    })
  })

  it("câu xong việc", () => {
    expect(reviewDoneText({ kind: "approve", item })).toBe("Đã duyệt Cơm niêu cá kho tộ vào phiên.")
    expect(reviewDoneText({ kind: "reject", item })).toBe("Đã từ chối Cơm niêu cá kho tộ.")
  })
})

it("câu dưới tên phiên", () => {
  expect(sessionHint("SCHEDULED")).toBe("Chỉ duyệt được trước khi phiên mở.")
  for (const status of ["ACTIVE", "ENDED", "CANCELLED"] as const) expect(sessionHint(status)).toBe("Phiên này không còn duyệt đăng ký được.")
})
