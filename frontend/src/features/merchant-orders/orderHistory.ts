import type { OrderDetail, OrderTimelineEntry } from "@/features/orders/api/types"
import { formatDateTime, formatTime } from "@/lib/format"
import { getStatusInfo } from "@/lib/status"

export interface HistoryRow {
  label: string
  /** `HH:mm`, hoặc cả ngày khi khác ngày với lúc đặt; `null` ở mốc đang chờ. */
  time: string | null
  /** Mốc đang chờ (chưa xảy ra xong). */
  current: boolean
  cancelled: boolean
}

function labelOf({ fromStatus, toStatus }: OrderTimelineEntry): string {
  if (fromStatus === null) return "Đặt đơn"
  if (fromStatus === "PENDING_PAYMENT" && toStatus === "PENDING_CONFIRMATION") return "Đã thanh toán"
  return getStatusInfo("order", toStatus).label
}

const dayOf = (iso: string) => formatDateTime(iso).split(" ")[0]

/** Lịch sử đơn dựng từ `timeline` của máy chủ (đã xếp cũ trước). */
export function orderHistory(order: Pick<OrderDetail, "status" | "createdAt" | "timeline">): HistoryRow[] {
  const orderedOn = dayOf(order.createdAt)
  const rows: HistoryRow[] = order.timeline.map((entry) => ({
    label: labelOf(entry),
    time: dayOf(entry.at) === orderedOn ? formatTime(entry.at) : formatDateTime(entry.at),
    current: false,
    cancelled: entry.toStatus === "CANCELLED",
  }))
  if (order.status === "PENDING_PAYMENT" || order.status === "PENDING_CONFIRMATION") {
    rows.push({ label: getStatusInfo("order", order.status).label, time: null, current: true, cancelled: false })
  }
  return rows
}
