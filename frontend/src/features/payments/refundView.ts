import type { OrderDetail } from "@/features/orders/api/types"
import { isPreparing, type PaymentResponse } from "@/features/payments/api/types"

// Khối hoàn tiền của chi tiết đơn (specs/012-giao-dien-thanh-toan/research.md D176, data-model.md mục 5).
// Hàm thuần; số tiền luôn là `amount` do payment-service trả, giao diện không tính.

export type RefundViewKind = "none" | "pending" | "success" | "failed"

export interface RefundView {
  kind: RefundViewKind
  /** `payment.amount`; 0 khi `kind = "none"` (không có khối nên không hiển thị). */
  amount: number
  /** Đơn bị hủy trước khi nhận thanh toán (`LATE_PAYMENT`): thêm câu giải thích. */
  lateExplanation: boolean
}

type OrderPart = Pick<OrderDetail, "status" | "paymentMethod">

const NONE: RefundView = { kind: "none", amount: 0, lateExplanation: false }

export function refundView(order: OrderPart | undefined, payment: PaymentResponse | undefined): RefundView {
  if (payment === undefined || isPreparing(payment)) return NONE
  if (payment.method !== "VNPAY" || (order !== undefined && order.paymentMethod !== "VNPAY")) return NONE

  const refund = payment.refund
  let kind: RefundViewKind
  if (refund?.status === "FAILED") kind = "failed"
  else if (refund?.status === "SUCCESS" || payment.paymentStatus === "REFUNDED") kind = "success"
  else if (refund?.status === "PENDING") kind = "pending"
  else if (order?.status === "CANCELLED" && payment.paymentStatus === "PAID" && refund === null) kind = "pending"
  else return NONE

  return { kind, amount: payment.amount, lateExplanation: refund?.reason === "LATE_PAYMENT" }
}

/** Còn phải hỏi lại để theo dõi hoàn tiền: chỉ khi đang hoàn; dừng ở `success`, `failed` hoặc không có khối. */
export function shouldPollRefund(order: OrderPart | undefined, payment: PaymentResponse | undefined): boolean {
  return refundView(order, payment).kind === "pending"
}

/** "Bạn chưa bị trừ tiền cho đơn này" chỉ khi payment-service xác nhận: FAILED hoặc CANCELLED và không có giao dịch SUCCESS. */
export function notCharged(payment: PaymentResponse | undefined): boolean {
  if (payment === undefined || isPreparing(payment)) return false
  if (payment.paymentStatus !== "FAILED" && payment.paymentStatus !== "CANCELLED") return false
  return payment.latestTransaction?.status !== "SUCCESS"
}
