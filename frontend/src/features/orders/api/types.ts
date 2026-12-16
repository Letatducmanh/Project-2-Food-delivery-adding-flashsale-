import { z } from "zod"

// Kiểu đơn hàng (specs/009-giao-dien-dat-hang-cod/data-model.md mục 3; specs/008-order-service/contracts/common.md mục 6).

export const ORDER_STATUSES = [
  "PENDING_PAYMENT",
  "PENDING_CONFIRMATION",
  "CONFIRMED",
  "PREPARING",
  "DELIVERING",
  "COMPLETED",
  "CANCELLED",
] as const

export type OrderStatus = (typeof ORDER_STATUSES)[number]

export type PaymentStatus = "UNPAID" | "PAID" | "REFUNDED"

export type PaymentMethod = "COD" | "VNPAY"

export type CancelReason =
  | "CUSTOMER_CANCELLED"
  | "RESTAURANT_REJECTED"
  | "PAYMENT_FAILED"
  | "PAYMENT_TIMEOUT"
  | "CONFIRMATION_TIMEOUT"

/** Một dòng của `GET /orders`. */
export interface OrderSummary {
  id: number
  orderCode: string
  restaurantName: string
  status: OrderStatus
  paymentMethod: PaymentMethod
  totalAmount: number
  itemCount: number
  createdAt: string
}

export interface OrderItem {
  dishId: number
  name: string
  imageUrl: string | null
  unitPrice: number
  quantity: number
  note: string | null
  lineTotal: number
}

export interface OrderTimelineEntry {
  fromStatus: OrderStatus | null
  toStatus: OrderStatus
  actorType: string
  note: string | null
  at: string
}

export interface OrderDetail {
  id: number
  orderCode: string
  status: OrderStatus
  paymentMethod: PaymentMethod
  paymentStatus: PaymentStatus
  restaurant: { id: number; name: string }
  recipient: { name: string; phone: string }
  delivery: { street: string; ward: string; province: string; note: string | null }
  items: OrderItem[]
  subtotal: number
  shippingFee: number
  discountAmount: number
  totalAmount: number
  confirmDeadline: string | null
  confirmRemainingSeconds: number | null
  cancelReason: CancelReason | null
  cancelNote: string | null
  createdAt: string
  confirmedAt: string | null
  preparingAt: string | null
  deliveringAt: string | null
  completedAt: string | null
  cancelledAt: string | null
  timeline: OrderTimelineEntry[]
}

export interface PlaceOrderBody {
  /** Giao diện khách chọn COD hoặc VNPAY (012, FR-511); `PAYMENT_METHOD_NOT_SUPPORTED` không còn phát ra. */
  paymentMethod: "COD" | "VNPAY"
  expectedTotal: number
  recipientName: string
  recipientPhone: string
  deliveryStreet: string
  deliveryWard: string
  deliveryProvince: string
  deliveryNote?: string
}

// Schema zod CHỈ dùng để kiểm `details` của lỗi (data-model.md mục 6).

/** `details.removedLines` của `DISH_UNAVAILABLE` khi đặt hàng. */
export const removedLinesSchema = z.array(
  z.object({
    lineId: z.string(),
    dishId: z.number(),
    name: z.string().nullable(),
    note: z.string().nullable(),
  })
)

export type RemovedLine = z.infer<typeof removedLinesSchema>[number]

/** `details.currentStatus` của `INVALID_STATUS_TRANSITION`. */
export const currentStatusSchema = z.enum(ORDER_STATUSES)
