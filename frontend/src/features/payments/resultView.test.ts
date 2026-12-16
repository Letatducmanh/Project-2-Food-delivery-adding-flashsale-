import { describe, expect, it } from "vitest"
import type { CancelReason, OrderStatus } from "@/features/orders/api/types"
import type { PaymentResponse, PaymentStatus, PaymentStatusView, RefundSummary } from "@/features/payments/api/types"
import { deriveResultView, type ResultInput, type ResultKind } from "@/features/payments/resultView"
import { ApiError } from "@/lib/errors"
import resultViewSource from "@/features/payments/resultView.ts?raw"

// D168: bảng 13 hàng suy trạng thái trang kết quả. Hàm thuần, không nhận địa chỉ.

function payment(paymentStatus: PaymentStatus, over: Partial<PaymentStatusView> = {}): PaymentStatusView {
  return {
    orderId: 16,
    orderCode: "DH2612160016",
    method: "VNPAY",
    amount: 105000,
    paymentStatus,
    paymentDeadline: "2026-12-16T09:40:00Z",
    paymentRemainingSeconds: paymentStatus === "PENDING" ? 300 : null,
    paidAt: null,
    refundedAt: null,
    latestTransaction: null,
    refund: null,
    ...over,
  }
}

function order(status: OrderStatus, cancelReason: CancelReason | null = null) {
  return { status, cancelReason }
}

function derive(over: Partial<ResultInput> = {}): ResultKind {
  return deriveResultView({
    pendingOrderId: 16,
    payment: payment("PENDING"),
    paymentError: null,
    order: undefined,
    windowExpired: false,
    ...over,
  })
}

const httpErr = (status: number, code?: string) => new ApiError({ kind: "http", status, code, message: "x" })

describe("deriveResultView (D168)", () => {
  it("1. không có mã đơn ghi nhớ → unknownOrder (trước mọi thứ khác)", () => {
    expect(derive({ pendingOrderId: null })).toBe("unknownOrder")
    expect(derive({ pendingOrderId: null, payment: payment("PAID") })).toBe("unknownOrder")
  })

  it("2. đang tải lần đầu → loading", () => {
    expect(derive({ payment: undefined })).toBe("loading")
  })

  it("3. 404 PAYMENT_NOT_FOUND → notFound", () => {
    expect(derive({ payment: undefined, paymentError: httpErr(404, "PAYMENT_NOT_FOUND") })).toBe("notFound")
  })

  it("4. lỗi khác của GET payments, chưa có dữ liệu → error", () => {
    expect(derive({ payment: undefined, paymentError: httpErr(500, "INTERNAL_ERROR") })).toBe("error")
    expect(derive({ payment: undefined, paymentError: new ApiError({ kind: "network", message: "x" }) })).toBe("error")
    expect(derive({ payment: undefined, paymentError: httpErr(403, "FORBIDDEN") })).toBe("error")
  })

  it("lỗi hỏi lại khi đã có dữ liệu: vẫn dùng dữ liệu cũ, không chuyển sang error", () => {
    expect(derive({ payment: payment("PAID"), paymentError: httpErr(500, "INTERNAL_ERROR") })).toBe("paid")
  })

  it("5. PENDING và paymentRemainingSeconds = 0 → expiring", () => {
    expect(derive({ payment: payment("PENDING", { paymentRemainingSeconds: 0 }) })).toBe("expiring")
  })

  it("5 đứng trước 6 và 7: hết hạn vẫn là expiring dù cửa sổ đã hết", () => {
    expect(derive({ payment: payment("PENDING", { paymentRemainingSeconds: 0 }), windowExpired: true })).toBe("expiring")
  })

  it("6. PENDING trong cửa sổ → confirming; PREPARING trong cửa sổ → confirming", () => {
    expect(derive({ payment: payment("PENDING") })).toBe("confirming")
    const preparing: PaymentResponse = { orderId: 16, paymentStatus: "PREPARING", retryAfterSeconds: 2 }
    expect(derive({ payment: preparing })).toBe("confirming")
  })

  it("7. hết cửa sổ → stalled", () => {
    expect(derive({ payment: payment("PENDING"), windowExpired: true })).toBe("stalled")
    const preparing: PaymentResponse = { orderId: 16, paymentStatus: "PREPARING", retryAfterSeconds: 2 }
    expect(derive({ payment: preparing, windowExpired: true })).toBe("stalled")
  })

  it("8. PAID + refund ≠ null → paidButCancelled", () => {
    const refund: RefundSummary = { status: "PENDING", reason: "CUSTOMER_CANCELLED" }
    expect(derive({ payment: payment("PAID", { refund }) })).toBe("paidButCancelled")
  })

  it("8. PAID + đơn CANCELLED (chưa có lệnh hoàn) → paidButCancelled", () => {
    expect(derive({ payment: payment("PAID"), order: order("CANCELLED", "RESTAURANT_REJECTED") })).toBe("paidButCancelled")
  })

  it("8. REFUNDED → paidButCancelled", () => {
    expect(derive({ payment: payment("REFUNDED") })).toBe("paidButCancelled")
  })

  it("9. PAID, đơn chưa hủy hoặc chưa đọc được đơn → paid", () => {
    expect(derive({ payment: payment("PAID") })).toBe("paid")
    expect(derive({ payment: payment("PAID"), order: order("PENDING_CONFIRMATION") })).toBe("paid")
    expect(derive({ payment: payment("PAID"), order: order("CONFIRMED") })).toBe("paid")
  })

  it("10. FAILED → failed", () => {
    expect(derive({ payment: payment("FAILED") })).toBe("failed")
  })

  it("11. CANCELLED + lý do PAYMENT_TIMEOUT → expired", () => {
    expect(derive({ payment: payment("CANCELLED"), order: order("CANCELLED", "PAYMENT_TIMEOUT") })).toBe("expired")
  })

  it("12. CANCELLED + CUSTOMER_CANCELLED → cancelledByYou", () => {
    expect(derive({ payment: payment("CANCELLED"), order: order("CANCELLED", "CUSTOMER_CANCELLED") })).toBe("cancelledByYou")
  })

  it("13. CANCELLED, lý do khác → cancelled; không đọc được đơn → cancelled (không đoán lý do)", () => {
    expect(derive({ payment: payment("CANCELLED"), order: order("CANCELLED", "PAYMENT_FAILED") })).toBe("cancelled")
    expect(derive({ payment: payment("CANCELLED"), order: order("CANCELLED", "RESTAURANT_REJECTED") })).toBe("cancelled")
    expect(derive({ payment: payment("CANCELLED"), order: order("CANCELLED", null) })).toBe("cancelled")
    expect(derive({ payment: payment("CANCELLED"), order: undefined })).toBe("cancelled")
  })

  it("windowExpired không đổi kết cục đã cuối", () => {
    expect(derive({ payment: payment("PAID"), windowExpired: true })).toBe("paid")
    expect(derive({ payment: payment("FAILED"), windowExpired: true })).toBe("failed")
  })

  it("lỗi lời gọi đơn (order undefined) không đổi kết quả thanh toán (D168)", () => {
    expect(derive({ payment: payment("PAID"), order: undefined })).toBe("paid")
    expect(derive({ payment: payment("FAILED"), order: undefined })).toBe("failed")
  })
})

describe("deriveResultView: không phụ thuộc địa chỉ (SC-003, FR-517)", () => {
  it("chỉ nhận một đối tượng đầu vào, không có trường địa chỉ", () => {
    expect(deriveResultView.length).toBe(1)
  })

  it("trường thừa kiểu địa chỉ hay vnp_* bị bỏ qua: kết quả giữ nguyên", () => {
    const base = { pendingOrderId: 16, payment: payment("FAILED"), paymentError: null, order: undefined, windowExpired: false }
    const withUrl = { ...base, search: "?vnp_ResponseCode=00&vnp_TransactionStatus=00", vnp_ResponseCode: "00" }
    expect(deriveResultView(withUrl as unknown as ResultInput)).toBe("failed")
    expect(deriveResultView(base)).toBe("failed")
  })

  it("mã nguồn không đọc location hay vnp_", () => {
    expect(resultViewSource).not.toMatch(/\blocation\b|\bsearch\b|vnp_|URLSearchParams/)
  })
})
