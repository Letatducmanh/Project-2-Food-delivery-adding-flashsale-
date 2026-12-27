import { describe, expect, it } from "vitest"
import { CANCEL_REASON_LABELS, MERCHANT_CANCEL_REASON_LABELS } from "@/lib/status"

describe("MERCHANT_CANCEL_REASON_LABELS – lý do hủy nhìn từ phía quán (017)", () => {
  it("đủ năm lý do, đúng câu", () => {
    expect(MERCHANT_CANCEL_REASON_LABELS).toEqual({
      CUSTOMER_CANCELLED: "Khách đã hủy đơn",
      RESTAURANT_REJECTED: "Bạn đã từ chối đơn",
      CONFIRMATION_TIMEOUT: "Quá hạn xác nhận",
      PAYMENT_FAILED: "Khách thanh toán không thành công",
      PAYMENT_TIMEOUT: "Khách quá hạn thanh toán",
    })
  })

  it("bảng của khách giữ nguyên và cùng tập khóa", () => {
    expect(CANCEL_REASON_LABELS.CUSTOMER_CANCELLED).toBe("Bạn đã hủy đơn")
    expect(Object.keys(MERCHANT_CANCEL_REASON_LABELS).sort()).toEqual(Object.keys(CANCEL_REASON_LABELS).sort())
  })
})
