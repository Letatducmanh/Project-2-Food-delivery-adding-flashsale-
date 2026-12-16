import type { OrderDetail } from "@/features/orders/api/types"
import { isPreparing, type PaymentResponse } from "@/features/payments/api/types"
import type { ApiError } from "@/lib/errors"

// Suy trạng thái của trang kết quả (specs/012-giao-dien-thanh-toan/research.md D168, data-model.md mục 4).
// Hàm thuần. payment-service là nguồn DUY NHẤT quyết kết quả thanh toán; đơn chỉ bổ sung lý do hủy.
// Hàm không nhận địa chỉ hay tham số của cổng thanh toán, nên sửa tay địa chỉ không đổi kết quả.

export type ResultKind =
  | "unknownOrder"
  | "loading"
  | "notFound"
  | "error"
  | "expiring"
  | "confirming"
  | "stalled"
  | "paidButCancelled"
  | "paid"
  | "failed"
  | "expired"
  | "cancelledByYou"
  | "cancelled"

export interface ResultInput {
  /** Mã đơn đã nhớ trước khi chuyển cổng (`readPendingOrder`); `null` nếu không có. */
  pendingOrderId: number | null
  /** Dữ liệu `GET /payments/orders/{id}` (nếu đã có). */
  payment: PaymentResponse | undefined
  /** Lỗi của lời gọi trên khi chưa có dữ liệu. */
  paymentError: ApiError | null
  /** Chỉ dùng để biết đơn đã hủy chưa và vì sao; lỗi lời gọi đơn thì để `undefined`. */
  order: Pick<OrderDetail, "status" | "cancelReason"> | undefined
  /** Cửa sổ chờ 60 giây của trang đã hết. */
  windowExpired: boolean
}

export function deriveResultView(input: ResultInput): ResultKind {
  const { pendingOrderId, payment, paymentError, order, windowExpired } = input

  if (pendingOrderId === null) return "unknownOrder"

  if (payment === undefined) {
    if (paymentError === null) return "loading"
    if (paymentError.status === 404 && paymentError.code === "PAYMENT_NOT_FOUND") return "notFound"
    return "error"
  }

  if (isPreparing(payment) || payment.paymentStatus === "PENDING") {
    const remaining = isPreparing(payment) ? undefined : payment.paymentRemainingSeconds
    if (remaining === 0) return "expiring"
    return windowExpired ? "stalled" : "confirming"
  }

  switch (payment.paymentStatus) {
    case "REFUNDED":
      return "paidButCancelled"
    case "PAID":
      return payment.refund !== null || order?.status === "CANCELLED" ? "paidButCancelled" : "paid"
    case "FAILED":
      return "failed"
    case "CANCELLED":
      if (order?.cancelReason === "PAYMENT_TIMEOUT") return "expired"
      if (order?.cancelReason === "CUSTOMER_CANCELLED") return "cancelledByYou"
      return "cancelled"
    default:
      // Giá trị lạ của server: không đoán kết cục, hiện chung là đã hủy.
      return "cancelled"
  }
}
