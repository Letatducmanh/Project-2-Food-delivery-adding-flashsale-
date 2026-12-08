import type { OrderDetail, OrderStatus } from "@/features/orders/api/types"
import { CANCEL_REASON_LABELS, getStatusInfo } from "@/lib/status"

// Tiến trình đơn cho trang chi tiết (research.md D120, data-model.md mục 3; FR-031). Hàm thuần.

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

export function orderSteps(order: OrderDetail): OrderProgressModel {
  const steps: OrderStep[] = STEPS.map(({ status, field }) => {
    const at = stepTime(order, status, field)
    const state: StepState = order.status === status ? "current" : at ? "done" : "todo"
    return { label: getStatusInfo("order", status).label, at, state }
  })

  if (order.status !== "CANCELLED") return { steps, cancel: null }

  const reason = order.cancelReason
  return {
    steps: steps.filter((step) => step.at !== null).map((step) => ({ ...step, state: "done" as const })),
    cancel: {
      reasonLabel: reason ? (CANCEL_REASON_LABELS[reason] ?? reason) : null,
      note: order.cancelNote,
      at: order.cancelledAt,
    },
  }
}
