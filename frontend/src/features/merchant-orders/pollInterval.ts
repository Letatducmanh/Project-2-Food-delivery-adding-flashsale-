import type { OrderDetail } from "@/features/orders/api/types"
import { ORDER_POLL_MS, orderPollInterval } from "@/features/orders/pollInterval"

/** Đơn VNPay đã hủy mà tiền chưa hoàn xong. */
export function isRefunding(order: Pick<OrderDetail, "status" | "paymentMethod" | "paymentStatus">): boolean {
  return order.status === "CANCELLED" && order.paymentMethod === "VNPAY" && order.paymentStatus === "PAID"
}

/** Chu kỳ hỏi lại chi tiết đơn: tới trạng thái cuối, và tiếp tới khi hoàn tiền xong. */
export function merchantOrderPollInterval(order: OrderDetail | undefined): number | false {
  if (order !== undefined && isRefunding(order)) return ORDER_POLL_MS
  return orderPollInterval(order?.status)
}
