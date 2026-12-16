import type { PaymentMethod } from "@/features/orders/api/types"

// Kiểu phản hồi của payment-service (specs/012-giao-dien-thanh-toan/data-model.md mục 1; contracts/payment-api-delta.md;
// specs/011-vnpay-hoan-tien-qua-han/contracts/payment-api.md). Tiền là số nguyên đồng do server tính.

export type { PaymentMethod }

/** `payments.status` (khớp CHECK của 011). Khác `PaymentStatus` của orders (`orders.payment_status`). */
export type PaymentStatus = "PENDING" | "PAID" | "FAILED" | "CANCELLED" | "REFUNDED"

export type TransactionStatus = "PENDING" | "SUCCESS" | "FAILED" | "EXPIRED"

/** Giao dịch tạo gần nhất (`PaymentStatusResponse.LatestTransaction`); không có mã VNPay hay `txnRef`. */
export interface LatestTransaction {
  status: TransactionStatus | string
  createdAt: string | null
  expiresAt: string | null
  completedAt: string | null
}

export type RefundStatus = "PENDING" | "SUCCESS" | "FAILED"

export type RefundReason = "CUSTOMER_CANCELLED" | "RESTAURANT_REJECTED" | "CONFIRMATION_TIMEOUT" | "LATE_PAYMENT"

/** Lệnh hoàn gần nhất. `FAILED` nghĩa là "tiền đã nhận, chưa hoàn". Số tiền hoàn lấy từ `amount` của thanh toán. */
export interface RefundSummary {
  status: RefundStatus
  /** Giá trị lạ → hiển thị trung tính (không đoán). */
  reason: RefundReason | string
}

/** `GET /payments/orders/{id}` khi đã có bản ghi. */
export interface PaymentStatusView {
  orderId: number
  orderCode: string
  method: PaymentMethod
  amount: number
  paymentStatus: PaymentStatus
  paymentDeadline: string | null
  /** Số giây còn lại do server tính (D166); `null` khi không còn chờ thanh toán hoặc đơn COD. */
  paymentRemainingSeconds: number | null
  paidAt: string | null
  refundedAt: string | null
  latestTransaction: LatestTransaction | null
  refund: RefundSummary | null
}

/** Cùng đường, chưa có bản ghi `payments` (đơn vừa tạo): không có `paymentRemainingSeconds`. */
export interface PaymentPreparingView {
  orderId: number
  paymentStatus: "PREPARING"
  retryAfterSeconds: number
}

export type PaymentResponse = PaymentStatusView | PaymentPreparingView

export function isPreparing(response: PaymentResponse): response is PaymentPreparingView {
  return response.paymentStatus === "PREPARING"
}

/** `POST .../payment-link` thành công (201). Chỉ `useStartPayment` được đọc `paymentUrl` (D170); không vào bộ nhớ đệm. */
export interface PaymentLinkIssued {
  orderId: number
  paymentStatus: "PENDING"
  amount: number
  paymentUrl: string
  expiresAt: string
}

/** `POST .../payment-link` khi chưa có bản ghi (200). */
export type PaymentLinkPreparing = PaymentPreparingView

export type PaymentLinkResponse = PaymentLinkIssued | PaymentLinkPreparing

export function isLinkPreparing(response: PaymentLinkResponse): response is PaymentLinkPreparing {
  return response.paymentStatus === "PREPARING"
}

/** Đường Mock (chỉ khi payment-service chạy `PAYMENT_PROVIDER=mock`). */
export type MockOutcome = "SUCCESS" | "FAILED"

export interface MockResultResponse {
  orderId: number
  outcome: MockOutcome
  ipnRspCode: "00" | "02"
}
