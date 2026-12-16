import { describe, expect, it } from "vitest"
import type { OrderStatus, PaymentMethod } from "@/features/orders/api/types"
import type { PaymentResponse, PaymentStatus, PaymentStatusView, RefundSummary } from "@/features/payments/api/types"
import { notCharged, refundView, shouldPollRefund } from "@/features/payments/refundView"

// D176, FR-551–FR-555: khối hoàn tiền suy từ đơn và thanh toán. Số tiền luôn là `amount` của payment-service.

function payment(paymentStatus: PaymentStatus, over: Partial<PaymentStatusView> = {}): PaymentStatusView {
  return {
    orderId: 16,
    orderCode: "DH2612160016",
    method: "VNPAY",
    amount: 105000,
    paymentStatus,
    paymentDeadline: null,
    paymentRemainingSeconds: null,
    paidAt: null,
    refundedAt: null,
    latestTransaction: null,
    refund: null,
    ...over,
  }
}

const order = (status: OrderStatus, paymentMethod: PaymentMethod = "VNPAY") => ({ status, paymentMethod })
const refund = (status: RefundSummary["status"], reason = "CUSTOMER_CANCELLED"): RefundSummary => ({ status, reason })

describe("refundView (D176)", () => {
  it("đơn COD luôn none, dù payments trả gì", () => {
    expect(refundView(order("CANCELLED", "COD"), payment("PAID", { method: "COD" }))).toMatchObject({ kind: "none" })
    expect(refundView(order("CANCELLED", "COD"), payment("REFUNDED"))).toMatchObject({ kind: "none" })
  })

  it("payment.method COD (không có đơn) → none", () => {
    expect(refundView(undefined, payment("PAID", { method: "COD" })).kind).toBe("none")
  })

  it("chưa có dữ liệu payments hoặc còn PREPARING → none", () => {
    expect(refundView(order("CANCELLED"), undefined).kind).toBe("none")
    const preparing: PaymentResponse = { orderId: 16, paymentStatus: "PREPARING", retryAfterSeconds: 2 }
    expect(refundView(order("CANCELLED"), preparing).kind).toBe("none")
  })

  it("refund.status FAILED → failed", () => {
    expect(refundView(order("CANCELLED"), payment("PAID", { refund: refund("FAILED") })).kind).toBe("failed")
  })

  it("FAILED thắng các điều kiện khác (kể cả paymentStatus REFUNDED lệch pha)", () => {
    expect(refundView(order("CANCELLED"), payment("REFUNDED", { refund: refund("FAILED") })).kind).toBe("failed")
  })

  it("refund.status SUCCESS → success", () => {
    expect(refundView(order("CANCELLED"), payment("PAID", { refund: refund("SUCCESS") })).kind).toBe("success")
  })

  it("paymentStatus REFUNDED → success, kể cả không có lệnh hoàn trong phản hồi", () => {
    expect(refundView(order("CANCELLED"), payment("REFUNDED")).kind).toBe("success")
  })

  it("refund.status PENDING → pending", () => {
    expect(refundView(order("CANCELLED"), payment("PAID", { refund: refund("PENDING") })).kind).toBe("pending")
  })

  it("đơn CANCELLED + PAID + chưa có lệnh hoàn (refund null) → pending", () => {
    expect(refundView(order("CANCELLED"), payment("PAID", { refund: null })).kind).toBe("pending")
  })

  it("đơn chưa hủy mà đã PAID, không có lệnh hoàn → none", () => {
    expect(refundView(order("PENDING_CONFIRMATION"), payment("PAID")).kind).toBe("none")
    expect(refundView(order("COMPLETED"), payment("PAID")).kind).toBe("none")
  })

  it("thanh toán FAILED hoặc CANCELLED không có lệnh hoàn → none", () => {
    expect(refundView(order("CANCELLED"), payment("FAILED")).kind).toBe("none")
    expect(refundView(order("CANCELLED"), payment("CANCELLED")).kind).toBe("none")
  })

  it("số tiền = amount của payment-service", () => {
    expect(refundView(order("CANCELLED"), payment("PAID", { amount: 128000, refund: refund("PENDING") })).amount).toBe(128000)
  })

  it("LATE_PAYMENT → lateExplanation; lý do khác thì không", () => {
    expect(refundView(order("CANCELLED"), payment("PAID", { refund: refund("PENDING", "LATE_PAYMENT") })).lateExplanation).toBe(true)
    expect(refundView(order("CANCELLED"), payment("PAID", { refund: refund("SUCCESS", "LATE_PAYMENT") })).lateExplanation).toBe(true)
    expect(refundView(order("CANCELLED"), payment("PAID", { refund: refund("PENDING", "RESTAURANT_REJECTED") })).lateExplanation).toBe(false)
    expect(refundView(order("CANCELLED"), payment("PAID", { refund: refund("PENDING", "LÝ_DO_LẠ") })).lateExplanation).toBe(false)
  })

  it("không có khối (none) thì không có lateExplanation", () => {
    expect(refundView(order("CANCELLED"), payment("CANCELLED")).lateExplanation).toBe(false)
  })
})

describe("shouldPollRefund (D176)", () => {
  it("đúng khi pending: refund PENDING hoặc đơn CANCELLED + PAID chưa có lệnh hoàn", () => {
    expect(shouldPollRefund(order("CANCELLED"), payment("PAID", { refund: refund("PENDING") }))).toBe(true)
    expect(shouldPollRefund(order("CANCELLED"), payment("PAID"))).toBe(true)
  })

  it("sai ở success, failed, none", () => {
    expect(shouldPollRefund(order("CANCELLED"), payment("REFUNDED"))).toBe(false)
    expect(shouldPollRefund(order("CANCELLED"), payment("PAID", { refund: refund("SUCCESS") }))).toBe(false)
    expect(shouldPollRefund(order("CANCELLED"), payment("PAID", { refund: refund("FAILED") }))).toBe(false)
    expect(shouldPollRefund(order("COMPLETED"), payment("PAID"))).toBe(false)
    expect(shouldPollRefund(order("CANCELLED", "COD"), payment("PAID", { method: "COD" }))).toBe(false)
    expect(shouldPollRefund(undefined, undefined)).toBe(false)
  })
})

describe("notCharged: chỉ nói 'chưa bị trừ tiền' khi payments xác nhận", () => {
  it("FAILED hoặc CANCELLED và giao dịch gần nhất không SUCCESS → true", () => {
    expect(notCharged(payment("FAILED"))).toBe(true)
    expect(notCharged(payment("CANCELLED"))).toBe(true)
    expect(notCharged(payment("FAILED", { latestTransaction: { status: "FAILED", createdAt: null, expiresAt: null, completedAt: null } }))).toBe(true)
  })

  it("giao dịch gần nhất SUCCESS → false (tiền có thể đã bị trừ)", () => {
    const success = { status: "SUCCESS", createdAt: null, expiresAt: null, completedAt: null }
    expect(notCharged(payment("CANCELLED", { latestTransaction: success }))).toBe(false)
    expect(notCharged(payment("FAILED", { latestTransaction: success }))).toBe(false)
  })

  it("trạng thái khác, PREPARING hoặc chưa có dữ liệu → false", () => {
    expect(notCharged(payment("PENDING"))).toBe(false)
    expect(notCharged(payment("PAID"))).toBe(false)
    expect(notCharged(payment("REFUNDED"))).toBe(false)
    expect(notCharged({ orderId: 16, paymentStatus: "PREPARING", retryAfterSeconds: 2 })).toBe(false)
    expect(notCharged(undefined)).toBe(false)
  })
})
