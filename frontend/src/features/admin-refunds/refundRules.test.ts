import { describe, expect, it } from "vitest"
import { describeRetry, emptyRefundsText, refundOutcome, refundReasonLabel, withRefund } from "@/features/admin-refunds/refundRules"
import { refund } from "@/test/adminData"

const pageOf = <T,>(content: T[]) => ({ content, page: 0, size: 20, totalElements: content.length, totalPages: 1 })

it.each([
  ["CUSTOMER_CANCELLED", "Khách hủy đơn"],
  ["RESTAURANT_REJECTED", "Quán từ chối đơn"],
  ["CONFIRMATION_TIMEOUT", "Quán không xác nhận kịp"],
  ["LATE_PAYMENT", "Tiền về sau khi đơn đã hủy"],
  ["MA_LA", "MA_LA"],
  ["toString", "toString"],
])("lý do %s: %s", (reason, expected) => {
  expect(refundReasonLabel(reason)).toBe(expected)
})

it("hộp hỏi lại", () => {
  expect(describeRetry(refund(14, { orderCode: "DH2612270031", amount: 190_000 }))).toEqual({
    title: "Hoàn 190.000₫ cho đơn DH2612270031?",
    description: "Hệ thống gọi cổng thanh toán một lần để hoàn tiền cho khách.",
    confirmLabel: "Chạy lại",
  })
})

describe("kết quả nằm trong thân phản hồi, không ở mã 200", () => {
  const base = { orderCode: "DH2612270031", amount: 190_000 }

  it("đã hoàn", () => {
    expect(refundOutcome(refund(14, { ...base, status: "SUCCESS" }))).toEqual({ tone: "success", text: "Đã hoàn 190.000₫ cho đơn DH2612270031." })
  })

  it("cổng vẫn từ chối", () => {
    expect(refundOutcome(refund(14, { ...base, status: "FAILED", lastError: "vnp_ResponseCode 94" }))).toEqual({
      tone: "error",
      text: "Cổng thanh toán vẫn chưa hoàn được đơn DH2612270031. Lỗi: vnp_ResponseCode 94.",
    })
    expect(refundOutcome(refund(14, { ...base, status: "FAILED", lastError: null })).text).toBe("Cổng thanh toán vẫn chưa hoàn được đơn DH2612270031.")
  })

  it("bộ quét giành trước", () => {
    expect(refundOutcome(refund(14, { ...base, status: "PENDING" })).text).toBe("Đơn DH2612270031 đang được hoàn tiền.")
  })
})

it("danh sách chưa hoàn được: hoàn xong thì rời đi, vẫn lỗi thì đổi tại chỗ", () => {
  const page = pageOf([refund(14), refund(15)])
  const done = withRefund(page, "FAILED", refund(14, { status: "SUCCESS" }))
  expect([done.content.map((row) => row.refundId), done.totalElements]).toEqual([[15], 1])
  expect(withRefund(page, "FAILED", refund(14, { lastError: "lỗi mới" })).content[0].lastError).toBe("lỗi mới")
  expect(withRefund(page, "FAILED", refund(99))).toBe(page)
})

it("câu trống theo bộ lọc", () => {
  expect(emptyRefundsText("FAILED")).toBe("Không có lệnh nào chưa hoàn được")
  expect(emptyRefundsText("PENDING")).toBe("Không có lệnh nào đang hoàn tiền")
  expect(emptyRefundsText("SUCCESS")).toBe("Chưa có lệnh nào đã hoàn tiền")
})
