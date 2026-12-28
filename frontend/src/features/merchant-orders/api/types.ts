import type { OrderDetail, OrderStatus, PaymentMethod } from "@/features/orders/api/types"
import type { Page } from "@/features/restaurants/api/types"

// Đơn nhìn từ phía quán (specs/008-order-service/contracts/merchant-order-api.md).

/** Dữ liệu kèm mốc `performance.now()` lúc nhận, để đồng hồ đúng cả khi dữ liệu đã nằm lâu trong bộ nhớ đệm. */
export type Received<T> = T & { receivedAt: number }

/** Một dòng của hai danh sách. Không có tên món, địa chỉ hay `paymentStatus`. */
export interface MerchantOrderSummary {
  id: number
  orderCode: string
  status: OrderStatus
  totalAmount: number
  paymentMethod: PaymentMethod
  /** Tổng số lượng món trong đơn. */
  itemCount: number
  recipientName: string
  createdAt: string
  confirmDeadline: string | null
  confirmRemainingSeconds: number | null
}

export type MerchantOrderPage = Received<Page<MerchantOrderSummary>>

export type MerchantOrderDetail = Received<OrderDetail>

export type OrderAction = "confirm" | "reject" | "start-preparing" | "start-delivering" | "complete"
