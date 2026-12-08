import type { OrderStatus } from "@/features/orders/api/types"

/** Chu kỳ làm mới chi tiết đơn (D108, FR-034). */
export const ORDER_POLL_MS = 5000

/** `false` (không làm mới) ở trạng thái cuối hoặc khi chưa có dữ liệu; còn lại 5 giây. */
export function orderPollInterval(status: OrderStatus | undefined): number | false {
  if (status === undefined || status === "COMPLETED" || status === "CANCELLED") return false
  return ORDER_POLL_MS
}
