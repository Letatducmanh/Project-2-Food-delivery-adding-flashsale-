import type { OrderDetail, OrderStatus } from "@/features/orders/api/types"
import { CANCEL_REASON_LABELS, getStatusInfo } from "@/lib/status"

// Tiến trình đơn cho trang chi tiết (research.md D120, D174, data-model.md mục 3; FR-031, FR-535). Hàm thuần.
// Đơn COD: năm bước như 009. Đơn VNPAY (`paymentMethod === "VNPAY"`): bảy bước, thêm "Chờ thanh toán" và "Đã thanh toán".

export type StepState = "done" | "current" | "todo"

export interface OrderStep {
  label: string
  /** Mốc thời gian (ISO UTC) hoặc `null` khi chưa tới. */
  at: string | null
  state: StepState
}

export interface CancelInfo {
  /** Nhãn của `CANCEL_REASON_LABELS`; lý do lạ hiện nguyên chuỗi; thiếu → `null`. */
  reasonLabel: string | null
  note: string | null
  at: string | null
}

export interface OrderProgressModel {
  steps: OrderStep[]
  /** Chỉ có khi đơn `CANCELLED`. */
  cancel: CancelInfo | null
}

type TimeField = "createdAt" | "confirmedAt" | "preparingAt" | "deliveringAt" | "completedAt"

const STEPS: { status: OrderStatus; field: TimeField }[] = [
  { status: "PENDING_CONFIRMATION", field: "createdAt" },
  { status: "CONFIRMED", field: "confirmedAt" },
  { status: "PREPARING", field: "preparingAt" },
  { status: "DELIVERING", field: "deliveringAt" },
  { status: "COMPLETED", field: "completedAt" },
]

/** Mốc của bước: trường thời điểm; thiếu thì lấy lần chuyển tới trạng thái đó trong `timeline` (dự phòng). */
function stepTime(order: OrderDetail, status: OrderStatus, field: TimeField): string | null {
  const direct = order[field]
  if (direct) return direct
  const entry = order.timeline.find((item) => item.toStatus === status)
  return entry?.at ?? null
}

/** Phần của thanh toán mà tiến trình cần: thời điểm trả tiền do payment-service ghi (`OrderDetail` không có). */
export interface PaymentTiming {
  paidAt: string | null
}

/** Thứ tự trạng thái đơn trên đường VNPAY; "Đã thanh toán" (1) không phải trạng thái đơn nên không có ở đây. */
const VNPAY_INDEX: Partial<Record<OrderStatus, number>> = {
  PENDING_PAYMENT: 0,
  PENDING_CONFIRMATION: 2,
  CONFIRMED: 3,
  PREPARING: 4,
  DELIVERING: 5,
  COMPLETED: 6,
}

function vnpaySteps(order: OrderDetail, payment: PaymentTiming | undefined): OrderStep[] {
  const reached = VNPAY_INDEX[order.status] ?? -1
  // Mốc "Chờ quán xác nhận" = lần chuyển sang PENDING_CONFIRMATION; cũng là mốc dự phòng của "Đã thanh toán".
  const confirmWaitAt = order.timeline.find((item) => item.toStatus === "PENDING_CONFIRMATION")?.at ?? null
  const paidAt = payment?.paidAt ?? confirmWaitAt
  const afterPayment: { status: OrderStatus; field: TimeField }[] = [
    { status: "CONFIRMED", field: "confirmedAt" },
    { status: "PREPARING", field: "preparingAt" },
    { status: "DELIVERING", field: "deliveringAt" },
    { status: "COMPLETED", field: "completedAt" },
  ]
  const make = (label: string, at: string | null, index: number): OrderStep => ({
    label,
    at,
    state: reached === index ? "current" : at || reached > index ? "done" : "todo",
  })
  return [
    make(getStatusInfo("order", "PENDING_PAYMENT").label, order.createdAt, 0),
    make(getStatusInfo("payment", "PAID").label, paidAt, 1),
    make(getStatusInfo("order", "PENDING_CONFIRMATION").label, confirmWaitAt, 2),
    ...afterPayment.map(({ status, field }, i) =>
      make(getStatusInfo("order", status).label, stepTime(order, status, field), i + 3)
    ),
  ]
}

export function orderSteps(order: OrderDetail, payment?: PaymentTiming): OrderProgressModel {
  const vnpay = order.paymentMethod === "VNPAY"
  const steps: OrderStep[] = vnpay
    ? vnpaySteps(order, payment)
    : STEPS.map(({ status, field }) => {
        const at = stepTime(order, status, field)
        const state: StepState = order.status === status ? "current" : at ? "done" : "todo"
        return { label: getStatusInfo("order", status).label, at, state }
      })

  if (order.status !== "CANCELLED") return { steps, cancel: null }

  const reason = order.cancelReason
  // Thanh toán đến sau khi đơn đã hủy (trả muộn) thì không phải bước đã qua của đơn này.
  const cancelledMs = order.cancelledAt ? Date.parse(order.cancelledAt) : Number.NaN
  const passed = (step: OrderStep) =>
    step.at !== null && !(vnpay && !Number.isNaN(cancelledMs) && step.label === getStatusInfo("payment", "PAID").label && Date.parse(step.at) > cancelledMs)
  return {
    steps: steps.filter(passed).map((step) => ({ ...step, state: "done" as const })),
    cancel: {
      reasonLabel: reason ? (CANCEL_REASON_LABELS[reason] ?? reason) : null,
      note: order.cancelNote,
      at: order.cancelledAt,
    },
  }
}
