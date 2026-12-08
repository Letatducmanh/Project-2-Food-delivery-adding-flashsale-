import { http } from "@/lib/http"
import type { OrderDetail, OrderStatus, OrderSummary, PlaceOrderBody } from "@/features/orders/api/types"
import type { Page } from "@/features/restaurants/api/types"

// Đơn hàng của khách hàng (specs/008-order-service/contracts/order-api.md; 009 contracts/api-usage.md).
// Đi qua instance Axios duy nhất; giao diện không tính tiền, chỉ gửi `expectedTotal` là tổng đang hiển thị.

const BASE = "/api/order-service/orders"

/**
 * O1: `POST /orders` kèm header `Idempotency-Key` (D105). `201` đơn mới, `200` khóa đã dùng với cùng thân
 * (trả lại đơn cũ); cả hai trả `OrderDetail`.
 */
export async function placeOrder(body: PlaceOrderBody, key: string): Promise<OrderDetail> {
  const { data } = await http.post<OrderDetail>(BASE, body, { headers: { "Idempotency-Key": key } })
  return data
}

export interface ListOrdersParams {
  status?: OrderStatus
  /** Tính từ 0 như API. */
  page: number
  size: number
}

/** O2: `GET /orders?status&page&size` → trang `OrderSummary` (mới nhất trước). */
export async function listOrders(params: ListOrdersParams): Promise<Page<OrderSummary>> {
  const { data } = await http.get<Page<OrderSummary>>(BASE, {
    params: { status: params.status, page: params.page, size: params.size },
  })
  return data
}

/** O3: `GET /orders/{id}` → `OrderDetail`; `404 ORDER_NOT_FOUND` cả khi đơn của người khác. */
export async function getOrder(id: number): Promise<OrderDetail> {
  const { data } = await http.get<OrderDetail>(`${BASE}/${id}`)
  return data
}

/** O4: `POST /orders/{id}/cancel`; có lý do thì gửi `{reason}`, không có thì không gửi thân. */
export async function cancelOrder(id: number, reason?: string): Promise<OrderDetail> {
  const { data } = await http.post<OrderDetail>(`${BASE}/${id}/cancel`, reason ? { reason } : undefined)
  return data
}
