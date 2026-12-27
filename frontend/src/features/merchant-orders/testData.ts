import type { MerchantOrderSummary } from "@/features/merchant-orders/api/types"
import type { OrderDetail, OrderStatus, OrderTimelineEntry } from "@/features/orders/api/types"

// Dữ liệu dựng test của features/merchant-orders (không dùng trong mã chạy thật).

export function summary(id: number, status: OrderStatus, overrides: Partial<MerchantOrderSummary> = {}): MerchantOrderSummary {
  return {
    id,
    orderCode: `DH${id}`,
    status,
    totalAmount: 105000,
    paymentMethod: "COD",
    itemCount: 2,
    recipientName: `Khách ${id}`,
    createdAt: "2026-12-28T04:52:00Z",
    confirmDeadline: status === "PENDING_CONFIRMATION" ? "2026-12-28T04:59:00Z" : null,
    confirmRemainingSeconds: status === "PENDING_CONFIRMATION" ? 300 : null,
    ...overrides,
  }
}

export function step(fromStatus: OrderStatus | null, toStatus: OrderStatus, at: string): OrderTimelineEntry {
  return { fromStatus, toStatus, actorType: "SYSTEM", note: null, at }
}

export function detail(id: number, status: OrderStatus, overrides: Partial<OrderDetail> = {}): OrderDetail {
  return {
    id,
    orderCode: `DH${id}`,
    status,
    paymentMethod: "COD",
    paymentStatus: "UNPAID",
    restaurant: { id: 144, name: "Cơm Niêu Hương Sen" },
    recipient: { name: "Trần Minh Khang", phone: "0900000000" },
    delivery: { street: "Số 1 Đại Cồ Việt", ward: "Phường Bạch Mai", province: "Hà Nội", note: null },
    items: [
      { dishId: 901, name: "Cơm niêu cá kho tộ", imageUrl: null, unitPrice: 45000, quantity: 2, note: "ít cay", lineTotal: 90000 },
    ],
    subtotal: 90000,
    shippingFee: 15000,
    discountAmount: 0,
    totalAmount: 105000,
    confirmDeadline: null,
    confirmRemainingSeconds: status === "PENDING_CONFIRMATION" ? 300 : null,
    cancelReason: null,
    cancelNote: null,
    createdAt: "2026-12-28T04:52:00Z",
    confirmedAt: null,
    preparingAt: null,
    deliveringAt: null,
    completedAt: status === "COMPLETED" ? "2026-12-28T05:40:00Z" : null,
    cancelledAt: status === "CANCELLED" ? "2026-12-28T05:00:00Z" : null,
    timeline: [step(null, "PENDING_CONFIRMATION", "2026-12-28T04:52:00Z")],
    ...overrides,
  }
}
