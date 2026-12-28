// Lệnh hoàn tiền (specs/011-vnpay-hoan-tien-qua-han/contracts/payment-api.md mục 7).

export type RefundStatus = "PENDING" | "SUCCESS" | "FAILED"

export interface RefundView {
  refundId: number
  paymentId: number
  orderId: number
  orderCode: string
  customerId: number
  amount: number
  /** `RefundService.Reason`; mã lạ thì hiện nguyên mã. */
  reason: string
  status: RefundStatus
  retryCount: number
  lastError: string | null
  vnpResponseCode: string | null
  requestedAt: string
  completedAt: string | null
}
