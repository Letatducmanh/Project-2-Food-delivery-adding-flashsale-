import type { OrderAction } from "@/features/merchant-orders/api/types"
import type { OrderStatus } from "@/features/orders/api/types"

export interface NextStep {
  label: string
  action: OrderAction
}

const NEXT_STEP: Partial<Record<OrderStatus, NextStep>> = {
  CONFIRMED: { label: "Bắt đầu chuẩn bị", action: "start-preparing" },
  PREPARING: { label: "Giao hàng", action: "start-delivering" },
  DELIVERING: { label: "Hoàn tất", action: "complete" },
}

/** Bước kế tiếp của đơn đang xử lý, dùng chung cho danh sách và chi tiết. Trạng thái khác → `null`. */
export function nextStep(status: OrderStatus): NextStep | null {
  return NEXT_STEP[status] ?? null
}
