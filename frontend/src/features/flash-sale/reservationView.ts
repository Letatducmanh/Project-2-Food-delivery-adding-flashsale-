import type { ReleaseReason, Reservation } from "@/features/flash-sale/api/types"
import type { OrderDetail } from "@/features/orders/api/types"
import { isPreparing, type PaymentResponse } from "@/features/payments/api/types"
import { notCharged as paymentNotCharged } from "@/features/payments/refundView"

/** Nhịp hỏi lại lượt giữ: đang tạo đơn thì nhanh, chờ lâu hoặc chờ trả tiền thì thưa. */
export const CREATING_POLL_MS = 1_500
export const WAITING_POLL_MS = 5_000
/** Chờ đơn quá mốc này thì nói rõ là lâu hơn thường lệ. */
export const SLOW_AFTER_MS = 20_000

export type OrderPart = Pick<OrderDetail, "status" | "paymentStatus">

export interface ScreenInput {
  reservation: Pick<Reservation, "status" | "releaseReason">
  order?: OrderPart
  /** Tải đơn bị lỗi; có đơn cũ thì vẫn dùng đơn cũ. */
  orderFailed: boolean
  payment?: PaymentResponse
  /** Đã qua `expiresAt` theo giờ máy chủ; chỉ dùng khi chưa có đơn. */
  holdExpired: boolean
  /** Đã hết hạn thanh toán do payment-service tính. */
  payExpired: boolean
  /** Đã chờ đơn quá `SLOW_AFTER_MS`. */
  slow: boolean
}

export type Screen =
  | { kind: "creating"; slow: boolean }
  | { kind: "expiring" }
  | { kind: "orderLoading" }
  | { kind: "orderFailed" }
  | { kind: "ready" }
  | { kind: "paid" }
  | { kind: "cancelled"; notCharged: boolean }
  | { kind: "released"; reason: ReleaseReason | null; notCharged: boolean }

/** Đã trả tiền, theo đơn hoặc theo payment-service (payment có thể biết trước đơn). Đơn hủy thì không tính. */
export function isPaid(order: OrderPart | undefined, payment: PaymentResponse | undefined): boolean {
  if (order?.status === "CANCELLED") return false
  if (payment?.paymentStatus === "PAID" || order?.paymentStatus === "PAID") return true
  // Đơn Flash Sale chỉ trả qua VNPay, nên rời bước chờ thanh toán nghĩa là đã trả.
  return order !== undefined && order.status !== "PENDING_PAYMENT"
}

/** Chỉ nói "chưa bị trừ tiền" khi payment-service xác nhận chưa nhận tiền và không có lệnh hoàn. */
function confirmedNotCharged(payment: PaymentResponse | undefined): boolean {
  return (
    payment !== undefined &&
    !isPreparing(payment) &&
    paymentNotCharged(payment) &&
    payment.paidAt === null &&
    payment.refund === null
  )
}

export function reservationScreen(input: ScreenInput): Screen {
  const { reservation, order, payment } = input
  switch (reservation.status) {
    case "RESERVED":
      return input.holdExpired ? { kind: "expiring" } : { kind: "creating", slow: input.slow }
    case "COMPLETED":
      return { kind: "paid" }
    case "RELEASED": {
      const reason = reservation.releaseReason
      // Không có đơn thì chưa từng có gì để thanh toán.
      return { kind: "released", reason, notCharged: reason === "ORDER_NOT_CREATED" || confirmedNotCharged(payment) }
    }
    case "ORDERED": {
      if (isPaid(order, payment)) return { kind: "paid" }
      const paymentClosed = payment !== undefined && ["FAILED", "CANCELLED", "REFUNDED"].includes(payment.paymentStatus)
      if (order?.status === "CANCELLED" || paymentClosed) {
        return { kind: "cancelled", notCharged: confirmedNotCharged(payment) }
      }
      if (!order) return { kind: input.orderFailed ? "orderFailed" : "orderLoading" }
      return { kind: input.payExpired ? "expiring" : "ready" }
    }
  }
}

export interface PollInput {
  status: Reservation["status"] | undefined
  /** Lần hỏi gần nhất trả 404. */
  notFound: boolean
  slow: boolean
  paid: boolean
}

export function reservationPollInterval({ status, notFound, slow, paid }: PollInput): number | false {
  if (notFound) return false
  switch (status) {
    case "RESERVED":
      return slow ? WAITING_POLL_MS : CREATING_POLL_MS
    case "ORDERED":
      return paid ? false : WAITING_POLL_MS
    case undefined:
      return WAITING_POLL_MS
    default:
      return false
  }
}
